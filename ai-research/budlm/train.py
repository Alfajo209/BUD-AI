"""Train the BUD scratch model. Resumes automatically from the latest checkpoint in --out.

    python -m budlm.train --config configs/tiny-cpu.json --data datasets/processed/shakespeare --out runs/tiny

Colab: put --data and --out on Google Drive. If the runtime disconnects, run the same command again.
"""
from __future__ import annotations

import argparse
import contextlib
import json
import math
import platform
import signal
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path

import torch

from .checkpoint import latest_checkpoint, load_checkpoint, save_checkpoint
from .data import TokenData
from .env import device_report
from .model import BudLM, ModelConfig


@dataclass
class TrainConfig:
    batch_size: int = 16
    grad_accum: int = 1
    max_steps: int = 2000
    lr: float = 6e-4
    min_lr: float = 6e-5
    warmup_steps: int = 100
    weight_decay: float = 0.1
    beta1: float = 0.9
    beta2: float = 0.95
    grad_clip: float = 1.0
    eval_interval: int = 200
    eval_batches: int = 20
    log_interval: int = 10
    ckpt_interval: int = 200
    keep_last: int = 3
    seed: int = 1337
    compile: bool = False
    model: ModelConfig = field(default_factory=ModelConfig)

    @staticmethod
    def from_json(path: str) -> "TrainConfig":
        raw = json.loads(Path(path).read_text())
        model = ModelConfig(**raw.pop("model", {}))
        return TrainConfig(model=model, **raw)

    def to_dict(self) -> dict:
        return asdict(self)


def lr_at(step: int, c: TrainConfig) -> float:
    """Linear warm-up, then cosine decay to min_lr."""
    if step < c.warmup_steps:
        return c.lr * (step + 1) / c.warmup_steps
    if step >= c.max_steps:
        return c.min_lr
    progress = (step - c.warmup_steps) / max(1, c.max_steps - c.warmup_steps)
    return c.min_lr + 0.5 * (1 + math.cos(math.pi * progress)) * (c.lr - c.min_lr)


def make_optimizer(model: torch.nn.Module, c: TrainConfig, device: str) -> torch.optim.Optimizer:
    decay = [p for p in model.parameters() if p.requires_grad and p.dim() >= 2]
    no_decay = [p for p in model.parameters() if p.requires_grad and p.dim() < 2]
    groups = [{"params": decay, "weight_decay": c.weight_decay}, {"params": no_decay, "weight_decay": 0.0}]
    extra = {"fused": True} if device.startswith("cuda") else {}
    return torch.optim.AdamW(groups, lr=c.lr, betas=(c.beta1, c.beta2), **extra)


class _StopFlag:
    """Set by SIGINT/SIGTERM so training saves a checkpoint before exiting."""

    def __init__(self):
        self.requested = False
        for sig in (signal.SIGINT, signal.SIGTERM):
            with contextlib.suppress(ValueError, OSError):  # not in the main thread (e.g. some notebooks)
                signal.signal(sig, self._handle)

    def _handle(self, *_):
        self.requested = True


def train(config: TrainConfig, data_dir: str, out_dir: str, device: str | None = None,
          stop_after: int | None = None, quiet: bool = False) -> dict:
    """Runs (or resumes) training. `stop_after` simulates an interruption at that step (for tests)."""
    device = device or ("cuda" if torch.cuda.is_available() else "cpu")
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    c = config
    data = TokenData(data_dir, c.model.block_size, c.batch_size, c.seed)
    if data.manifest["tokenizer"]["vocab_size"] > c.model.vocab_size:
        raise ValueError("model vocab_size is smaller than the tokenizer's vocabulary")

    torch.manual_seed(c.seed)
    model = BudLM(c.model).to(device)
    opt = make_optimizer(model, c, device)

    use_cuda = device.startswith("cuda")
    amp_dtype = torch.bfloat16 if use_cuda and torch.cuda.is_bf16_supported() else torch.float16
    scaler = torch.amp.GradScaler("cuda", enabled=use_cuda and amp_dtype == torch.float16)
    autocast = (lambda: torch.autocast("cuda", dtype=amp_dtype)) if use_cuda else contextlib.nullcontext

    step = 0
    best_val = float("inf")
    ckpt = latest_checkpoint(out)
    if ckpt is not None:
        state = load_checkpoint(ckpt, map_location=device)
        if state["config"]["model"] != c.model.to_dict():
            raise ValueError(f"{ckpt} was trained with a different model shape; use a new --out folder")
        if state["dataset_version"] != data.manifest["version"]:
            print(f"warning: resuming on dataset {data.manifest['version']} (checkpoint used {state['dataset_version']})")
        model.load_state_dict(state["model"])
        opt.load_state_dict(state["optimizer"])
        scaler.load_state_dict(state["scaler"])
        step = state["step"]
        best_val = state.get("best_val", best_val)
        if not quiet:
            print(f"resumed from {ckpt.name} at step {step}")

    run_info = {
        "config": c.to_dict(),
        "dataset": data.manifest,
        "params": model.num_params(),
        "device": device_report(device),
        "torch": torch.__version__,
        "python": platform.python_version(),
    }
    (out / "run.json").write_text(json.dumps(run_info, indent=2))
    metrics = (out / "metrics.jsonl").open("a")

    def log(rec: dict):
        rec["time"] = time.strftime("%Y-%m-%dT%H:%M:%S")
        metrics.write(json.dumps(rec) + "\n")
        metrics.flush()
        if not quiet:
            print(" ".join(f"{k}={v:.4g}" if isinstance(v, float) else f"{k}={v}" for k, v in rec.items() if k != "time"))

    log({"event": "start" if step == 0 else "resume", "step": step, "params": model.num_params(), "device": device})

    train_model = torch.compile(model) if c.compile and use_cuda else model

    @torch.no_grad()
    def evaluate() -> float:
        model.eval()
        losses = []
        for i in range(c.eval_batches):
            x, y = data.batch("val", i, device)
            with autocast():
                _, loss = model(x, y)
            losses.append(loss.item())
        model.train()
        return sum(losses) / len(losses)

    def save(final: bool = False):
        state = {
            "model": model.state_dict(),
            "optimizer": opt.state_dict(),
            "scaler": scaler.state_dict(),
            "step": step,
            "best_val": best_val,
            "config": c.to_dict(),
            "dataset_version": data.manifest["version"],
            "tokenizer_sha256": data.manifest["tokenizer"]["sha256"],
        }
        path = save_checkpoint(out, step, state, c.keep_last)
        log({"event": "checkpoint", "step": step, "file": path.name, "final": final})

    stop = _StopFlag()
    model.train()
    tokens_per_step = c.batch_size * c.grad_accum * c.model.block_size
    t0 = time.time()
    while step < c.max_steps:
        lr = lr_at(step, c)
        for g in opt.param_groups:
            g["lr"] = lr
        torch.manual_seed(c.seed + step)  # dropout masks depend only on the step: exact resume
        loss_sum = 0.0
        for micro in range(c.grad_accum):
            x, y = data.batch("train", step * c.grad_accum + micro, device)
            with autocast():
                _, loss = train_model(x, y)
                loss = loss / c.grad_accum
            scaler.scale(loss).backward()
            loss_sum += loss.item()
        scaler.unscale_(opt)
        grad_norm = torch.nn.utils.clip_grad_norm_(model.parameters(), c.grad_clip).item()
        scaler.step(opt)
        scaler.update()
        opt.zero_grad(set_to_none=True)
        step += 1

        if step % c.log_interval == 0 or step == 1:
            dt = time.time() - t0
            t0 = time.time()
            rec = {"step": step, "loss": loss_sum, "lr": lr, "grad_norm": grad_norm,
                   "tok_per_s": tokens_per_step * (c.log_interval if step > 1 else 1) / max(dt, 1e-9)}
            if use_cuda:
                rec["gpu_mem_gb"] = torch.cuda.max_memory_allocated() / 1e9
            log(rec)
        if step % c.eval_interval == 0 or step == c.max_steps:
            val = evaluate()
            best_val = min(best_val, val)
            log({"step": step, "val_loss": val, "val_ppl": math.exp(min(val, 20)), "best_val": best_val})
        if step % c.ckpt_interval == 0 or step == c.max_steps:
            save(final=step == c.max_steps)
        if stop.requested or (stop_after is not None and step >= stop_after):
            if step % c.ckpt_interval != 0 and step != c.max_steps:
                save()
            log({"event": "interrupted", "step": step})
            break

    metrics.close()
    return {"step": step, "best_val": best_val, "params": model.num_params()}


def main():
    ap = argparse.ArgumentParser(description="Train / resume the BUD scratch model")
    ap.add_argument("--config", required=True)
    ap.add_argument("--data", required=True, help="folder made by budlm.data prepare")
    ap.add_argument("--out", required=True, help="run folder (checkpoints, metrics) — on Google Drive in Colab")
    ap.add_argument("--device")
    ap.add_argument("--max-steps", type=int)
    ap.add_argument("--stop-after", type=int, help="stop (with a checkpoint) at this step")
    args = ap.parse_args()
    cfg = TrainConfig.from_json(args.config)
    if args.max_steps:
        cfg.max_steps = args.max_steps
    result = train(cfg, args.data, args.out, args.device, args.stop_after)
    print(json.dumps(result))


if __name__ == "__main__":
    main()

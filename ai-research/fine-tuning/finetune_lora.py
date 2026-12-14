"""Fine-tune an open-weight model to emit BUD tool requests (LoRA on CPU, QLoRA on a CUDA GPU).

    # evaluate the untouched base model (baseline)
    python fine-tuning/finetune_lora.py eval  --base HuggingFaceTB/SmolLM2-135M-Instruct --data datasets/processed/toolcalls --out runs/smol-base
    # train (resumes from the newest checkpoint in --out)
    python fine-tuning/finetune_lora.py train --base HuggingFaceTB/SmolLM2-135M-Instruct --data datasets/processed/toolcalls --out runs/smol-lora --steps 400
    python fine-tuning/finetune_lora.py eval  --base HuggingFaceTB/SmolLM2-135M-Instruct --adapter runs/smol-lora/final --data datasets/processed/toolcalls --out runs/smol-lora
    # merge adapter into the base weights for export (GGUF conversion happens in Phase 7)
    python fine-tuning/finetune_lora.py export --base ... --adapter runs/smol-lora/final --out ../models/exported/bud-toolcaller-135m
"""
from __future__ import annotations

import argparse
import json
import math
import random
import sys
import time
from pathlib import Path

import torch

sys.path.insert(0, str(Path(__file__).parent))
from toolschema import normalise, parse, validate  # noqa: E402

LORA_TARGETS = ["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"]


def load_rows(path: Path) -> list[dict]:
    return [json.loads(l) for l in path.read_text(encoding="utf-8").splitlines() if l.strip()]


def load_model(base: str, adapter: str | None, qlora: bool, for_training: bool):
    from transformers import AutoModelForCausalLM, AutoTokenizer

    tok = AutoTokenizer.from_pretrained(base)
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token
    cuda = torch.cuda.is_available()
    kwargs: dict = {}
    if cuda and qlora:
        from transformers import BitsAndBytesConfig
        kwargs["quantization_config"] = BitsAndBytesConfig(
            load_in_4bit=True, bnb_4bit_quant_type="nf4", bnb_4bit_use_double_quant=True,
            bnb_4bit_compute_dtype=torch.bfloat16 if torch.cuda.is_bf16_supported() else torch.float16)
        kwargs["device_map"] = {"": 0}
    else:
        kwargs["dtype"] = (torch.bfloat16 if cuda and torch.cuda.is_bf16_supported() else torch.float16) if cuda else torch.float32
    model = AutoModelForCausalLM.from_pretrained(base, **kwargs)
    if cuda and not qlora:
        model = model.to("cuda")
    from peft import LoraConfig, PeftModel, get_peft_model, prepare_model_for_kbit_training

    if adapter:
        model = PeftModel.from_pretrained(model, adapter, is_trainable=for_training)
    elif for_training:
        if cuda and qlora:
            model = prepare_model_for_kbit_training(model)
        model = get_peft_model(model, LoraConfig(r=16, lora_alpha=32, lora_dropout=0.05,
                                                 target_modules=LORA_TARGETS, task_type="CAUSAL_LM"))
    return tok, model


def prompt_text(tok, row: dict) -> str:
    msgs = [{"role": "system", "content": row["system"]}, {"role": "user", "content": row["user"]}]
    return tok.apply_chat_template(msgs, add_generation_prompt=True, tokenize=False)


def encode(tok, row: dict, max_len: int) -> tuple[list[int], list[int]]:
    p = tok(prompt_text(tok, row), add_special_tokens=False)["input_ids"]
    t = tok(row["target"] + tok.eos_token, add_special_tokens=False)["input_ids"]
    ids = (p + t)[:max_len]
    labels = ([-100] * len(p) + t)[:max_len]  # learn only the answer, not the prompt
    return ids, labels


def collate(batch, pad_id):
    n = max(len(x) for x, _ in batch)
    ids = torch.full((len(batch), n), pad_id)
    labels = torch.full((len(batch), n), -100)
    mask = torch.zeros((len(batch), n), dtype=torch.long)
    for i, (x, y) in enumerate(batch):
        ids[i, :len(x)] = torch.tensor(x)
        labels[i, :len(y)] = torch.tensor(y)
        mask[i, :len(x)] = 1
    return ids, labels, mask


def train(a):
    torch.manual_seed(a.seed)
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    ckpts = sorted(out.glob("checkpoint-*"), key=lambda p: int(p.name.split("-")[1]))
    resume = ckpts[-1] if ckpts else None
    tok, model = load_model(a.base, str(resume) if resume else None, a.qlora, for_training=True)
    device = next(model.parameters()).device
    rows = load_rows(Path(a.data) / "train.jsonl")
    data = [encode(tok, r, a.max_len) for r in rows]
    params = [p for p in model.parameters() if p.requires_grad]
    print(f"trainable params: {sum(p.numel() for p in params):,} of {sum(p.numel() for p in model.parameters()):,}")
    opt = torch.optim.AdamW(params, lr=a.lr, weight_decay=0.0)
    step = 0
    if resume and (resume / "trainer.pt").exists():
        st = torch.load(resume / "trainer.pt", weights_only=False)
        opt.load_state_dict(st["optimizer"])
        step = st["step"]
        print(f"resumed from {resume.name} at step {step}")
    log = (out / "metrics.jsonl").open("a")
    model.train()
    t0 = time.time()
    while step < a.steps:
        lr = a.lr * min(1.0, (step + 1) / a.warmup) * (0.5 * (1 + math.cos(math.pi * step / a.steps)))
        for g in opt.param_groups:
            g["lr"] = lr
        rng = random.Random(a.seed * 100003 + step)  # batches depend only on the step: exact resume
        total = 0.0
        for _ in range(a.grad_accum):
            batch = [data[rng.randrange(len(data))] for _ in range(a.batch)]
            ids, labels, mask = (t.to(device) for t in collate(batch, tok.pad_token_id))
            loss = model(input_ids=ids, attention_mask=mask, labels=labels).loss / a.grad_accum
            loss.backward()
            total += loss.item()
        torch.nn.utils.clip_grad_norm_(params, 1.0)
        opt.step()
        opt.zero_grad(set_to_none=True)
        step += 1
        if step % 10 == 0 or step == 1:
            rec = {"step": step, "loss": round(total, 4), "lr": lr, "sec": round(time.time() - t0, 1)}
            print(json.dumps(rec), flush=True)
            log.write(json.dumps(rec) + "\n")
            log.flush()
        if step % a.ckpt_every == 0 or step == a.steps:
            d = out / f"checkpoint-{step}"
            model.save_pretrained(d)
            torch.save({"optimizer": opt.state_dict(), "step": step}, d / "trainer.pt")
            for old in sorted(out.glob("checkpoint-*"), key=lambda p: int(p.name.split("-")[1]))[:-2]:
                import shutil
                shutil.rmtree(old)
    model.save_pretrained(out / "final")
    tok.save_pretrained(out / "final")
    print("saved", out / "final")


@torch.no_grad()
def evaluate(a):
    tok, model = load_model(a.base, a.adapter, a.qlora, for_training=False)
    model.eval()
    device = next(model.parameters()).device
    tok.padding_side = "left"
    rows = load_rows(Path(a.data) / "test.jsonl")[: a.limit or None]
    results = []
    for i in range(0, len(rows), a.batch):
        chunk = rows[i:i + a.batch]
        enc = tok([prompt_text(tok, r) for r in chunk], return_tensors="pt", padding=True, add_special_tokens=False).to(device)
        gen = model.generate(**enc, max_new_tokens=96, do_sample=False, pad_token_id=tok.pad_token_id)
        for r, g in zip(chunk, gen[:, enc["input_ids"].shape[1]:]):
            text = tok.decode(g, skip_special_tokens=True)
            obj = parse(text)
            ok, why = validate(obj)
            target = json.loads(r["target"])
            exact = ok and normalise(obj) == normalise(target)
            same_tool = ok and (("reply" in obj) == ("reply" in target)) and obj.get("tool") == target.get("tool")
            results.append({"user": r["user"], "now": r["now"], "category": r["category"], "output": text.strip()[:300],
                            "json": obj is not None, "valid": ok, "why": why, "tool_ok": same_tool, "exact": exact})
        print(f"{min(i + a.batch, len(rows))}/{len(rows)}", flush=True)
    n = len(results)
    cats = {}
    for r in results:
        c = cats.setdefault(r["category"], [0, 0])
        c[0] += r["exact"]
        c[1] += 1
    summary = {
        "base": a.base, "adapter": a.adapter, "examples": n,
        "json_rate": sum(r["json"] for r in results) / n,
        "valid_tool_request_rate": sum(r["valid"] for r in results) / n,
        "tool_accuracy": sum(r["tool_ok"] for r in results) / n,
        "exact_match": sum(r["exact"] for r in results) / n,
        "per_category_exact": {k: round(v[0] / v[1], 3) for k, v in sorted(cats.items())},
    }
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    (out / "eval_summary.json").write_text(json.dumps(summary, indent=2))
    with open(out / "eval_predictions.jsonl", "w", encoding="utf-8") as f:
        for r in results:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(json.dumps(summary, indent=2))


def export(a):
    tok, model = load_model(a.base, a.adapter, qlora=False, for_training=False)
    merged = model.merge_and_unload()
    out = Path(a.out)
    merged.save_pretrained(out, safe_serialization=True)
    tok.save_pretrained(out)
    print("merged model saved to", out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["train", "eval", "export"])
    ap.add_argument("--base", required=True)
    ap.add_argument("--adapter")
    ap.add_argument("--data", default="datasets/processed/toolcalls")
    ap.add_argument("--out", required=True)
    ap.add_argument("--steps", type=int, default=400)
    ap.add_argument("--batch", type=int, default=8)
    ap.add_argument("--grad-accum", type=int, default=1)
    ap.add_argument("--lr", type=float, default=2e-4)
    ap.add_argument("--warmup", type=int, default=20)
    ap.add_argument("--max-len", type=int, default=512)
    ap.add_argument("--ckpt-every", type=int, default=100)
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--qlora", action="store_true", help="4-bit base weights (CUDA only)")
    ap.add_argument("--seed", type=int, default=0)
    a = ap.parse_args()
    {"train": train, "eval": evaluate, "export": export}[a.cmd](a)


if __name__ == "__main__":
    main()

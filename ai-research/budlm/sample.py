"""Generate text from a checkpoint.

    python -m budlm.sample --run runs/tiny --tokenizer tokenizer/bud-bpe-8k.json --prompt "ROMEO:"
"""
from __future__ import annotations

import argparse

import torch

from .checkpoint import latest_checkpoint, load_checkpoint
from .model import BudLM, ModelConfig
from .tokenizer import load_tokenizer


def load_model(run_dir: str, device: str = "cpu") -> BudLM:
    ckpt = latest_checkpoint(run_dir)
    if ckpt is None:
        raise FileNotFoundError(f"no checkpoint in {run_dir}")
    state = load_checkpoint(ckpt, device)
    model = BudLM(ModelConfig(**state["config"]["model"])).to(device)
    model.load_state_dict(state["model"])
    model.eval()
    return model


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", required=True)
    ap.add_argument("--tokenizer", required=True)
    ap.add_argument("--prompt", default="")
    ap.add_argument("--tokens", type=int, default=120)
    ap.add_argument("--temperature", type=float, default=0.8)
    ap.add_argument("--seed", type=int, default=0)
    args = ap.parse_args()
    torch.manual_seed(args.seed)
    device = "cuda" if torch.cuda.is_available() else "cpu"
    tok = load_tokenizer(args.tokenizer)
    model = load_model(args.run, device)
    ids = tok.encode(args.prompt).ids or [tok.token_to_id("<|bos|>")]
    out = model.generate(torch.tensor([ids], device=device), args.tokens, args.temperature,
                         eos_id=tok.token_to_id("<|eos|>"))
    print(tok.decode(out[0].tolist()))


if __name__ == "__main__":
    main()

"""Dataset preparation and batching.

prepare: text files -> token files `train.bin` / `val.bin` (uint16) + `manifest.json` describing exactly
which sources and tokenizer produced them. The dataset *version* is a hash of those inputs, so every
checkpoint can record which data it was trained on.

    python -m budlm.data prepare --input raw.txt --tokenizer tok.json --out datasets/processed/shakespeare

Batches are a pure function of (seed, split, index): resuming at step N gives exactly the batches an
uninterrupted run would have seen — no data-loader state to save.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import time
from pathlib import Path

import numpy as np
import torch

from .tokenizer import file_sha256, load_tokenizer


def prepare(inputs: list[str], tokenizer_path: str, out_dir: str, val_fraction: float = 0.05, name: str | None = None) -> dict:
    tok = load_tokenizer(tokenizer_path)
    if tok.get_vocab_size() > 65535:
        raise ValueError("uint16 token files need a vocabulary below 65536")
    eos = tok.token_to_id("<|eos|>")
    ids: list[int] = []
    sources = []
    for path in inputs:
        text = Path(path).read_text(encoding="utf-8")
        ids.extend(tok.encode(text).ids)
        ids.append(eos)  # document boundary
        sources.append({"path": Path(path).name, "sha256": file_sha256(path), "chars": len(text)})
    arr = np.array(ids, dtype=np.uint16)
    n_val = max(1, int(len(arr) * val_fraction))
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    arr[:-n_val].tofile(out / "train.bin")
    arr[-n_val:].tofile(out / "val.bin")
    tok_hash = file_sha256(tokenizer_path)
    version = hashlib.sha256(json.dumps([s["sha256"] for s in sources] + [tok_hash, val_fraction]).encode()).hexdigest()[:12]
    manifest = {
        "name": name or out.name,
        "version": version,
        "created": time.strftime("%Y-%m-%dT%H:%M:%S"),
        "sources": sources,
        "tokenizer": {"file": Path(tokenizer_path).name, "sha256": tok_hash, "vocab_size": tok.get_vocab_size()},
        "dtype": "uint16",
        "train_tokens": int(len(arr) - n_val),
        "val_tokens": int(n_val),
        "val_fraction": val_fraction,
    }
    (out / "manifest.json").write_text(json.dumps(manifest, indent=2))
    return manifest


class TokenData:
    """Memory-mapped token files; batches drawn deterministically from (seed, split, index)."""

    SPLITS = {"train": 0, "val": 1}

    def __init__(self, data_dir: str, block_size: int, batch_size: int, seed: int):
        d = Path(data_dir)
        self.manifest = json.loads((d / "manifest.json").read_text())
        self.data = {s: np.memmap(d / f"{s}.bin", dtype=np.uint16, mode="r") for s in self.SPLITS}
        self.block_size, self.batch_size, self.seed = block_size, batch_size, seed
        for s, arr in self.data.items():
            if len(arr) <= block_size + 1:
                raise ValueError(f"{s} split has {len(arr)} tokens; need more than block_size+1={block_size + 1}")

    def batch(self, split: str, index: int, device: str = "cpu") -> tuple[torch.Tensor, torch.Tensor]:
        arr = self.data[split]
        rng = np.random.default_rng([self.seed, self.SPLITS[split], index])
        starts = rng.integers(0, len(arr) - self.block_size - 1, size=self.batch_size)
        x = np.stack([arr[i:i + self.block_size] for i in starts]).astype(np.int64)
        y = np.stack([arr[i + 1:i + 1 + self.block_size] for i in starts]).astype(np.int64)
        x, y = torch.from_numpy(x), torch.from_numpy(y)
        if device.startswith("cuda"):
            return x.pin_memory().to(device, non_blocking=True), y.pin_memory().to(device, non_blocking=True)
        return x.to(device), y.to(device)


def main():
    ap = argparse.ArgumentParser(description="Prepare a tokenised BUD dataset")
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("prepare")
    p.add_argument("--input", nargs="+", required=True)
    p.add_argument("--tokenizer", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--val-fraction", type=float, default=0.05)
    p.add_argument("--name")
    args = ap.parse_args()
    m = prepare(args.input, args.tokenizer, args.out, args.val_fraction, args.name)
    print(json.dumps({k: m[k] for k in ("name", "version", "train_tokens", "val_tokens")}))


if __name__ == "__main__":
    main()

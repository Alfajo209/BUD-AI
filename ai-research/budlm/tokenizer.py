"""BUD tokenizer: byte-level BPE trained on our own corpus.

Byte-level means any text (any language, emoji, code) can be encoded without "unknown" tokens.
Special tokens are reserved now so later chat / tool-call formats don't need a new tokenizer.

    python -m budlm.tokenizer train --input data.txt --vocab 8192 --out tokenizer/bud-bpe-8k.json
"""
from __future__ import annotations

import argparse
import hashlib
from pathlib import Path

from tokenizers import Tokenizer, decoders, models, pre_tokenizers, trainers

SPECIAL_TOKENS = [
    "<|pad|>", "<|bos|>", "<|eos|>",
    "<|system|>", "<|user|>", "<|assistant|>",
    "<|tool_call|>", "<|tool_result|>",
]


def train_tokenizer(files: list[str], vocab_size: int, out_path: str) -> Tokenizer:
    tok = Tokenizer(models.BPE())
    tok.pre_tokenizer = pre_tokenizers.ByteLevel(add_prefix_space=False)
    tok.decoder = decoders.ByteLevel()
    trainer = trainers.BpeTrainer(
        vocab_size=vocab_size,
        special_tokens=SPECIAL_TOKENS,
        initial_alphabet=pre_tokenizers.ByteLevel.alphabet(),
        min_frequency=2,
        show_progress=False,
    )
    tok.train(files, trainer)
    Path(out_path).parent.mkdir(parents=True, exist_ok=True)
    tok.save(out_path)
    return tok


def load_tokenizer(path: str) -> Tokenizer:
    return Tokenizer.from_file(path)


def file_sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser(description="Train the BUD byte-level BPE tokenizer")
    sub = ap.add_subparsers(dest="cmd", required=True)
    t = sub.add_parser("train")
    t.add_argument("--input", nargs="+", required=True)
    t.add_argument("--vocab", type=int, default=8192)
    t.add_argument("--out", required=True)
    args = ap.parse_args()
    tok = train_tokenizer(args.input, args.vocab, args.out)
    sample = "Hello BUD! Open WhatsApp and text Mom saying I'm on my way."
    ids = tok.encode(sample).ids
    print(f"vocab={tok.get_vocab_size()} saved={args.out} sha256={file_sha256(args.out)[:12]}")
    print(f"sample: {len(sample)} chars -> {len(ids)} tokens; round-trip ok={tok.decode(ids) == sample}")


if __name__ == "__main__":
    main()

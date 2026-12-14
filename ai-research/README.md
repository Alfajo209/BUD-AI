# BUD research environment (Track B: from-scratch model)

| Path | What |
|---|---|
| `budlm/model.py` | Decoder-only Transformer: RoPE, RMSNorm, SwiGLU, tied embeddings, causal attention |
| `budlm/tokenizer.py` | Byte-level BPE (own vocabulary, chat/tool special tokens reserved) |
| `budlm/data.py` | Tokenised, versioned datasets (`manifest.json`), deterministic batches |
| `budlm/train.py` | AdamW + warm-up/cosine, AMP on GPU, checkpoint/rotate/resume, metrics, SIGTERM-safe |
| `budlm/env.py` | GPU inspection and config recommendation |
| `configs/` | `tiny-cpu` (laptop test), `tiny-10m`, `small-25m` (T4/L4), `base-100m` (A100) |
| `tests/` | Acceptance tests (exact resume, rotation, causality, tokenizer round-trip) |

## Laptop (Git Bash, from `ai-research/`)
```
pip install -r requirements.txt
python -m pytest -q
python -m budlm.tokenizer train --input datasets/raw/tinyshakespeare.txt --vocab 8192 --out tokenizer/bud-bpe-8k.json
python -m budlm.data prepare --input datasets/raw/tinyshakespeare.txt --tokenizer tokenizer/bud-bpe-8k.json --out datasets/processed/shakespeare
python -m budlm.train --config configs/tiny-cpu.json --data datasets/processed/shakespeare --out ../experiments/logs/tiny
```
Run the train command again after an interruption: it resumes from the newest checkpoint.

## Colab
`colab/scratch-training/bud_scratch_training.ipynb` — inspects the GPU, keeps data/checkpoints on Google Drive.

Raw/processed datasets, tokenizer files and checkpoints are git-ignored.

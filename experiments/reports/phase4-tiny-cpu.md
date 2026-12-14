# Phase 4 acceptance run — tiny-cpu on the laptop (2026-12-14)

- Machine: i5-1155G7 CPU (4 threads), PyTorch 2.15 CPU. No GPU.
- Data: Tiny Shakespeare (1.1 MB, public domain) → BUD BPE 8k → 301,445 train / 15,865 val tokens (dataset version `da247fee9389`).
- Model: 1.90 M parameters (4 layers, 4 heads, d=128, context 128).

| Step | Event | Validation loss |
|---|---|---|
| 0 | start | — |
| 100 | checkpoint | 5.66 |
| 150 | **interrupted** (checkpoint written) | — |
| 150 | **resumed** with the same command | — |
| 200 | checkpoint | 5.30 |
| 300 | final checkpoint (3 kept by rotation) | 5.23 (ppl 187) |

Throughput ≈ 3.4k tokens/s on CPU (≈ 1 min per 150 steps). The sample already shows the play's
speaker/line structure. Unit test `test_checkpoint_rotation_and_exact_resume` proves an interrupted
and resumed run ends with the same weights as an uninterrupted run.

**Result: acceptance test passed** — a small model trains, saves checkpoints and resumes.
GPU runs (tiny-10m / small-25m) are for the owner to start on Colab with the notebook.

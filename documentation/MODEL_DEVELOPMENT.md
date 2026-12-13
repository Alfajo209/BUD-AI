# Model development

Two independent tracks. The useful assistant (Track A) is never blocked by research (Track B).

## Hardware budget
| Where | What it can do |
|---|---|
| HONOR X8a | CPU inference of a ≤ ~1.5B model at 4-bit (≈1 GB file). Vulkan path to be benchmarked. Storage is tight (8.2 GB free) |
| Laptop (i5-1155G7, 7.8 GB RAM, no NVIDIA GPU) | Development, small CPU inference (≤ ~3B at 4-bit) for the server prototype |
| Google Colab | All training. Free tier usually a T4 (16 GB) — **check the assigned GPU every session** |

## Track A — fine-tune an open-weight model
1. Shortlist small models by licence, size, tool-calling quality, quantisation support and
   llama.cpp compatibility (candidates to re-verify: Qwen 0.5–3B, Llama 3.2 1B/3B, Gemma, SmolLM2, Phi-mini).
2. Build the tool-call dataset from the tool registry (see DATASETS.md).
3. QLoRA fine-tune on Colab (TRL + PEFT), checkpoints to Google Drive.
4. Evaluate: valid-JSON rate, tool accuracy, argument accuracy, refusal/confirmation behaviour.
5. Merge, quantise to GGUF, write a manifest in `models/manifests/`, test on the phone.

On the phone, output is constrained with a llama.cpp grammar so every tool request is valid JSON.

## Track B — BUD foundation model from scratch
Decoder-only Transformer in PyTorch: BPE tokenizer, embeddings, RoPE, causal self-attention,
MLP, RMSNorm, LM head, AdamW, cosine schedule, checkpoint/resume, validation perplexity.
Progression: ~10M params (hours) → ~100M params (≈40 T4-hours across resumable sessions) → larger only if justified.

## Training infrastructure rules
- Never rely on Colab's temporary disk: checkpoints, logs and datasets go to Google Drive.
- Every run resumes from the latest checkpoint; keep the last N checkpoints (rotation).
- Log GPU type, memory, dataset version, hyperparameters and metrics to `experiments/`.

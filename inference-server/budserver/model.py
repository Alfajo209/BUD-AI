"""Loads BUD's own fine-tuned model and turns one request into one JSON object.

The prompt is built by the same `toolschema.system_prompt` used for training (ai-research/fine-tuning), so
the server, the training data and the evaluation can never drift apart.
"""
from __future__ import annotations

import sys
import threading
from datetime import datetime
from pathlib import Path
from typing import Protocol

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ai-research" / "fine-tuning"))
import toolschema  # noqa: E402


class Generator(Protocol):
    name: str

    def generate(self, now: datetime, text: str) -> str: ...


class BudModel:
    """Base model + LoRA adapter (or a merged export). CPU works; a CUDA GPU is used when present."""

    def __init__(self, base: str, adapter: str | None = None, max_new_tokens: int = 96):
        import torch
        from finetune_lora import load_model, prompt_text

        self._torch = torch
        self._prompt_text = prompt_text
        self.tok, self.model = load_model(base, adapter, qlora=False, for_training=False)
        self.model.eval()
        self.device = next(self.model.parameters()).device
        self.max_new_tokens = max_new_tokens
        self.name = f"{base}" + (f" + {Path(adapter).name}" if adapter else "")
        self._lock = threading.Lock()  # one generation at a time: predictable memory on small hardware

    def generate(self, now: datetime, text: str) -> str:
        row = {"system": toolschema.system_prompt(now), "user": text}
        prompt = self._prompt_text(self.tok, row)
        enc = self.tok(prompt, return_tensors="pt", add_special_tokens=False).to(self.device)
        with self._lock, self._torch.inference_mode():
            out = self.model.generate(**enc, max_new_tokens=self.max_new_tokens, do_sample=False,
                                      pad_token_id=self.tok.pad_token_id)
        return self.tok.decode(out[0, enc["input_ids"].shape[1]:], skip_special_tokens=True)


def interpret(raw: str) -> tuple[dict | None, bool, str]:
    """Parse and validate model output with the same rules as the phone's ToolRegistry."""
    obj = toolschema.parse(raw)
    ok, why = toolschema.validate(obj)
    return (obj if ok else None), ok, why

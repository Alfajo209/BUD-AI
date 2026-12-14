"""Phase 4 acceptance tests: the scratch model trains, saves checkpoints and resumes exactly.

    cd ai-research && python -m pytest -q
"""
import json
from pathlib import Path

import pytest
import torch

from budlm.checkpoint import list_checkpoints, load_checkpoint
from budlm.data import TokenData, prepare
from budlm.model import BudLM, ModelConfig
from budlm.tokenizer import load_tokenizer, train_tokenizer
from budlm.train import TrainConfig, lr_at, train

TEXT = ("BUD is a voice assistant. It opens apps, prepares messages and sets reminders. " * 40 +
        "The quick brown fox jumps over the lazy dog. 0123456789 🙂 வணக்கம்\n") * 6


@pytest.fixture(scope="module")
def dataset(tmp_path_factory):
    d = tmp_path_factory.mktemp("data")
    src = d / "corpus.txt"
    src.write_text(TEXT, encoding="utf-8")
    tok_path = str(d / "tok.json")
    train_tokenizer([str(src)], 512, tok_path)
    out = d / "processed"
    prepare([str(src)], tok_path, str(out), val_fraction=0.1)
    return str(out), tok_path


def tiny_config(**kw) -> TrainConfig:
    c = TrainConfig(batch_size=4, max_steps=12, lr=3e-3, min_lr=3e-4, warmup_steps=3, eval_interval=6,
                    eval_batches=2, log_interval=3, ckpt_interval=4, keep_last=2,
                    model=ModelConfig(vocab_size=512, block_size=32, n_layer=2, n_head=2, n_embd=32, dropout=0.1))
    for k, v in kw.items():
        setattr(c, k, v)
    return c


def test_tokenizer_round_trip(dataset):
    _, tok_path = dataset
    tok = load_tokenizer(tok_path)
    for s in ["Open WhatsApp", "வணக்கம் 🙂", "remind me at 6 pm", ""]:
        assert tok.decode(tok.encode(s).ids) == s
    assert tok.token_to_id("<|tool_call|>") is not None


def test_dataset_manifest_and_batches(dataset):
    data_dir, _ = dataset
    m = json.loads((Path(data_dir) / "manifest.json").read_text())
    assert m["train_tokens"] > 0 and m["val_tokens"] > 0 and len(m["version"]) == 12
    d = TokenData(data_dir, block_size=32, batch_size=4, seed=1)
    x1, y1 = d.batch("train", 7)
    x2, _ = d.batch("train", 7)
    assert torch.equal(x1, x2), "batches must be reproducible"
    assert torch.equal(x1[:, 1:], y1[:, :-1]), "targets are inputs shifted by one"


def test_model_shapes_and_causality():
    cfg = ModelConfig(vocab_size=100, block_size=16, n_layer=2, n_head=2, n_embd=32)
    m = BudLM(cfg).eval()
    x = torch.randint(0, 100, (2, 16))
    logits, loss = m(x, x)
    assert logits.shape == (2, 16, 100) and loss.item() > 0
    # Changing a future token must not change earlier predictions.
    x2 = x.clone()
    x2[:, -1] = (x2[:, -1] + 1) % 100
    l2, _ = m(x2, x2)
    assert torch.allclose(logits[:, :-1], l2[:, :-1], atol=1e-5)
    out = m.generate(x[:, :4], 5, top_k=10)
    assert out.shape == (2, 9)


def test_lr_schedule():
    c = tiny_config()
    assert lr_at(0, c) < lr_at(2, c) <= c.lr * (1 + 1e-9)
    assert lr_at(c.max_steps, c) == pytest.approx(c.min_lr)


def test_training_reduces_loss(dataset, tmp_path):
    data_dir, _ = dataset
    res = train(tiny_config(max_steps=40, eval_interval=40), data_dir, str(tmp_path / "run"), "cpu", quiet=True)
    records = [json.loads(l) for l in (tmp_path / "run" / "metrics.jsonl").read_text().splitlines()]
    losses = [r["loss"] for r in records if "loss" in r]
    assert losses[-1] < losses[0] * 0.8, losses
    assert res["step"] == 40


def test_checkpoint_rotation_and_exact_resume(dataset, tmp_path):
    data_dir, _ = dataset
    # Uninterrupted run.
    full = tmp_path / "full"
    train(tiny_config(), data_dir, str(full), "cpu", quiet=True)
    # Interrupted at step 6 (between checkpoints), then resumed in a fresh call.
    part = tmp_path / "part"
    r1 = train(tiny_config(), data_dir, str(part), "cpu", stop_after=6, quiet=True)
    assert r1["step"] == 6
    assert any(p.name == "ckpt_0000006.pt" for p in list_checkpoints(part))
    r2 = train(tiny_config(), data_dir, str(part), "cpu", quiet=True)
    assert r2["step"] == 12

    a = load_checkpoint(list_checkpoints(full)[-1])
    b = load_checkpoint(list_checkpoints(part)[-1])
    assert a["step"] == b["step"] == 12
    for k in a["model"]:
        assert torch.allclose(a["model"][k], b["model"][k], atol=1e-6), f"{k} differs after resume"
    # Rotation keeps only the newest `keep_last` checkpoints.
    assert len(list_checkpoints(full)) == 2
    assert "resume" in (part / "metrics.jsonl").read_text()


def test_resume_refuses_different_model(dataset, tmp_path):
    data_dir, _ = dataset
    run = tmp_path / "run"
    train(tiny_config(max_steps=4), data_dir, str(run), "cpu", quiet=True)
    bigger = tiny_config(max_steps=8)
    bigger.model = ModelConfig(vocab_size=512, block_size=32, n_layer=3, n_head=2, n_embd=32)
    with pytest.raises(ValueError, match="different model shape"):
        train(bigger, data_dir, str(run), "cpu", quiet=True)

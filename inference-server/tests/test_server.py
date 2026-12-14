"""Server tests with a stand-in generator (no model download). Run: python -m pytest tests -q"""
from __future__ import annotations

import sys
from datetime import datetime
from pathlib import Path

from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from budserver.app import create_app  # noqa: E402
from budserver.security import hash_token, pairing_code, token_matches  # noqa: E402

TOKEN = "test-token-123"
NOW = "2026-12-14T10:00:00"


class Scripted:
    """Returns fixed text and counts calls. It is a test double, never used by the real server."""

    name = "scripted"

    def __init__(self, out: str):
        self.out, self.calls = out, 0

    def generate(self, now: datetime, text: str) -> str:
        self.calls += 1
        return self.out


def client(out='{"tool": "flashlight", "args": {"state": "on"}}', per_minute=30):
    gen = Scripted(out)
    return TestClient(create_app(hash_token(TOKEN), gen, per_minute=per_minute)), gen


def body(rid="req-00000001", text="turn on the torch"):
    return {"text": text, "now": NOW, "request_id": rid}


AUTH = {"Authorization": f"Bearer {TOKEN}"}


def test_health_needs_no_token_and_reveals_little():
    c, _ = client()
    r = c.get("/v1/health")
    assert r.status_code == 200 and r.json()["model_loaded"] is True


def test_missing_or_wrong_token_is_refused():
    c, gen = client()
    assert c.post("/v1/plan", json=body()).status_code == 401
    assert c.post("/v1/plan", json=body(), headers={"Authorization": "Bearer nope"}).status_code == 401
    assert gen.calls == 0


def test_valid_tool_request():
    c, _ = client()
    r = c.post("/v1/plan", json=body(), headers=AUTH).json()
    assert r["valid"] and r["result"] == {"tool": "flashlight", "args": {"state": "on"}}


def test_invalid_model_output_is_reported_not_passed_on():
    c, _ = client('{"tool": "format_phone", "args": {}}')
    r = c.post("/v1/plan", json=body(), headers=AUTH).json()
    assert not r["valid"] and r["result"] is None and "unknown tool" in r["reason"]


def test_retry_with_same_request_id_gets_same_answer_without_rerunning():
    c, gen = client()
    a = c.post("/v1/plan", json=body(), headers=AUTH).json()
    b = c.post("/v1/plan", json=body(), headers=AUTH).json()
    assert a == b and gen.calls == 1


def test_input_limits():
    c, _ = client()
    assert c.post("/v1/plan", json=body(text="x" * 501), headers=AUTH).status_code == 422
    assert c.post("/v1/plan", json=body(rid="bad id!"), headers=AUTH).status_code == 422


def test_rate_limit():
    c, _ = client(per_minute=2)
    codes = [c.post("/v1/plan", json=body(rid=f"req-0000000{i}"), headers=AUTH).status_code for i in range(3)]
    assert codes == [200, 200, 429]


def test_token_hashing_and_pairing_code():
    assert token_matches(TOKEN, hash_token(TOKEN)) and not token_matches("x", hash_token(TOKEN))
    assert pairing_code("192.168.1.5", 8443, "abc", "ff") == "bud1:https://192.168.1.5:8443#t=abc&fp=ff"


def test_auth_is_checked_before_the_body():
    """The phone's connection test sends an empty body: 401 means wrong token, 422 means paired correctly."""
    c, gen = client()
    assert c.post("/v1/plan", json={}).status_code == 401
    assert c.post("/v1/plan", json={}, headers=AUTH).status_code == 422
    assert gen.calls == 0

"""HTTP API.

GET  /v1/health  no auth. Is the server up, is a model loaded. Reveals nothing about requests.
POST /v1/plan    bearer token. {text, now, request_id} -> one validated tool request or reply.

Privacy: request text is never written to logs or disk. Only timing and validity are logged.
Duplicates: the answer for a request_id is remembered for 10 minutes, so a phone that timed out and retries
gets the same answer instead of a second, possibly different, plan. (Execution itself only happens on the
phone, through one-time confirmation tokens.)
"""
from __future__ import annotations

import asyncio
import logging
import time
from collections import OrderedDict, deque
from datetime import datetime

from fastapi import Depends, FastAPI, HTTPException, Request
from pydantic import BaseModel, Field

from . import __version__
from .model import Generator, interpret
from .security import token_matches

log = logging.getLogger("budserver")


class PlanRequest(BaseModel):
    text: str = Field(min_length=1, max_length=500)
    now: datetime = Field(description="The phone's local time, so 'tomorrow at 7' means the user's tomorrow")
    request_id: str = Field(min_length=8, max_length=64, pattern=r"^[A-Za-z0-9_-]+$")


class PlanResponse(BaseModel):
    request_id: str
    valid: bool
    result: dict | None
    reason: str
    model: str
    ms: int


class Replay:
    """Remembers recent answers by request_id."""

    def __init__(self, ttl_s: float = 600, size: int = 256):
        self.ttl, self.size = ttl_s, size
        self.items: OrderedDict[str, tuple[float, PlanResponse]] = OrderedDict()

    def get(self, key: str) -> PlanResponse | None:
        hit = self.items.get(key)
        if hit and time.monotonic() - hit[0] < self.ttl:
            return hit[1]
        return None

    def put(self, key: str, value: PlanResponse) -> None:
        self.items[key] = (time.monotonic(), value)
        self.items.move_to_end(key)
        while len(self.items) > self.size:
            self.items.popitem(last=False)


class RateLimit:
    """At most `per_minute` requests in any 60 s window (the server serves one owner)."""

    def __init__(self, per_minute: int):
        self.per_minute = per_minute
        self.hits: deque[float] = deque()

    def allow(self) -> bool:
        now = time.monotonic()
        while self.hits and now - self.hits[0] > 60:
            self.hits.popleft()
        if len(self.hits) >= self.per_minute:
            return False
        self.hits.append(now)
        return True


def create_app(token_hash: str, model: Generator | None, per_minute: int = 30, timeout_s: float = 30) -> FastAPI:
    app = FastAPI(title="BUD server", version=__version__, docs_url=None, redoc_url=None, openapi_url=None)
    replay, limit = Replay(), RateLimit(per_minute)
    busy = asyncio.Semaphore(1)

    def authorised(request: Request) -> None:
        header = request.headers.get("authorization", "")
        token = header[7:] if header.lower().startswith("bearer ") else None
        if not token_matches(token, token_hash):
            raise HTTPException(status_code=401, detail="Not paired with this server")

    @app.get("/v1/health")
    def health() -> dict:
        return {"status": "ok", "version": __version__, "model_loaded": model is not None}

    @app.post("/v1/plan", response_model=PlanResponse, dependencies=[Depends(authorised)])
    async def plan(req: PlanRequest) -> PlanResponse:
        cached = replay.get(req.request_id)
        if cached:
            return cached
        if model is None:
            raise HTTPException(status_code=503, detail="No model loaded")
        if not limit.allow():
            raise HTTPException(status_code=429, detail="Too many requests")
        start = time.monotonic()
        async with busy:
            try:
                raw = await asyncio.wait_for(asyncio.to_thread(model.generate, req.now, req.text), timeout_s)
            except asyncio.TimeoutError:
                raise HTTPException(status_code=504, detail="Model took too long")
        result, ok, why = interpret(raw)
        ms = int((time.monotonic() - start) * 1000)
        log.info("plan valid=%s reason=%s ms=%d", ok, why, ms)  # never the text itself
        answer = PlanResponse(request_id=req.request_id, valid=ok, result=result, reason=why, model=model.name, ms=ms)
        replay.put(req.request_id, answer)
        return answer

    return app

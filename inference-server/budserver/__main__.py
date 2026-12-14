"""Command line for the BUD server. Run from the `inference-server` folder (Git Bash or PowerShell).

    python -m budserver setup            # once: certificate + access token, prints the pairing code
    python -m budserver pair             # new token (the old one stops working), prints a new pairing code
    python -m budserver serve --base HuggingFaceTB/SmolLM2-135M-Instruct --adapter ../ai-research/runs/smol-lora/final

`server.json`, `tls/` and the pairing code are secrets of this machine and are git-ignored.
"""
from __future__ import annotations

import argparse
import json
import logging
import socket
from pathlib import Path

from .security import cert_fingerprint, hash_token, make_self_signed, new_token, pairing_code

HERE = Path(__file__).resolve().parents[1]
CONFIG = HERE / "server.json"
TLS = HERE / "tls"


def lan_address() -> str:
    """This machine's address on the local network (a UDP 'connect' sends no packets)."""
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
        try:
            s.connect(("10.255.255.255", 1))
            return s.getsockname()[0]
        except OSError:
            return "127.0.0.1"


def load_config() -> dict:
    if not CONFIG.exists():
        raise SystemExit("Not set up yet. Run: python -m budserver setup")
    return json.loads(CONFIG.read_text())


def issue_token(cfg: dict) -> None:
    token = new_token()
    cfg["token_hash"] = hash_token(token)
    CONFIG.write_text(json.dumps(cfg, indent=2))
    fp = cert_fingerprint(Path(cfg["cert"])) if cfg.get("tls") else None
    print("\nPairing code (shown once; type or paste it into BUD > Settings > BUD server):\n")
    print("   ", pairing_code(cfg["host"], cfg["port"], token, fp), "\n")


def setup(a) -> None:
    host = a.host or lan_address()
    cfg = {"host": host, "port": a.port, "tls": not a.no_tls}
    if cfg["tls"]:
        cert, key = TLS / "cert.pem", TLS / "key.pem"
        make_self_signed(cert, key, sorted({host, "localhost", "127.0.0.1"}))
        cfg.update(cert=str(cert), key=str(key))
    issue_token(cfg)


def serve(a) -> None:
    import uvicorn

    from .app import create_app
    from .model import BudModel

    cfg = load_config()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    model = BudModel(a.base, a.adapter)
    app = create_app(cfg["token_hash"], model, per_minute=a.per_minute)
    tls = {"ssl_certfile": cfg["cert"], "ssl_keyfile": cfg["key"]} if cfg.get("tls") else {}
    print(f"BUD server on {'https' if tls else 'http'}://{cfg['host']}:{cfg['port']}  model: {model.name}")
    uvicorn.run(app, host=a.bind, port=cfg["port"], log_level="warning", access_log=False, **tls)


def main() -> None:
    ap = argparse.ArgumentParser(prog="budserver")
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("setup")
    s.add_argument("--host", help="address the phone will use (default: this PC's LAN address)")
    s.add_argument("--port", type=int, default=8443)
    s.add_argument("--no-tls", action="store_true", help="plain HTTP (testing over adb reverse only)")
    sub.add_parser("pair")
    v = sub.add_parser("serve")
    v.add_argument("--base", required=True)
    v.add_argument("--adapter")
    v.add_argument("--bind", default="0.0.0.0")
    v.add_argument("--per-minute", type=int, default=30)
    a = ap.parse_args()
    if a.cmd == "setup":
        setup(a)
    elif a.cmd == "pair":
        issue_token(load_config())
    else:
        serve(a)


if __name__ == "__main__":
    main()

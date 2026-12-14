"""Secrets and TLS for the BUD server.

* The access token is shown ONCE (inside the pairing code) and only its SHA-256 hash is stored, so the
  server's config file never holds a usable secret in plain text.
* TLS uses a self-signed certificate. The phone pins that certificate's SHA-256 fingerprint (it comes in
  the pairing code), so no public certificate authority is needed and a different certificate is refused.
"""
from __future__ import annotations

import hashlib
import hmac
import secrets
import shutil
import ssl
import subprocess
from pathlib import Path


def new_token() -> str:
    return secrets.token_urlsafe(24)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def token_matches(presented: str | None, stored_hash: str) -> bool:
    if not presented or not stored_hash:
        return False
    return hmac.compare_digest(hash_token(presented), stored_hash)


def make_self_signed(cert: Path, key: Path, hosts: list[str]) -> None:
    """Create a 2-year self-signed certificate with openssl (ships with Git for Windows)."""
    exe = shutil.which("openssl")
    if exe is None:
        raise RuntimeError("openssl not found. Run this from Git Bash, or install OpenSSL.")
    cert.parent.mkdir(parents=True, exist_ok=True)
    san = ",".join(f"IP:{h}" if h.replace(".", "").isdigit() else f"DNS:{h}" for h in hosts)
    subprocess.run(
        [exe, "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-nodes",
         "-days", "730", "-subj", "/CN=BUD server", "-addext", f"subjectAltName={san}",
         "-keyout", str(key), "-out", str(cert)],
        check=True, capture_output=True,
    )


def cert_fingerprint(cert: Path) -> str:
    """SHA-256 of the DER certificate, lowercase hex: what the phone pins."""
    der = ssl.PEM_cert_to_DER_cert(cert.read_text())
    return hashlib.sha256(der).hexdigest()


def pairing_code(host: str, port: int, token: str, fingerprint: str | None) -> str:
    scheme = "https" if fingerprint else "http"
    code = f"bud1:{scheme}://{host}:{port}#t={token}"
    return code + (f"&fp={fingerprint}" if fingerprint else "")

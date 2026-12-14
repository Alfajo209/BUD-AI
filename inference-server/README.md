# BUD server (Phase 8)

Runs **BUD's own model** on a computer you control. The phone sends the text of a request; the server
answers with **one structured tool request** (or a short reply). The server never executes anything — the
phone validates the answer again and runs it through its own permission and confirmation layer. If the
server is off, unreachable, slow, or its answer fails validation, the phone understands the request with
its on-phone rules and says so under the reply.

## Security
| Concern | What the server does |
|---|---|
| Who may use it | Bearer token. Only its SHA-256 hash is stored (`server.json`). The token is shown once, inside the pairing code. `pair` issues a new one and revokes the old one. |
| Eavesdropping / impersonation | TLS with a self-signed certificate. The phone **pins** the certificate's SHA-256 (from the pairing code) and refuses any other certificate. |
| Privacy | Request text is never logged or stored. Logs contain only validity, reason and timing. No audio is ever sent. |
| Abuse | 500-character limit, 30 requests/minute, one generation at a time, 30 s timeout. |
| Duplicate execution | A retry with the same `request_id` gets the remembered answer (10 min) instead of a new plan. Execution itself only happens on the phone, behind one-time confirmation tokens. |
| Secrets in git | `server.json` and `tls/` are git-ignored. |

## Run it (Git Bash, from `inference-server/`)
```
pip install -r requirements.txt            # plus ai-research/requirements.txt for the model
python -m pytest tests -q                  # 9 tests, no model download
python -m budserver setup                  # once: certificate + token; prints the pairing code
python -m budserver serve --base HuggingFaceTB/SmolLM2-135M-Instruct --adapter ../ai-research/runs/smol-lora/final
```
On the phone: **Settings → AI configuration → BUD server**, enter the pairing code, tap **Pair**. BUD only
saves the pairing after the server answered over the pinned connection and accepted the token.

Phone and PC on the same Wi-Fi: `setup` uses the PC's LAN address. Allow the port in Windows Firewall
(PowerShell as administrator):
```
New-NetFirewallRule -DisplayName "BUD server" -Direction Inbound -Protocol TCP -LocalPort 8443 -Action Allow -Profile Private
```
Over USB instead (what the Phase 8 test used): `python -m budserver setup --host 127.0.0.1`, start `serve
--bind 127.0.0.1`, then `adb reverse tcp:8443 tcp:8443`.

## API
* `GET /v1/health` → `{"status":"ok","version":…,"model_loaded":true}` (no token; reveals nothing about requests)
* `POST /v1/plan` with `Authorization: Bearer <token>` and `{"text","now","request_id"}` →
  `{"request_id","valid","result","reason","model","ms"}`. `now` is the phone's local time, so "tomorrow at 7"
  means the user's tomorrow. The prompt is built by `ai-research/fine-tuning/toolschema.py`, the same code
  used for training and evaluation.

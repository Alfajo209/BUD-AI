# Security and autonomy

## Autonomy levels
| Level | Behaviour |
|---|---|
| 1 Informational | Answers only |
| 2 Assisted | Prepares actions, user confirms every one |
| 3 Controlled | Runs approved low-risk actions; asks before sensitive ones |
| 4 Advanced | Multi-step workflows inside user-approved permissions and limits |

## Always require confirmation
Sending messages · placing calls · payments · deleting important files · sharing private
information · installing apps · changing security settings · anything irreversible.

## Execution pipeline
Model → structured tool request → schema validation → permission check → confirmation (if
required) → execution → verification → honest report. The model cannot run code, shell commands
or unregistered operations.

## Other rules
- Emergency stop: one control cancels the running plan and all queued actions.
- Duplicate protection: each action has an idempotency key so retries after a timeout never repeat a send/call.
- Secrets (server tokens) live in Android Keystore-backed storage, never in plain text.
- Phone ↔ server traffic is TLS with token authentication.
- Never bypass Android authentication, payment confirmation or other apps' protections.
- No audio is stored without explicit permission.

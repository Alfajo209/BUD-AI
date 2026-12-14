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

## Implemented in Phase 3 (`android/android-tools`)
- **Only registered tools.** `ToolRegistry.validate` refuses unknown tools, unknown or missing arguments,
  wrong types, out-of-range numbers and malformed date-times before anything runs.
- **Resolve without side effects.** Contacts, app names and times are resolved first; ambiguity becomes a
  choice card, a missing permission becomes a permission card — never a guess.
- **Confirmation held by the executor.** `Risk.CONFIRM` tools (messages) return a one-time token. Only the
  UI's Confirm button or a whole-utterance spoken "yes" can redeem it; it runs once, expires after 2 minutes,
  and is dropped on Cancel, "no", or any new request (unit-tested: no double execution, no late execution).
- **Hand-off instead of silent action.** BUD has no CALL_PHONE, SEND_SMS or calendar-write permission.
  Calls open the dialer, messages open Messages/WhatsApp, alarms/timers open Clock, reminders open the
  calendar — the user presses Call / Send / Save. Results say so honestly ("Finish in the opened app").
- **Verification where Android allows it.** Flashlight waits for the torch callback; volume reads the level back.
- **Contacts** (`READ_CONTACTS`) is requested only when the user names a person, searches only that name,
  and stores nothing. Without it, numbers still work.

## Other rules
- Emergency stop: one control cancels the running plan and all queued actions.
- Duplicate protection: each action has an idempotency key so retries after a timeout never repeat a send/call.
- Secrets (server tokens) live in Android Keystore-backed storage, never in plain text.
- Phone ↔ server traffic is TLS with token authentication.
- Never bypass Android authentication, payment confirmation or other apps' protections.
- No audio is stored without explicit permission.

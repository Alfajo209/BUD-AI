# BUD AI — Project status

_Last updated: 2026-12-14_

| Phase | State |
|---|---|
| 0 Research & audit | ✅ Complete — audit approved; facts recorded in `documentation/` |
| 1 Android foundation | ✅ Acceptance test passed on HONOR X8a |
| 2 Voice | 🔶 Implemented; microphone permission was granted on the phone — **spoken round-trip still to be confirmed by the owner** |
| 3 First Android tools | ✅ Acceptance test passed on HONOR X8a (2026-12-14); 2 UI fixes made during testing |
| 4 AI research environment | ✅ Acceptance test passed on the laptop (train → checkpoint → interrupt → resume); Colab notebook ready for the owner |
| 5–10 | Not started |

## Phase 1 — result on HONOR X8a (release build)
- Installs and opens. Cold start: **0.64–0.95 s** (debug build: 2.3 s). APK: 1.4 MB.
- Cosmic Blue is the default; the layout fits the 1080×2388 screen at the user's density (408).
- Verified on device: home screen, battery quick action (Processing → Executing ring → Done), status card.

### Rendering performance (home screen, idle)
| | Before | After optimisation |
|---|---|---|
| Frames drawn per second | ~46 at uneven times | steady 30 (aligned clocks) |
| GPU time per frame | 15–16 ms | 12 ms |
| Frame completion (median) | 38 ms (debug), 22–24 ms (release) | 24–27 ms, inside the 33 ms budget |
| BUD CPU (one core = 100%) | 61–89% | ~67% |

Changes: static sky cached in an offscreen layer; stars on their own layer at 15 fps; orb glow
cached and only faded/scaled; orb idles at 30 fps; all animation clocks tick on one shared grid.

⚠️ **Pending:** the clock-sleep change (fewer CPU wake-ups) is installed but not yet measured cleanly —
the phone was in use during both attempts.
Idle CPU should come down further before Phase 7 (the model needs the CPU).

## Phase 2 — Voice (implemented)
New Gradle module `android/voice` (no UI, no app logic):
- `SpeechInput` — push-to-talk with Android `SpeechRecognizer` inside the app (no pop-up). Prefers the
  phone's on-device recogniser, falls back to the standard one if the on-device one can't serve the
  request. Partial results, microphone level, confidence scores, honest error messages. Default language
  English (India); English (US/UK) selectable. Audio is never stored.
- `SpeechOutput` — Google TTS with voice choice, rate, pitch, assistant audio attributes; interruptible.

App:
- `RECORD_AUDIO` requested on first mic tap; permanent denial leads to Android settings.
- Mic button: tap to talk, tap again (stop icon) to finish. Orb waveform follows the voice level.
  Live transcript on Home and as a pending bubble in Conversation; Cancel available.
- Replies spoken after voice input by default (Always / After voice input / Never). Failures are spoken too.
- Tapping the orb while BUD speaks stops it; tapping the mic interrupts speech and starts listening.
- Phones without an in-app recogniser keep the Stage 1 system pop-up (no functionality removed).
- Settings › Voice: speak mode, voice, rate, pitch, Test voice, recognition language, on-device preference.
  Settings › Permissions: live microphone status, Allow button, link to Android settings.
- Unit tests: recognition error mapping, confidence parsing, level normalisation, speak-mode rules.

Verified so far: build + unit tests pass; release APK installs on the HONOR X8a and declares RECORD_AUDIO.
Not yet verified on the phone: recognition, spoken replies, on-device recogniser behaviour (the phone was in use).

Deferred decisions: Hilt is not introduced yet (two modules, manual DI is simpler for now — revisit when
`agent`/`memory` modules arrive). Offline engines (Vosk / whisper.cpp) are evaluated later if Google's
on-device recogniser proves inadequate for Indian English.

## Phase 3 — First Android tools (implemented)
New Gradle module `android/android-tools` (no UI):
- `ToolSpec` / `ToolCall` / `ToolResult` — the structured tool-request format the BUD model will emit in Phase 5
  (`{"tool": "open_app", "args": {"name": "WhatsApp"}}`).
- `ToolRegistry` — schema validation of every request. `ToolExecutor` — the validation + permission layer:
  resolve → (confirm) → execute → report; one-time, expiring confirmation tokens.
- Tools (11): `open_app`, `open_camera`, `open_settings` (16 pages/panels), `flashlight` (verified),
  `set_volume` (verified), `device_info` (battery/storage/time/date), `prepare_call` (dialer),
  `prepare_message` (SMS or WhatsApp, **asks first**), `set_alarm`, `set_timer` (Clock app),
  `create_reminder` (calendar event).

App:
- `RulePlanner` + `TimeParser` (offline understanding until the Phase 5 model) produce the same `ToolCall`s.
- `ToolEngine` replaces the Stage 1 `LocalCommandEngine`; old `CommandParser`/`DeviceActions` removed —
  every Stage 1 command still works through the new tools.
- Confirmation, choice (e.g. two contacts) and permission cards in Conversation and on Home; spoken
  "yes"/"no"/"the second one" answer them. New orb state **Waiting for confirmation** (amber halo, 30 fps).
- Capabilities screen generated from the registry (only tools available on this phone).
- Settings: Contacts permission status/allow, confirmation policy, link to Capabilities.
- Permissions added: `READ_CONTACTS` (runtime, only when a name is used), `SET_ALARM` (normal).
  Package visibility: launcher apps + WhatsApp only (no QUERY_ALL_PACKAGES).
- Unit tests: 18 in `android-tools` (validation, confirm-once, expiry, decline, app matching, phone numbers),
  16 in `app` (planner phrasings for apps/settings/calls/messages/reminders/alarms/timers, time parsing).

Limits (honest): BUD never sends, calls or saves by itself — the opened app finishes the action. WhatsApp
needs a number with a country code (taken from the SIM country when possible). BUD-owned reminder
notifications and multi-step tasks come later.

### Phase 3 — result on HONOR X8a (release build, 2026-12-14)
| Check | Result |
|---|---|
| "open youtube" | ✅ YouTube opened |
| "open instagrm" (typo) | ✅ Instagram opened (fuzzy match) |
| "open qwertyzap" (missing) | ✅ "I couldn't find an app called …", error orb |
| "turn on wifi" | ✅ Wi-Fi settings opened, switch left to the user |
| "text 12345 saying …" | ✅ Confirmation card, amber "Waiting for confirmation" orb |
| Cancel on the card | ✅ "Okay, I've cancelled that. Nothing was done." — Messages not opened |
| Typed "yes" on the card | ✅ Messages opened with the text filled in |
| flashlight on/off | ✅ "Checked" (torch callback) |
| volume up/down | ✅ "Checked" (read back 93% → 87%) |

Fixed during testing:
- Home: with the keyboard open and a confirmation card showing, the input bar was pushed off screen.
  Now the keyboard closes on send, extras hide while typing, and the card area scrolls (input always visible).
- Confirmation/choice/permission buttons ignore taps for 0.6 s after the card appears or moves, so a
  layout shift under the finger can never approve an action.

⚠️ **Test incident:** while testing with adb, two test texts ("second test", "fifth test") were sent to
the number 12345 from Google Messages. BUD cannot send SMS (no permission); the Send button was pressed in
Messages — either by a person or by an adb-injected Enter key (Android treats adb keys as a physical
keyboard, where Enter can mean Send). Future device tests use taps only and never a real messaging target.

### Phase 3 checks for the owner
1. "Open YouTube" → YouTube opens. "Open Instagrm" (missing app) → honest "couldn't find" message.
2. "Turn on Wi-Fi" → Wi-Fi settings open with an explanation.
3. "Call Mom" → Contacts permission card → Allow → dialer shows Mom's number (not called).
4. "Text Mom saying I'm on my way" → confirmation card + amber orb → Cancel → nothing opens.
   Repeat → say "yes" → Messages opens with the text; press Send yourself.
5. "Send a WhatsApp message to <contact> saying hi" → confirm → WhatsApp chat opens with text.
6. "Remind me to drink water in 1 hour" → calendar opens with the event → Save.
7. "Set a timer for 1 minute", "Set an alarm for 7 am", "Volume to 30%", "Flashlight on/off".

## Phase 4 — AI research environment (Track B)
`ai-research/budlm`: tokenizer (byte-level BPE, special chat/tool tokens), from-scratch Transformer
(RoPE, RMSNorm, SwiGLU), versioned datasets, resumable training with atomic + rotated checkpoints,
SIGTERM-safe saving, JSONL metrics with GPU memory, GPU-based config recommendation.
Tests: 7 pass (incl. exact resume). Laptop run: see `experiments/reports/phase4-tiny-cpu.md`.
Colab: `colab/scratch-training/bud_scratch_training.ipynb` (owner runs it; data and checkpoints on Drive).

## Repository
- Android project moved to `android/` (history preserved; backup tag `stage1-backup`).
- Spec folder structure, `CLAUDE.md` and `documentation/` added. Model weights are git-ignored.

## Open decisions (owner)
- Server hardware: this laptop (CPU only, ≤ ~3B models) for now; NVIDIA GPU machine later?
- Colab tier (free / Pro / Pro+).
- Old `com.gatcha.os` app on the phone: keep or uninstall; is its source available?
- Free some phone storage (8.2 GB free) before Phase 7.

# BUD AI — Project status

_Last updated: 2026-12-14 (night)_

| Phase | State |
|---|---|
| 0 Research & audit | ✅ Complete — audit approved; facts recorded in `documentation/` |
| 1 Android foundation | ✅ Acceptance test passed on HONOR X8a |
| 2 Voice | ✅ Spoken requests recognised on-device and answered on HONOR X8a (2026-12-14, see Phase 9 tests) |
| 3 First Android tools | ✅ Acceptance test passed on HONOR X8a (2026-12-14); 2 UI fixes made during testing |
| 4 AI research environment | ✅ Acceptance test passed on the laptop (train → checkpoint → interrupt → resume); Colab notebook ready for the owner |
| 5 First useful BUD model | 🔶 Code, dataset and Colab notebook ready; baseline measured (0 % valid). **Training must run on Colab**: the laptop cannot fine-tune (see below) |
| 6 Agent | ✅ Multi-step task + emergency stop passed on HONOR X8a |
| 7 Local inference on the phone | ⛔ Blocked: needs the owner's approval to add llama.cpp (see below). NDK r27c + CMake 3.22.1 installed |
| 8 Self-hosted server + routing | ✅ Phone paired with the server over pinned TLS and fell back to local understanding on the phone |
| 9 Entry points | ✅ Assistant gesture (ACTION_ASSIST), "Talk to BUD" shortcut and Quick Settings tile start listening on HONOR X8a. Wake word, accessibility and notifications are "Coming later" |
| 10 Testing & release | 🔶 0.9.0 release APK built and tested; owner-key signing ready (`documentation/RELEASE.md`). 1.0 needs Phases 5 and 7 |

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

## Phase 5 — First useful BUD model (Track A)
`ai-research/fine-tuning/`: `toolschema.py` (the tool schema and the same validation rules as the phone's
ToolRegistry), `gen_toolcalls.py` (3,000 train / 400 test examples generated by BUD's own code; test uses
held-out phrasings and values), `finetune_lora.py` (LoRA on CPU, QLoRA on CUDA, loss on the answer only;
train / eval / export). Colab: `colab/fine-tuning/bud_toolcaller_qlora.ipynb` (Qwen2.5-0.5B or 1.5B).

| Model | JSON | Valid tool request | Exact |
|---|---|---|---|
| SmolLM2-135M-Instruct, untrained (100 test examples) | 2 % | 0 % | 0 % |
| After fine-tuning | — not yet measured — | | |

**Why training did not run here:** the laptop has 8 GB RAM with ~0.3–0.8 GB free while VS Code, Edge and the
system run. Training needs ~3 GB. Batch 8 crashed (out of memory). Batch 2 × 4 then paged to disk: in 5.7 h it
completed only 1 step (926 CPU-seconds) and was stopped. **Owner action:** run the Colab notebook (T4 GPU,
≈20–40 min). Then evaluate and serve the result with the BUD server.

## Phase 6 — Agent
- Planner splits a request into up to 4 steps ("and", "then", "after that", commas), but only when **every**
  part is a request on its own ("text Mom saying buy milk and eggs" stays one message).
- Steps that change the phone run first. At most one step may open another app or screen, and it runs last,
  because Android blocks background apps from opening screens. Each result is checked. A failure stops
  the plan and reports ✓ done / ✗ failed / Not done. Nothing is retried silently.
- **Emergency stop**: a Stop button in the Conversation top bar and in the Home task card while BUD works
  or waits for confirmation. It cancels the run, listening and speech, and drops any held confirmation token.

| Test on HONOR X8a (release) | Result |
|---|---|
| "turn on the flashlight and set volume to 30%" | ✅ both steps, each checked (volume 33 % = nearest of 15 steps) |
| Same kind of request, Stop tapped 0.25 s after sending | ✅ "Stopped. Nothing else will run." Torch and volume unchanged |

## Phase 7 — Local inference on the phone (blocked)
Plan: llama.cpp (C/C++, MIT licence) built with the NDK as a new `:llm` module for arm64-v8a. The fine-tuned
model is converted to GGUF Q8_0 (~145 MB for 135M, ~530 MB for 0.5B). It is pushed to the app's own
storage, not bundled in the APK. JSON output is grammar-constrained, and the planner falls back to rules.
**Blocked:** adding llama.cpp to the repository as a git submodule (pinned to release b13263) needs the
owner's explicit approval. It also needs a fine-tuned model from Phase 5 first.

## Phase 8 — Self-hosted server + routing
`inference-server/` (see its README): FastAPI. Only a hash of the access token is stored. TLS uses a
self-signed certificate that the phone pins by SHA-256. Limits: 500 characters per request,
30 requests/minute, one generation at a time. A retry with the same request_id gets the same answer.
Request text never goes into logs. 9 tests pass.
Phone: Settings → AI configuration → BUD server (pairing code, test, on/off, forget). The token is
encrypted with the Android Keystore. Requests go to the server first. Multi-step, greetings and help stay
on the phone. Every reply says what understood it.

| Test on HONOR X8a (release, server on laptop via `adb reverse`) | Result |
|---|---|
| Pair with code | ✅ "Paired. The server answered and accepted this phone." |
| "turn off the flashlight", server running the *untrained* base model | ✅ server answered in 11.7 s, answer failed validation, phone handled it: "On-phone rules · The server's answer failed validation…" |
| Request with the server stopped | ✅ "Server unavailable (the server can't be reached), so the phone handled it" (first build said "certificate doesn't match"; fixed) |

## Phase 9 — Entry points
Every entry point only starts **push-to-talk**, through the same microphone-permission check as the mic button.
BUD never listens in the background, and nothing claims an always-on wake word.
- **Assistant gesture:** MainActivity handles `android.intent.action.ASSIST`, so BUD can be chosen as Android's
  digital assistant app. Settings shows whether BUD holds the role and opens Android's own setting (apps may not
  take this role themselves). The phone's current assistant is still Google; switching is the owner's choice.
- **App shortcut** "Talk to BUD" (long-press the launcher icon) and **Quick Settings tile** "Talk to BUD".
- If another screen (e.g. Settings) is open, BUD returns to Home and listens.
- Coming later, honestly labelled: wake word ("Hey BUD" needs an on-device keyword model plus a
  foreground microphone service), accessibility-based control, reading notifications (needs explicit
  notification-access permission).

| Test on HONOR X8a (release 0.9.0) | Result |
|---|---|
| Listen intent (what the shortcut and tile send) from the launcher | ✅ BUD opened listening on-device (green mic indicator) |
| `ACTION_ASSIST` while Settings was open | ✅ returned to Home and listened |
| Quick Settings tile (added, tapped, removed again with `cmd statusbar`) | ✅ opened BUD listening |
| Spoken "hey Bird" (someone near the phone) | ✅ recognised, greeting reply: Phase 2 round-trip confirmed |
| Spoken "call ashwith" | ✅ recognised, "I couldn't find "ashwith" in your contacts…": no call, honest failure |

## Phase 10 — Spec section 18 scenarios (HONOR X8a, release builds, 2026-12-14)
| Scenario | Result |
|---|---|
| Open an installed app | ✅ "open youtube", fuzzy "open instagrm" (Phase 3) |
| Prepare a WhatsApp message | 🔶 confirmation card works for SMS and WhatsApp; opening WhatsApp with a real contact was not done (no real messaging targets in tests) |
| Ask for confirmation before sending | ✅ card + amber orb; Cancel → nothing done (Phase 3) |
| Create a reminder | ✅ "remind me to drink water tomorrow at 9 am" → Calendar "New event", Drink water, 15 Dec 2026 9:00 (discarded) |
| Multi-step task | ✅ flashlight + volume, both checked (Phase 6) |
| Missing app | ✅ "open qwertyzap" → honest failure (Phase 3) |
| Unavailable server | ✅ phone handled it, said why (Phase 8) |
| Invalid tool request | ✅ server answer failed validation → phone handled it (Phase 8); registry unit tests |
| Refuse unauthorised access | ✅ server: missing/wrong token → 401, model never runs (tests); phone pins the certificate |
| Offline operation | 🔶 all understanding and tools work without a server (shown with the server stopped); not re-tested in airplane mode |
| Restart recovery | ✅ force-stop → cold start 463 ms, server pairing restored (Keystore token), no stale confirmation |
| Approved memory | ⛔ Memory system not built yet ("Coming later") |
| No duplicate execution after a timeout | ✅ one-time confirmation tokens (unit tests); server replays the same answer for a repeated request_id (tests) |
| Emergency stop | ✅ (Phase 6) |

Tests: Android 41 unit tests, research 7, server 9 — all pass. `lintRelease`: no errors (one false positive
in `WallpaperImageCache` suppressed with a comment).

### What stands between 0.9.0 and 1.0
1. **Phase 5:** run `colab/fine-tuning/bud_toolcaller_qlora.ipynb`, evaluate, then serve the model with `budserver`.
2. **Phase 7:** approve adding llama.cpp, then the on-phone model can be built and measured.
3. Memory (approved facts only, separate from training), wake word: later phases of the spec.
4. Sign with your own key (`documentation/RELEASE.md`).

## Repository
- Android project moved to `android/` (history preserved; backup tag `stage1-backup`).
- Spec folder structure, `CLAUDE.md` and `documentation/` added. Model weights are git-ignored.

## Open decisions (owner)
- Server hardware: this laptop (CPU only, ≤ ~3B models) for now; NVIDIA GPU machine later?
- Colab tier (free / Pro / Pro+).
- Old `com.gatcha.os` app on the phone: keep or uninstall; is its source available?
- Free some phone storage (8.2 GB free) before Phase 7.
- Approve adding llama.cpp (git submodule) for Phase 7.
- Run `colab/fine-tuning/bud_toolcaller_qlora.ipynb` (Phase 5) and share the eval summary.

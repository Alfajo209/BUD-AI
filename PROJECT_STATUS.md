# BUD AI — Project status

_Last updated: 2026-12-13_

| Phase | State |
|---|---|
| 0 Research & audit | ✅ Complete — audit approved; facts recorded in `documentation/` |
| 1 Android foundation | ✅ Acceptance test passed on HONOR X8a |
| 2 Voice | 🔶 Implemented and built — **acceptance test (speak → spoken reply) pending on the phone by the owner** |
| 3–10 | Not started |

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

## Repository
- Android project moved to `android/` (history preserved; backup tag `stage1-backup`).
- Spec folder structure, `CLAUDE.md` and `documentation/` added. Model weights are git-ignored.

## Open decisions (owner)
- Server hardware: this laptop (CPU only, ≤ ~3B models) for now; NVIDIA GPU machine later?
- Colab tier (free / Pro / Pro+).
- Old `com.gatcha.os` app on the phone: keep or uninstall; is its source available?
- Free some phone storage (8.2 GB free) before Phase 7.

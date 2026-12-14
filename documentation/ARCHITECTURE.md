# BUD AI — Architecture

BUD is three systems that work together but can each run on their own.

```
┌──────────────────────── HONOR X8a ────────────────────────┐        ┌──── Self-hosted server ────┐
│  BUD Android app (Kotlin, Jetpack Compose)                 │        │  inference-server/ (FastAPI)│
│                                                            │  TLS + │  larger BUD model           │
│  UI ─► BUD Core ─► Brain (local model) ──► Planner         │◄──────►│  routing, auth, memory sync │
│            │            ▲                    │             │  token │                             │
│            │       Knowledge / Memory        ▼             │        └─────────────────────────────┘
│            │                              ToolBrain        │
│            │                                 │ structured tool request (JSON)
│            ▼                                 ▼             │        ┌──── Google Colab (GPU) ─────┐
│        Voice (STT/TTS)        Security ─► Executor ─► Verifier      │  ai-research/ + colab/      │
│                               (permissions,  (Android    (checks    │  training, evaluation,      │
│                                confirmation)  tools)      result)   │  quantisation, export       │
└────────────────────────────────────────────────────────────┘        └─────────────────────────────┘
```

## Rules that shape the design
1. **The model never executes anything.** It produces a structured tool request (JSON). The Security
   layer validates it against the tool registry's schema and the user's permissions, asks for
   confirmation when required, and only then does the Executor run it.
2. **Never claim success because a tool was called.** The Verifier checks the observable result and
   the response reports what actually happened.
3. **Offline first.** Supported device operations work with no network and no server.
4. **No third-party LLM API.** Intelligence comes from BUD's own fine-tuned and from-scratch models.
5. **Memory and training are separate.** Nothing the user says becomes training data automatically.

## Android app modules (target)
The app starts as one module (`android/app`) and is split only when a phase needs it, so it always builds.

| Module | Responsibility | Introduced in |
|---|---|---|
| `app` | UI, navigation, theme (Stage 1) | Phase 1 ✅ |
| `voice` | Speech recognition, TTS, push-to-talk, wake word | Phase 2 ✅ (wake word: Phase 9) |
| `android-tools` | Tool registry, validation/confirmation executor, Android operations | Phase 3 ✅ |
| `agent` | Intent, context, planner, tool selector, verifier, recovery | Phase 6 ✅ inside `app` (`assistant/`: RulePlanner multi-step, ToolEngine verification + stop-on-failure); separate module when it grows |
| `security` | Permission engine, autonomy levels, confirmation, emergency stop | Phase 6 ✅ confirmation tokens (`ToolExecutor`) + emergency stop; autonomy levels later |
| `memory` | Room database of user-approved memories | Not built yet |
| `ai-runtime` | Local model inference (llama.cpp via JNI) | Phase 7 (blocked: needs approval to add llama.cpp) |
| `core` / `data` | Shared models, DataStore, networking to the server | Phase 8 ✅ `app/data/server` (pairing, pinned-TLS client, Keystore-encrypted token); `assistant/understanding/Understanding.kt` routes server → phone fallback |

## Dependency injection
Manual (`AppContainer` + ViewModel factories) while there are only three small modules. Hilt is planned once the
`agent`, `memory` and `android-tools` modules exist.

## Current state
See [`PROJECT_STATUS.md`](../PROJECT_STATUS.md).

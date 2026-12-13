# CLAUDE.md — working on BUD AI

BUD AI is an Android voice assistant with its own AI models. Full specification: the owner's master
spec (summarised in `documentation/`). Current progress: `PROJECT_STATUS.md`.

## Non-negotiable rules
- Normal installable Android app. No custom OS, no launcher, no root, no bootloader or firmware changes.
- **No third-party LLM API as BUD's intelligence.** Colab is for GPU training only.
- Keep both model tracks: fine-tuned open-weight model (Track A) and from-scratch Transformer (Track B).
- No dummy buttons, no fake AI responses, never claim an incomplete feature works. Label planned features "Coming later".
- The model emits structured tool requests; a separate validation + permission layer approves every action.
- Confirmation required for messages, calls, payments, deletions, sharing private data, installs, security changes, irreversible actions.
- Work phase by phase. Report each phase's result and **wait for approval** before the next major phase.
- Test on the real HONOR X8a. Check storage/RAM before downloading any model or dataset.
- Back up (git commit/tag) before significant refactoring. Update `PROJECT_STATUS.md` after each phase.
- The owner is a beginner-to-intermediate engineer: explain decisions, name the terminal for each command.

## Layout
- `android/` — Gradle project (run Gradle from here). App code: `android/app/src/main/java/com/bud/ai/`.
- `ai-research/`, `colab/` — model research and Colab notebooks.
- `inference-server/` — self-hosted FastAPI server (Phase 8).
- `models/` — weights are git-ignored; only `models/manifests/` is tracked.
- `documentation/` — architecture, Android integration facts, model/dataset plans, security, roadmap.

## Commands (Git Bash or PowerShell, from `android/`)
```
./gradlew assembleDebug testDebugUnitTest     # debug build + unit tests
./gradlew assembleRelease                     # minified release (signed with debug key for testing)
```
Phone (adb at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, serial `AH8M6R2C20000471`):
```
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.bud.ai/.MainActivity
adb shell dumpsys gfxinfo com.bud.ai          # frame performance
```
In Git Bash set `MSYS_NO_PATHCONV=1` before `adb shell` commands that contain `/paths`.
Measure performance on **release** builds only — debug Compose builds are several times slower.

## Performance budget (Helio G88 / Mali-G52)
Continuous animations must stay cheap: read animation clocks only in draw/graphicsLayer lambdas,
cache static full-screen drawing in offscreen layers, keep idle animation ≤ 30 fps on the shared
clock grid (`ui/theme/Motion.kt`). The CPU must stay free for local model inference.

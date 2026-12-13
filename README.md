# BUD AI

**Your phone. Your intelligence. Your control.**

BUD AI is an Android voice assistant with its own AI: a model we fine-tune and, in parallel, one we
build from scratch. It runs on the phone with an optional self-hosted server, and controls supported
phone features through authorised Android APIs.

| Area | Folder |
|---|---|
| Android app (Kotlin, Jetpack Compose) | [`android/`](android/) |
| Model research | [`ai-research/`](ai-research/) |
| Colab training notebooks | [`colab/`](colab/) |
| Self-hosted inference server | [`inference-server/`](inference-server/) |
| Model manifests (weights not in Git) | [`models/`](models/) |
| Documentation | [`documentation/`](documentation/) |
| Experiment logs and reports | [`experiments/`](experiments/) |

Status: see [`PROJECT_STATUS.md`](PROJECT_STATUS.md). Roadmap: [`documentation/ROADMAP.md`](documentation/ROADMAP.md).

## Build the app
Requires JDK 17+ and Android SDK 35.
```
cd android
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

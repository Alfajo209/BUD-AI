# Android integration — HONOR X8a

Facts marked ✅ were verified on the device over adb on 2026-12-13. ⚠️ = not yet tested.

## Device
| | |
|---|---|
| Model / OS | ✅ CRT-LX2, Android 14 (SDK 34), MagicOS 8.0.0, patch 2026-11-01 |
| SoC | ✅ MT6769 (Helio G88): 2× Cortex-A75 2.0 GHz + 6× Cortex-A55 1.8 GHz, arm64-v8a |
| GPU | ✅ Mali-G52 MC2, OpenGL ES 3.2, Vulkan 1.1 |
| RAM | ✅ 7.6 GiB, ~3.7 GB available at idle |
| Storage | ✅ 106 GB, **only 8.2 GB free** |
| Display | ✅ 1080×2388, 60/90 Hz, density overridden to 408 (~424 dp wide). Panel type ⚠️ |
| Battery managers | ✅ `com.hihonor.powergenie`, `com.hihonor.systemmanager` present |

## Assistant entry points
| Entry point | Status |
|---|---|
| Default digital assistant role | ✅ Settings screens exist (`ManageAssistActivity`, default apps). Google holds the role now. BUD needs a VoiceInteractionService + session service + RecognitionService, then the user selects it manually (the role cannot be requested by pop-up). Gesture that triggers it on HONOR ⚠️ |
| Hardware/DSP hotword ("Hey Google"-style) | ❌ Requires privileged system permissions — not available to an installed app |
| "Hey BUD" via app wake-word | ⚠️ Possible only as a microphone foreground service started while BUD is visible: persistent notification + mic indicator, cannot start at boot on Android 14, battery cost, may be killed by HONOR battery management |
| Push-to-talk, Quick Settings tile, widget, shortcut, notification action | Reliable — preferred |

## Speech
- ✅ Google speech recognition service and Android System Intelligence recognition service installed.
- ✅ Default TTS engine: Google Text-to-Speech.
- ⚠️ On-device (`createOnDeviceSpeechRecognizer`) availability and Indian English accuracy.
- Offline alternatives to evaluate: Vosk (`vosk-model-small-en-in`, ~40 MB), whisper.cpp tiny/base.

## Device operations — what Android allows
| Operation | Method |
|---|---|
| Flashlight, volume, battery, storage | Direct API |
| Wi-Fi, Bluetooth, internet | ✅ Settings panels resolve — user taps the toggle (apps cannot toggle these directly on current Android) |
| Brightness | Direct after the user grants "Modify system settings" |
| Do Not Disturb | Direct after the user grants notification-policy access |
| Calls | `ACTION_DIAL` (no permission, user presses call) or `ACTION_CALL` + `CALL_PHONE` + BUD confirmation |
| SMS | `smsto:` intent (user presses send). ✅ Default SMS app: Google Messages |
| WhatsApp | ✅ Installed. No public send API: open chat with pre-filled text; user presses Send |
| Reminders | Clock/Calendar intents; own exact alarms need user-granted "Alarms & reminders" (✅ screen exists) |
| Photos / contacts | System photo picker / contact picker (no permission) or runtime permissions |
| Notifications | NotificationListenerService with explicit user grant. ✅ An adb-installed app (GATCHA) was able to get this grant on this phone |
| UI automation | AccessibilityService, explicit user activation, never for auth/payment/security screens |

## Other apps on the device
- ✅ `com.gatcha.os` v0.2.0 (old prototype, adb-installed 2026-12-12) holds notification-listener access. Source not found on the development laptop. Left untouched pending the owner's decision.

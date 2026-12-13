# BUD AI

**Your phone. Your intelligence. Your control.**

BUD AI is an Android assistant built with Jetpack Compose and Material 3.

## Stage 1: interface and Cosmic Blue design system

- BUD branding: four-point concave sparkle logo (red/yellow/green/blue), wordmark and tagline
- Cosmic Blue procedural background (OLED black, white and electric-blue stars, dust, four-point flares)
- Animated AI orb with eight states (idle, listening, processing, planning, executing, speaking, success, error) in three styles
- Home, Conversation, Settings and Theme Studio screens
- Theme Studio with live preview: Cosmic Blue / Dark / Light, wallpapers, custom image import, accent colour, text size, orb style, animations, star intensity, restore defaults. Saved with DataStore.
- On-device command engine: time, date, battery, storage, flashlight, camera, Wi-Fi and Bluetooth settings
- Voice input through the system speech recogniser; replies can be read aloud with text-to-speech

## Build

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

Requires JDK 17+ and Android SDK 35. minSdk 26.

## Layout

```
app/src/main/java/com/bud/ai/
  MainActivity.kt, BudApplication.kt
  assistant/          engine, command parser, device actions, speech, orb state, messages
  data/preferences/   DataStore repositories, theme model, wallpaper storage
  ui/theme/           colours, palette, typography, shapes, motion, theme
  ui/components/      logo, cosmic background, AI orb, shared components, voice input
  ui/navigation/      nav host
  ui/home | conversation | settings | themestudio | assistant
```

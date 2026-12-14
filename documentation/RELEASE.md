# Release (Phase 10)

## 1. Create your signing key (once, PowerShell)
The key proves future updates come from you. Keep it **outside the repository** and back it up (losing it
means you can never update the installed app). `keytool` asks for the passwords; they are never written to a file.
```
New-Item -ItemType Directory -Force $HOME\bud-keys
keytool -genkeypair -v -keystore $HOME\bud-keys\bud-release.jks -alias bud -keyalg RSA -keysize 3072 -validity 10000
```

## 2. Build the signed release (PowerShell, from `android\`)
Passwords live only in this terminal session:
```
$env:BUD_KEYSTORE = "$HOME\bud-keys\bud-release.jks"
$env:BUD_KEY_ALIAS = "bud"
$env:BUD_KEYSTORE_PASSWORD = Read-Host "Keystore password"
$env:BUD_KEY_PASSWORD = Read-Host "Key password"
.\gradlew testDebugUnitTest lintRelease assembleRelease
```
Without these variables the release build is signed with the **debug key** (fine for testing on your own
phone, not for distribution). Gradle prints which key it used.

Note: an APK signed with your key cannot update one signed with the debug key. Uninstall the test build once
(`adb uninstall com.bud.ai`, this clears BUD's settings) before installing the first properly signed one.

## 3. Install on the HONOR X8a (PowerShell)
```
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
```

## 4. Release checklist
- [ ] `testDebugUnitTest` green (Android), `python -m pytest` green in `ai-research/` and `inference-server/`
- [ ] `lintRelease` has no errors
- [ ] Spec section 18 scenarios re-run on the phone (table in `PROJECT_STATUS.md`)
- [ ] Cold start and idle frame time measured on the release build (`adb shell dumpsys gfxinfo com.bud.ai`)
- [ ] `versionCode` raised, `versionName` set, `PROJECT_STATUS.md` updated, git tag `vX.Y.Z` pushed

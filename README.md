# Vani

Vani is an on-device Android voice assistant for earbuds. The [product requirements](PRD.md) define the launch scope and the release gates for the 6 GB Galaxy M35.

| Folder | Purpose |
|---|---|
| [android/](android/) | Kotlin and Jetpack Compose app. Keep audio sessions, speech, local inference, tool execution, and storage as separate responsibilities within the app. |
| [backend/](backend/) | Authenticated gateway for online services such as web search, Places, Routes, and any approved online inference. |
| [evaluation/](evaluation/) | Fixtures for tool routing, languages, speaker matching, and memory, plus device benchmark protocols and results. |
| [research/](research/) | Architecture research, product decisions, and Android tooling inventory. |
| [visuals/](visuals/) | Voice architecture and tool decision diagrams. |

The Android folder follows the conventional main, local test, and instrumented test source sets. The Android project uses the starter application ID com.vani.assistant. Backend framework and provider selection are open.

Use synthetic or appropriately consented evaluation fixtures. Keep private recordings, speaker profiles, provider credentials, and model binaries out of the source tree.

Track implementation in the [execution plan](EXECUTION_PLAN.md).

## Android build

Install JDK 17, Android SDK Platform 36, and SDK Build Tools 36.0.0. Set ANDROID_HOME to the SDK path or let Android Studio configure it locally. The first build resolves dependencies from Google Maven and Maven Central.

From the android directory in PowerShell:

    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest

The debug APK is generated at android/app/build/outputs/apk/debug/app-debug.apk. This command runs without a connected phone.
### Optional sherpa-onnx debug build

From the Android directory, run:

    .\setup-sherpa.ps1
    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest -PwithSherpa=true

The setup script downloads the official sherpa-onnx 2.0.3 Android AAR and checks the published SHA-256. The opt-in build compiles the streaming recognizer adapter against that runtime. The ordinary debug build remains available without the AAR. Model files must be provisioned separately. See [model candidates](evaluation/MODEL_CANDIDATES.md).

### Streaming calculator lab

Run the Windows smoke script to provision the verified English model locally, then build the lab variant from the Android directory:

    ..\evaluation\device-benchmarks\zipformer-smoke.ps1
    .\setup-sherpa.ps1
    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest -PwithSherpa=true -PwithSherpaModel=true

Only the opt-in debug APK includes the four model files. The build verifies their SHA-256 digests before packaging. The lab can be opened from Vani's calculator screen. It can use the phone mic or request a supported headset communication route. It runs a single English calculation in the foreground and uses Android's installed offline voice to read the result. No model or SDK archive is committed. The lab is for evaluation while model licensing and distribution are reviewed.

## Android tools and gateway checks

The **Android tools** screen offers encrypted local notes with a 90-day retention window, a permission-gated calendar view, event drafts reviewed and saved in Android Calendar, a scoped contact number picker, dialer handoff, and Maps handoff. The screen requires an unlocked device for private actions. Notes can be edited and deleted in the app.

The [gateway](backend/README.md) can be tested locally with npm ci and npm test from backend. Its tests use fixture credentials and provider responses. Android account sign-in and live provider validation are pending.

Build the Android instrumentation APK with the :app:assembleDebugAndroidTest task. Run :app:connectedDebugAndroidTest on an authorized phone or emulator. The instrumentation suite covers the calculator screen and actual Room database behavior.

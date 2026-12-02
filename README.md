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

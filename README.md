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

### Headset test lab

Run the Windows smoke script to provision the verified English model locally, then build the lab variant from the Android directory:

    ..\evaluation\device-benchmarks\zipformer-smoke.ps1
    .\setup-sherpa.ps1
    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest -PwithSherpa=true -PwithSherpaModel=true

Only the opt-in debug APK includes the four model files. The build verifies their SHA-256 digests before packaging. Open Headset test lab from the main screen. It can use the phone mic or request a supported headset communication route. It listens for one English question at a time in the foreground and uses Android's installed offline voice to read the result. No model or SDK archive is committed. The lab is for evaluation while model licensing and distribution are reviewed.

## Android tools and gateway checks

The **Android tools** screen offers encrypted local notes with a 90-day retention window, a permission-gated calendar view, event drafts reviewed and saved in Android Calendar, a scoped contact number picker, dialer handoff, and Maps handoff. The screen requires an unlocked device for private actions. Notes can be edited and deleted in the app.

The [gateway](backend/README.md) can be tested locally with npm ci and npm test from backend. Its tests use fixture credentials and provider responses. Android account sign-in and live provider validation are pending.

Build the Android instrumentation APK with the :app:assembleDebugAndroidTest task. Run :app:connectedDebugAndroidTest on an authorized phone or emulator. The instrumentation suite covers the calculator screen and actual Room database behavior.

## Ask Vani

The main screen accepts typed and spoken questions. Calculator, current time, and today's date work immediately. For general questions, download the pinned Qwen 2.5 1.5B model (1.6 GB) once, or import the supported Gemma 3 1B int4 LiteRT file (584 MB) after obtaining it from its official model page. Vani verifies the SHA-256 digest and stores model weights in app-private storage. Weights are separate from the APK.

The model streams text on-device and keeps a short in-memory follow-up context. Model output cannot trigger Android actions. Ask a current-information question to get a browser handoff. The existing authenticated backend is still separate from the app. The opt-in headset test lab uses the same local model.

## Android agent tools

The generalist uses one local Qwen model and delegates tool validation to Organizer, Communication, Navigation, or Device. Clear requests can use the same delegates without loading the model. Android handles actual provider permissions and app-to-app handoff. One reviewed action is allowed per request. Tool proposals are never executed directly by the model.

| Delegate | Actions |
|---|---|
| Organizer | Read today's calendar, review a calendar event draft, save a local encrypted note |
| Communication | Choose a contact number, open the dialer, review an SMS draft |
| Navigation | Open Maps directions |
| Device | Open Clock for an alarm or timer, open Camera, open a supported Settings page |

Try “Set a timer for 5 minutes” or “Take a note: bring the umbrella” before downloading the model. With Qwen installed, try “I need to find my way to Delhi Station. Please open directions.” Vani previews the exact action. The model does not receive contact records or calendar contents. A calendar draft or message remains editable in the destination app, where the user decides whether to save or send it.

This registry can grow as each capability gains a validation policy and device test. App availability and platform permissions vary by device.

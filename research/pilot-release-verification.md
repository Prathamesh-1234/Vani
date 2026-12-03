# Vani pilot release verification

December 3, 2026 · Samsung Galaxy M35 · Gemma 4 E2B

**Product decision.** The Android build is a developer pilot for offline answers, reviewed tool actions and foreground voice. A wider release requires hardware evidence for the earbud experience, background activation and production integrations. Treat the M35 test results as evidence for the workflows exercised below.

## Master control and UI

| Area | Behavior to verify |
| --- | --- |
| Chat | The master switch stays above the scrolling conversation, setup and composer. The paused screen hides the ask and microphone controls. Switching on makes Vani ready for an explicit request. |
| Headset | The same switch controls the foreground headset view. Pausing stops capture and queued speech, releases the selected communication route, and invalidates the current result. Connecting to an earbud or turning the assistant on requires a new explicit input to start capture. |
| Tool review | Pause is available inside the review dialog. A pending action is discarded and never reappears when Vani resumes. Existing argument validation and unlock checks still apply to all accepted actions. An action already handed to another app is controlled by that app. |
| Android tools | The Notes, Calendar, Phone and Maps screen uses the same theme and switch. Pausing dismisses pending deletion, clears visible note contents and invalidates outstanding Android permission or picker results. Saved notes remain on the device. |
| Android Quick Settings | Add the Vani tile from **Setup & tools** on supported Android versions or through the system tile editor. The tile uses the same persisted state. Locked-device reactivation uses Android's unlock prompt. |
| Interruptions | Partially generated text and pending callbacks are discarded when the master switch is turned off. Native decoding receives a cancellation request. A synchronous native load can return before its resources are released. No new turn starts automatically. |

## Results on the M35

- 42 JVM tests, 8 M35 instrumentation tests and 5 gateway loopback tests passed. Android Lint reported zero errors and 16 warnings, including SDK, dependency, backup and app-icon items. Provider loopback tests used fixtures.
- On-device checks covered pause and resume, activity recreation, aborting a Gemma turn, dropping a pending Android action, and sharing state between chat and headset. The Quick Settings tile independently paused and restored the same persisted state.
- Android audio diagnostics showed a phone-microphone recording start and stop in the same voice session when the in-app switch was pressed. The Android tools screen hid its note editor while paused. The pass used the phone microphone.
- Typed checks covered Gemma answers and a contextual follow-up, calculator, browser offer, and the offline classifier's 10-minute timer review and cancellation. The classifier avoided six Gemma calls in 12 fixed routing cases. Its warmed text-router p50 was 0.568 ms and p95 was 0.946 ms over 1,200 iterations. These measurements exclude microphone and playback.
- The dark-theme home and paused screens were visually inspected on the M35. The master switch stayed in the same position. The paused screen removed the command composer. TalkBack, larger text settings, the light theme on a device, and real earbud playback still require dedicated checks.

## Verification and release gates

| Workflow | Evidence required | Pilot decision |
| --- | --- | --- |
| Master switch, restore and confirmation | Android UI checks for pause, resume, recreation, in-progress Gemma cancellation, headset state sharing and stale confirmations. Verify Quick Settings independently from the app UI. | Required for this build. |
| Offline questions and actions | Typed Gemma answer and follow-up, live-query browser offer, deterministic calculator, classifier timer review and command routing timing. | Required for this build. |
| Accessibility and visual review | Inspect the real device layout, keyboard behavior and the paused state. Check TalkBack, enlarged text and device theme changes before release. | Layout checks are distinct from screen-reader and large-font coverage. |
| Earbuds and wake | Confirm actual microphone and playback endpoints, barge-in, calls, reconnect, false activation and lock-screen behavior. Compare p95 with the PRD gates. | Pending live acoustic and wake/gesture testing. |
| Android provider actions | Exercise contacts, calendar, Clock, directions and permission changes against the real providers with controlled data. | A proposal or canceled review covers the confirmation path. Provider execution needs its own acceptance pass. |
| Live answers, languages and memory | Exercise a real authenticated provider, certify languages and speech voices, validate memory correction and consented speaker enrollment. | Pending production provider and personalization verification. |
| Stability and release operations | Complete the 30-minute mixed run, memory and thermal checks, and final distribution review on the M35. | Wider release remains open. |

See the [PRD](../PRD.md) for acceptance thresholds and [execution plan](../EXECUTION_PLAN.md) for the full release backlog. Android controls follow the [Quick Settings tile](https://developer.android.com/develop/ui/views/quicksettings-tiles) API. Vani uses the pinned [LiteRT-LM cancellation method](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.18.1/kotlin/java/com/google/ai/edge/litertlm/Conversation.kt#L631-L642) for an interrupted generation.

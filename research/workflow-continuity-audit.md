# Workflow continuity audit

Use this checklist to repeat the Galaxy M35 walkthrough after an interruption fix. A test that checks an intent or provider fixture establishes what Vani passed across that boundary. Recording the result on the screen requires a live walkthrough.

| Workflow | Endpoint to check | Coverage |
| --- | --- | --- |
| Calculator and offline routing | Show the computed result or review the intended tool with the right arguments. Declining returns to Ask. | Android unit tests cover calculation, routing, validation, confirmation, and scope. |
| Notes | A draft survives going to another app and screen recreation. Saving shows the stored note. Pausing Vani clears unsaved text. | Note storage tests and a new device regression for draft continuity. |
| Calendar and contacts | Keep the form through screen recreation. Continue the pending Calendar permission or contact selection and show the selected number before opening the dialer. | Calendar validation tests and a device regression for Calendar form continuity. Real permission and picker callbacks require an unlocked phone. |
| Maps and connected apps | Show results for the exact approved search. Keep the reviewed query when returning to Vani or recreating the screen. | The previous Kothrud walkthrough captured actual Maps results. The device regression now also recreates Vani. Review of YouTube and Play Store intent parameters uses unit fixtures. |
| Current information | Continue to connected-app settings if Browser is disabled, and return to the same request after explicitly enabling it. | New device test covers the settings round trip without opening an external site. |
| Weather | Approve a city lookup, select the correct match if ambiguous, and show the forecast and source. A cancelled or timed-out request can be retried. | Provider parsing has bounded fixture data. The in-app provider remains debug-only. |
| Voice and headset | Silence and missing recognition callbacks return control. Cancellation releases audio even when no samples are available. | Capture-loop regression covers no-data cancellation. Microphone and Bluetooth playback require a physical check. |
| Gemma | Verification either succeeds or returns the user to Setup & tools with a retry. The previous model stays eligible until verification succeeds. | Android build and answer watchdog tests. Native loading, fresh download, and the installed-model follow-up need device confirmation. |
| Alarm, timer, dialer, SMS, camera, settings | Review the specific action and see the expected destination or populated draft. | Unit tests cover routing, validated arguments, and the confirmation gate. Verifying third-party UI requires an unlocked phone. |
| Master pause | Pause in every screen, discard active work, and require fresh confirmation before any action. | Unit tests and device regressions. |
| Gateway | Require authentication and consent, limit requests, and preserve provider error privacy. | Five passing backend tests with a fake provider and real token-signature verification. |

## Verification

- The headset-enabled debug APK and instrumentation APK compiled. All 47 Android unit tests and all five gateway tests passed.
- The first device attempt reached the Galaxy M35 over wireless ADB. Android was locked and the two Compose draft tests could not reach the activities. An unlocked phone is required for the full visual pass.
- The updated APK installed over Wi-Fi. The weather schema, offline intent timing, and encrypted memory checks passed on the M35.
- Drafts and reviewed queries survive screen recreation in memory. They are cleared by the master pause and do not survive Android terminating the process.
- The voice and weather UI deadlines are 15 seconds. Gemma verification yields the UI after 90 seconds. Native model initialization can continue until its synchronous call returns.

## Galaxy M35 follow-up

- In the first unlocked instrumentation run, 14 of 15 tests passed. That covered Notes and Calendar draft restoration, the Maps review on Activity recreation, browser settings recovery, Gemma's typed answer and follow-up, and encrypted notes. The test for pausing during Gemma generation failed to find Ask after resuming. It passed when rerun on its own.
- The live Pune lookup returned an Open-Meteo forecast with a provider timestamp. Maps visibly showed Green Pharmacy and Apollo Pharmacy for the Kothrud query. The Maps accessibility check only found the query, so the result cards were confirmed from the rendered screen.
- The Contacts picker returned to Vani with cancellation feedback. Selecting an actual contact and checking the transferred number requires a user-chosen test contact.
- Android listed Airdopes Alpha as a Bluetooth voice input and output. In the initial spoken test, Android released the idle voice route and Vani showed that the headset was unavailable. The follow-up change requests the route when the user taps Ask by voice and starts recording after Android confirms it.

- On the updated APK, all 15 device tests passed together. The spoken “What time is it?” request was recognized through Airdopes Alpha, and the user heard the time through the earbuds. All 47 Android unit tests passed and lint found zero errors and 11 warnings.
- Samsung Calendar returned event rows and opened the synthetic event in its draft editor. The event was left unsaved.
- YouTube returned a NASA Apollo 11 video and Play Store showed Google Translate. Brave displayed a Google results page with the Apollo 11 Mission Overview from NASA as a visible result for the exact query.
- After the user selected a contact, Vani filled the phone number field and displayed its review prompt. The test placed no call.

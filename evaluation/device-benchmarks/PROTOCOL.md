# Device verification protocol

Use the 6 GB Galaxy M35. Capture phone model, Android and One UI versions, build identifier, model artifact hashes, TTS voice, headset model and firmware, battery level, charge state, and ambient conditions. Record runs with synthetic commands or consenting participants.

| Check | Procedure | Evidence |
|---|---|---|
| Input and output routes | Pair the headset, start a session, and record Android’s actual capture and playback endpoints. Repeat with an output-only device, headset disconnect, incoming call, and reconnection. | Route changes, timestamps, recovery outcome, and whether the mic was released. |
| Activation | Exercise each wake, gesture, and manual method with screen unlocked and locked. Run a separate background playback or conversation session to observe false wakes. | Attempts, successes, misses, duplicate starts, and false wakes per listening hour. |
| Time to first audible response | Record prompt and earbud output on one external recording clock. Mark the last speech sample and the first audible reply. Run 30 warm repeats per simple command and report cold starts separately. | Raw timings, median and p95, route and model, plus success and timeout counts. |
| Interruption | Play a long assistant reply and speak a fixed follow-up while it plays. Mark user speech onset and the last audible sample of the canceled reply. Include playback-only negative controls. | Raw timings, median and p95, false stops, missed stops, and stale replies. |
| Sustained load | Run a scripted mixed workload for 30 minutes with speech components active. Compare with an idle baseline under the same conditions. Record process memory with adb shell dumpsys meminfo and thermal state with adb shell dumpsys thermalservice where exposed. | Peak process memory, battery delta, thermal observations, latency drift, crashes, and stuck microphone incidents. |
| Language and speaker quality | Use held-out commands containing names, numbers, and code-switching. Include known and unknown speakers, noise, and overlapping talk. Record language, tool intent, outcome, and speaker attribution separately. | Expected and actual intent and results, entity errors, false and missed speaker matches. |

## Accessory matrix

| Phone build | Headset and firmware | Input route | Output route | Duplex | Locked wake | Locked gesture | Recovery | Evidence |
|---|---|---|---|---|---|---|---|---|
| Pending | Pending | Pending | Pending | Pending | Pending | Pending | Pending | Pending |

## Language matrix

| Input language or pair | ASR engine and model | Reply voice | Offline or online | Critical entities | Tool outcome | Evidence |
|---|---|---|---|---|---|---|
| Pending | Pending | Pending | Pending | Pending | Pending | Pending |

Use the PRD targets for review. Report failures and unsupported combinations with the successful trials. The matrices are empty until measurements exist.

## Foreground calculator smoke check

Install the debug APK. Confirm that typed inputs work before granting microphone access. Try 18% of 740 and 6 / 0 and verify 133.2 and a divide-by-zero message. Tap the microphone control, allow access, and say “What is 18 percent of 740?” Confirm the transcript, displayed result, and audible reply when an offline English voice is installed. Repeat with microphone access denied, the offline recognizer unavailable, and an offline voice unavailable. While listening, cancel or background the app and confirm the mic is released and no late result appears.

This smoke path uses Android's on-device recognizer and installed offline TTS. Record the actual audio endpoints separately because this path does not select a communications route.

## Simulated turn and route checks

The JVM tests exercise a finalized transcript arriving after cancellation, a delayed model reply, interruption during playback, stale playback completion, route confirmation, selection timeout, headset disconnect, and a request to use an output-only route. An explicit fallback state requires the owning app to offer phone-mic capture and obtain the user's choice. Android audio-focus, actual capture and output endpoints, and microphone restart still require the live session and device checks.

## PCM input verification

The streaming input adapter requests 16 kHz mono signed 16-bit samples. When integrating it into the device harness, pass the selected microphone input ID and record the active input ID separately from the selected communication output ID. Confirm that positive reads from a mismatched input fail before the frame reaches recognition. Unplug the headset during capture and verify release with no implicit switch to a different microphone. Repeat after explicit phone-mic selection. Verify cancellation through the capture worker and record the largest observed delay from stop request to microphone release.

## PCM output verification

Use a known PCM reply on the selected communication route. Record the audible reply and compare the moment the software reports that queued samples have drained with the physical last sound. Interrupt during a long reply and verify that queued audio is discarded and a late synthesis frame from that utterance cannot play. Repeat across disconnect and route recovery. The JVM fake sink tests only sample accounting, cancellation, and release. Earbud buffering and audible timing need the hardware pass.

## Android sherpa lab smoke check

Use the opt-in APK built with the sherpa runtime and model flags. From the main screen choose Headset test lab. Grant microphone access, speak the calculator fixture after the listening indicator, and verify the transcript, result 133.2, and the offline spoken answer when an English voice is installed. Test denied microphone access, silence, cancellation, and backgrounding. Check that repeated requests reuse the initialized recognizer and that canceling suppresses the displayed and spoken result. Record cold and warm timings separately. Repeat with an explicitly selected headset. Verify that capture starts only after route confirmation, that the input endpoint belongs to the headset, and that synthesized output is physically audible there. Disconnect during capture and playback, and verify that a new tap interrupts speech and that fallback requires a new route selection. The lab is still single-command capture. Automatic barge-in and wake behavior retain their own gates.

## Local tools and storage checks

Run the Android instrumentation suite on an authorized device. Then exercise Calendar read with permission granted, denied, and revoked. Compare today's timed and all-day events with the Calendar app. Open a draft, cancel it, and confirm no event exists. Repeat and save explicitly in Calendar. Pick one contact number, cancel the picker in a second trial, and confirm opening the dialer does not place a call. Open a Maps query containing spaces and an ampersand and verify the complete destination arrives. Test without a Calendar, Contacts, or Maps handler where feasible.

For notes, create, correct, and delete a test fixture on the device. Restart the app between operations and confirm the displayed state persists. Inspect the app-private test database for the absence of plaintext fixture content and verify the app does not read private data while locked. Use synthetic notes for inspection.

## General-question device verification

1. Open Vani before installing a model. Check that a calculation and time question return immediately from local tools. Ask an open question and confirm that the app offers setup and a browser choice.
2. Download Qwen over Wi-Fi with Vani in the foreground. Confirm progress, successful installation, and no second download after restarting. Repeat on a test installation with an interrupted connection. Confirm that a partial download never becomes an installed model.
3. Switch off connectivity. Ask the solar panel question, then ask a short follow-up. Confirm that the first answer begins to display before generation finishes and that both turns stay on the phone. Cancel a longer response and check that no late chunks appear.
4. Repeat over the microphone and in the headset test lab. Confirm spoken output on the selected device and test interruption by starting a new request. Record cold and warm time to first visible token, time to first audible output, memory, and thermal behavior.
5. Ask a current-information question. Vani should offer a browser search for supported live-query patterns and only send the query after the user opens the browser. Verify the authenticated in-app search separately after gateway configuration.

### Repeatable installed-app smoke test

1. Install the debug and debug Android test APKs. Open Vani, install a supported model, and confirm Vani reports it ready. Turn off Wi-Fi and mobile data on the test phone; the test does not change device settings.
2. Run the test over USB ADB:

   ```text
   adb shell am instrument -w -e class com.vani.assistant.OfflineQuestionDeviceTest -e vaniOfflineModel true com.vani.assistant.test/androidx.test.runner.AndroidJUnitRunner
   ```

   Build and install both APKs from `android/` with `./gradlew :app:installDebug :app:installDebugAndroidTest` (use `.\gradlew.bat` on Windows). Installing an app update retains its model; uninstalling the app removes it.
3. Save the instrumentation output and record the phone, build, installed model, and connectivity state. The model check is intentionally skipped without the opt-in argument. A pass covers the typed general-question and follow-up path on Android, and the browser offer for live information. It does not prove headset routing, spoken reply timing, or automatic interruption.

## Android agent acceptance checks

Exercise a deterministic timer and note, then ask Qwen to propose directions from a natural-language request. For each, dismiss the first offer and verify that nothing happens. Repeat, review the exact values, and confirm once. Cancel a calendar or SMS draft in the destination app and verify that it was not saved or sent. Test a missing Clock or Maps handler, locked device, revoked calendar permission, and a contact picker that returns no number. Test an old confirmation after changing the request. Consult the local tests for malformed and multiple proposals.

## Verify external search results

Keep the phone unlocked and online. Use synthetic public queries. Record the visible query and representative results in the receiving app. A foreground package, a successful intent, or a matching query on the Vani review card alone is insufficient evidence.

| Workflow | Test | Pass evidence |
| --- | --- | --- |
| Maps category and location | Ask “Find pharmacies near Kothrud”, then tap “Show Maps results”. | Maps displays the exact search and at least one named pharmacy result associated with Kothrud, Pune. A blank map, category shortcut, loading state, or wrong area fails. |
| Maps browser retry | Return to Vani after Maps opens and choose “Search in browser”. | The same reviewed query is still present. The allowed browser opens the Maps results page with the same category and location. |
| Maps directions | Review directions to a known public destination such as Pune Junction. | The Maps directions view shows the intended destination. A landing screen or a different destination fails. |
| YouTube search | Enable YouTube and review “Search YouTube for keyboard shortcuts”. | The YouTube results screen retains the query and shows relevant videos. Leave videos unopened. |
| Play Store search | Enable Play Store and review “Search Play Store for offline maps”. | The Store search displays the intended query and matching apps. Leave all install controls untouched. |
| Browser and permission handling | Exercise a browser search, a disabled app, and a missing app handler. | The exact browser query appears. A blocked app opens nothing. A fallback requires Browser permission and preserves the original search. |

If the external service returns zero results, an error, or results unrelated to the request, record that outcome instead of marking the search complete. The connected app remains responsible for what it displays. Vani can preserve the reviewed request for an explicit alternate search.

## M35 acceptance run before further features

| Check | Evidence required | Current run |
|---|---|---|
| Calendar | Save a uniquely named test event from Vani through Samsung Calendar, reopen it and verify the title and time. Remove the fixture afterward. | Awaiting device |
| Call | From Vani, review the authorized number, open the dialer and place one call. Observe dialing or ringing and hang up. Keep the number out of reports. | Awaiting device |
| Timer | Start a timer from Vani and observe two decreasing values in Clock. Cancel the test timer. | Awaiting device |
| Memory | Keep the unlocked screen awake. Save a unique chat exchange, reopen chat, retrieve its contents, delete it via Memory, then verify the same query no longer returns it. Restore the prior screen timeout. | Awaiting device |
| Wired voice | Speak a simple question through the selected wired microphone and confirm the correct spoken answer is audible through the earpiece. | Awaiting device |
| Voice latency | Target a warm median under 3.0 seconds on ten simple offline questions per route. Record the cold first turn separately. On a shared acoustic recording, measure from the end of the last spoken syllable to the onset of Vani’s audible reply. Track each duration, median, worst case and unanswered turns. | No measurements yet |

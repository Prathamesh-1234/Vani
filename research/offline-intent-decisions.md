# Offline intent decisions in Vani

Vani uses a small Kotlin classifier to decide whether a supported spoken or typed request can go straight to an Android tool. It learns sparse character 2–4-gram weights from checked-in example phrases. Scores rank known categories. They are similarity scores rather than calibrated probabilities. The intent and its lead over the runner-up must both pass a threshold.

The shared information router checks deterministic actions and current-information requests first. The optional classification step covers English paraphrases for countdown timers, map directions, today's calendar, and opening the contact picker. It never looks up contacts by itself. Each category also requires an anchored command shape and locally extracted arguments. The existing Android action coordinator validates parameters and requires the user's confirmation on an unlocked phone. Supported incomplete requests ask for clarification. General questions and uncertain requests keep the standard Gemma flow.

The design follows the bounded-decision contract described by [TypeSafe System One](https://docs.typesafe.ai/concepts/system-one). Vani executes its classifier locally and ships no extra inference runtime or downloaded model. [Laya Multilingual](https://huggingface.co/convaiinnovations/laya-multilingual) is an open-weight encoder candidate for broader semantic choices if the lightweight classifier falls short. Its memory, latency, and language accuracy on a 6 GB M35 would need a separate evaluation.

## Evaluation

The JVM fixtures cover paraphrases, canonical tool arguments, missing and ambiguous values, locked confirmation, negation, and compound commands. The M35 instrumentation suite checks that an ordinary ten-minute request reaches the confirmation dialog, cancels without executing, and produces no generated reply. It also compares the 12 fixed typed fixtures with the previous router. The timing test repeats those fixtures 1,200 times after warmup and logs the p50 and p95 for the entire text router. These figures exclude speech recognition and audio playback, and the synthetic fixtures do not estimate the share of requests routed in a pilot.

A laptop JDK 17 run of the built Kotlin router agreed with all 12 fixed cases. Six supported paraphrases bypassed Gemma and six out-of-scope requests followed the existing path. Over 1,200 warmed iterations, text routing took 0.124 ms at p50 and 0.272 ms at p95. The M35 repeated the 12-case suite with the same six bypasses. The warmed M35 text-router p50 was 0.568 ms and p95 was 0.946 ms over 1,200 runs. Its timer review and cancellation passed in Compose instrumentation. Earbud response timing is pending.

For the device command, install the debug APK and Android test APK:

```text
adb shell am instrument -w -e class com.vani.assistant.OfflineQuestionDeviceTest -e vaniOfflineModel true com.vani.assistant.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -d -s VaniIntentBenchmark:I
```

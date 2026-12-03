# Vani product and performance review

December 3, 2026 · Galaxy M35 (6 GB) · Android 17 · Gemma 4 E2B

**Product decision.** Treat the current build as a developer pilot. The first release milestone should be a dependable, interruptible offline assistant for a few everyday tasks through supported earbuds. Broader Android access, multilingual coverage and learning should follow measured pilot results.

## What the current build proves

| Surface | Evidence | Product gap |
| --- | --- | --- |
| Offline answers | The installed M35 build passed typed general-question and follow-up checks with Gemma 4. The model switch removed Qwen after the local answer check. | Establish quality and latency percentiles across hard questions, realistic histories, memory pressure, and a 30-minute mixed run. |
| Headset voice | The debug headset lab implements explicit route selection, foreground capture and offline speech. Cancellation and route-loss handling exist. | Prove the actual mic and speaker endpoints, interruption while audio is playing, permission denial, reconnection and phone calls. Locked-screen wake, gestures and broad earbud coverage remain pilot work. |
| Tools and trust | Calculator and time use deterministic handlers. Structured actions have argument validation and one-use confirmation. Provider tools have local or mock checks. | Test real contacts, calendar, alarm and navigation flows, including canceled drafts and revoked permissions. English action cues can miss equivalent requests in other languages. |
| Current information | A live query can offer a browser search. The authenticated search, Places and Routes gateway exists with loopback tests. | Connect Android authentication and consent to the gateway. Deliver answers with source, freshness and useful fallback. Verify live provider contracts before piloting. |
| Memory and speakers | Encrypted, editable notes and an optional speaker-matching adapter exist. | Conversation retrieval and learned preferences need evidence and user correction. Speaker enrollment, consent, deletion and unknown-speaker evaluation need hardware validation. A voice match should never authorize an action. |
| Language and access | The installed speech path selects English recognition/voices. The model can answer text in multiple languages. | Publish tested recognition, tool success and audible replies by language and code-switch pair. Add model setup recovery and permission/route recovery. |

The current scope and proposed release thresholds are in the [PRD](../PRD.md). The broader tasks and dependencies are in the [execution plan](../EXECUTION_PLAN.md).

## What the M35 profile found

The `fast-anything` v1.5.0 Android scan collected 23,929 CPU samples over 22 seconds while the installed app ran its typed-answer, follow-up and browser-offer checks. Both device tests passed. Vani's engine-load Kotlin frame had 3.2% inclusive sample share and no self samples. One LiteRT native symbol was among the largest external self-time entries at about 3%. The run includes startup, test code and UI. Sample share is not elapsed latency.

Vani's logs recorded one process-cold initialization at 1.59 seconds with the model cache already present, then 3.46 seconds from submission to first text. The follow-up took 2.32 seconds from submission to first text. These are individual typed measurements taken while profiling. Use the existing [model results](../evaluation/MODEL_CANDIDATES.md) for earlier observations and keep first text separate from first audible speech.

Android mode profiles through Simpleperf and ranks methods. It cannot substitute Rust for Android functions. Vani already invokes native LiteRT for inference, and this sample supplies no case for porting a Kotlin function. [fast-anything Android documentation](https://github.com/EL4CTEO/fast-anything/tree/v1.5.0#android) · [Tagged profiler source](https://github.com/EL4CTEO/fast-anything/blob/v1.5.0/src/device.rs)

Vani's headset flow was withholding speech until Gemma had finished writing the whole answer. The scoped change queues an eligible complete opening sentence and sends the rest when generation finishes. Tool-capable turns complete classification before presenting any proposal. A stop, route loss or call stops queued speech. Short answers still reach TTS at completion.

## Prioritized work

| Priority | Deliverable | Exit evidence |
| --- | --- | --- |
| P0 | Make the headset pilot repeatable. Pair the user's earbuds, confirm input/output, capture time from the end of speech to first audible output, and confirm stop behavior. | Comparable baseline and candidate runs on the M35, with calculator, one-sentence and multi-sentence general answers. Include call/route loss and cancellation. Use the PRD's proposed p95 <1 s for simple local commands and p95 <300 ms for interruption. Report LLM voice latency independently. |
| P0 | Verify the actions people will use daily. Start with calculator, timer, note, directions, contact and calendar. | At least 95% success on the agreed supported-command suite, with exact confirmation and zero unauthorized writes in the blocking cases. |
| P1 | Reduce native LLM wait under load. Compare CPU defaults with controlled thread counts and then a supported GPU configuration. Preserve the CPU path and measure with ASR/TTS active. | A candidate lowers end-to-end latency on the same M35 without worsening correctness, memory, thermal behavior or cancellation. Keep CPU speculative decoding opt-in until measured on these prompts. |
| P1 | Deliver sourced live information in the app and certify languages incrementally. | At least one verified live provider with consent, sources, timeout behavior and browser fallback. Publish only the language/earbud combinations tested end to end. |
| P2 | Add editable preferences, memory retrieval and consent-based speaker profiles. | Demonstrate correction and deletion, separation between profiles and safe handling of unknown speakers. |

Use fixed synthetic turns, repeated unprofiled performance runs, and the same device route, model, cache state, battery and thermal conditions. Record stage durations for endpointing, ASR final, routing, model load and first text, TTS start, and actual audible output. Compare p50/p95 and run the 30-minute stability gate before treating the result as release evidence. Google reports potential hardware-dependent gains and notes that CPU speculative decoding can slow free-form Gemma 4 E2B turns. [LiteRT-LM Gemma 4 guidance](https://developers.google.com/edge/litert-lm/models/gemma-4) · [Pinned Kotlin runtime configuration](https://github.com/google-ai-edge/LiteRT-LM/blob/v0.18.1/kotlin/java/com/google/ai/edge/litertlm/Config.kt)

## Reproduce the Android scan

Run in a writable local output folder with the M35 connected and authorized, Vani's debug APK installed, and the device's Simpleperf available. Start the synthetic test workload during sampling. Keep the generated raw reports local because they include phone identifiers.

```powershell
fast-anything scan --dir <local-output-folder> --android com.vani.assistant --duration 22
fast-anything report --dir <local-output-folder> --include-android
```

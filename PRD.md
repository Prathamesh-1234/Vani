# Vani product requirements

**Status** · Proposed for product approval

**Date** · 2 December 2026

**Target** · Native Android, with the 6 GB Samsung Galaxy M35 as the minimum reference device

## Product outcome

Vani is a personal voice assistant that people can use through their everyday earbuds, including while the phone is locked where Android and the accessory support it. It should understand what the person wants, use the most reliable available tool, and speak an accurate response quickly enough to feel conversational. With consent, it should remember useful preferences and distinguish recurring speakers during interactions.

The primary user is the phone owner managing tasks while their hands or eyes are occupied. Additional participants may speak during an active session and can opt into named voice profiles. The product should recognize an unfamiliar speaker as unknown and protect the owner’s private data even when the owner’s voice appears to match.

## Scope and product commitments

| Requirement | Product commitment |
|---|---|
| Earbud compatibility | Support across brands through standard Android routes. Publish tested support for playback, headset microphone, simultaneous capture and playback, gestures, and locked-screen use separately. |
| Broad language access | Design for any language without a fixed language list in product logic. Publish verified local, online, and text-only coverage per language. Test mixed-language requests explicitly. |
| Local AI | Run core tools and an on-device LLM on the 6 GB M35. Evaluate answer quality, grounded tool use, response time, memory, thermals, and battery together. |
| Intelligent actions | Infer the useful next step from intent and context. Use deterministic tools for exact answers and live sources for current facts. Confirm consequential actions and clarify material ambiguity. |
| Personalization | Learn from repeated interactions and corrections. Give users control of persistent memories and speaker enrollment. |
| Android breadth | Add capabilities through Android APIs, app intents, and explicit partner integrations. Maintain a capability inventory that explains permissions, supported devices, and fallback behavior. |

The first production release includes hands-free voice where verified, calculator, notes, calendar, contact lookup and dialer handoff, navigation handoff, sourced web answers, editable memory, and opt-in speaker profiles. Places search and spoken ETAs ship when their online integrations pass the same readiness gates. Further Android actions expand through the same tool policy. Continuous overlapping conversation is a research track. Interruptible replies are the proposed launch definition of duplex interaction, pending product approval.

## User journeys

1. **Hands busy.** The user says the wake phrase or uses a supported earbud gesture. Vani signals that it is listening. The user asks a question, hears the answer through the earbuds, and interrupts it with a follow-up.
2. **Exact answer.** The user asks a percentage or checks their next calendar entry. Vani uses the calculator or calendar, answers from the result, and asks for permission only if the requested data needs it.
3. **Act with minimal friction.** The user says “I’m meeting Ravi tomorrow at four.” Vani offers a draft, clarifies conflicting contacts or dates when they matter, and confirms before a direct calendar write. “Remember that Ravi prefers morning calls” creates an editable note instead.
4. **Use current information.** The user asks for a nearby open pharmacy. With the Places integration enabled, Vani requests location as needed, checks the provider, speaks the result with any uncertainty, and offers navigation. The transcript shows the source. Without that integration, Vani can open a nearby pharmacy search in Maps.
5. **Recognize people.** A recurring participant consents and enrolls. In a later active conversation, Vani can attribute eligible speech to the profile or show Unknown. The owner can correct the label or remove the profile.

## Functional requirements

| ID | Requirement | Acceptance condition |
|---|---|---|
| V01 | Wake word, supported headset gesture, and visible manual activation | On a verified phone and accessory combination, each advertised method starts exactly one session. Locked-screen behavior is tested separately. The user can stop listening and disable either hands-free trigger. |
| V02 | Duplex Bluetooth routing and interruption | Show the active input and output. When a duplex route is available, capture from the headset while speaking through it. A genuine interruption cancels queued audio and stale model output. Assistant playback alone does not initiate a turn in the echo test suite. |
| V03 | Route and session recovery | Handle incoming calls, audio-focus loss, disconnect, and reconnection. If the route changes, stop capture or announce the change and let the user select the phone mic. Release the route and microphone when the session ends. |
| V04 | Language detection and fallback | Detect the spoken language, allow manual override, and preserve names and numbers through code-switching. Use an available offline voice first. Explain partial coverage and offer text or permitted online processing when required. |
| A01 | Tool selection and direct results | Route clear intents to an allowlisted tool. Use the LLM for ambiguous intent and conversational synthesis. Render simple results directly. Speak an error or ask for clarification if the source is unavailable or uncertain. |
| A02 | Action execution | Validate typed arguments, permissions, lock state, and confirmation in application code. Bind confirmation to the exact action and parameters. Retry safely and prevent duplicate calendar writes or other side effects. Speak success after the tool confirms it. |
| A03 | Android, maps, and browsing tools | Support calculator, notes, calendar, scoped contacts, dialer handoff, navigation, and source-bearing web lookup. Open pages in Custom Tabs and maps via supported intents or URLs. Keep provider errors, stale data, and denied permissions visible in the response. |
| M01 | Note-taking and durable memory | Save explicit notes, retain useful preferences under the selected memory setting, and make reminders or calendar changes distinct from notes. Store provenance and update time. Honor corrections, expiry, deletion, and profile boundaries on subsequent retrieval. |
| M02 | Speaker attribution | Support explicit enrollment, deletion, correction, and Unknown. Evaluate misidentification, missed matches, overlapping speech, and noise. Keep speaker matching separate from device authentication and permissions. |
| S01 | Privacy controls | Explain audio, online processing, and profile settings during onboarding and at the point of use. Keep raw audio transient by default, offer opt-in history, support viewing and deleting retained data, and prevent hidden sensitive logging. |
| S02 | Agent and integration security | Apply least privilege, structured tool schemas, rate limits, action timeouts, and per-action policy. Treat retrieved pages and tool outputs as untrusted. Keep provider secrets server-side and prevent an external page from authorizing tool use. |
| U01 | Accessible, recoverable UI | Indicate listening, thinking, speaking, offline status, and pending confirmation with visual and accessible labels. Provide text input and readable transcripts or results. Clearly surface missing permissions and degraded capabilities. |

## Action policy

| Situation | Default behavior |
|---|---|
| Clear, low-risk request | Execute the permitted tool and return its result. Arithmetic and simple lookups should avoid generation when a formatted result suffices. |
| Missing detail or competing interpretations | Ask one focused question if a wrong choice matters. Offer a reversible draft when enough information is available. |
| Explicit note or preference | Save it according to the user’s memory setting and allow correction or deletion. |
| Write, send, share, or delete | Show or speak the intended operation, recipient, and material details. Require confirmation for direct consequential execution. Use system authentication when the action or lock state requires it. |
| Guest, unknown speaker, locked device, or uncertain match | Permit public questions and approved low-risk actions. Protect private calendars, contacts, notes, and sensitive actions using Android authentication and app policy. |
| Tool failure or unavailable source | Explain what failed, offer an available fallback, and preserve enough session state for the user to retry safely. |

## Proposed implementation

- **Android app.** Kotlin and Jetpack Compose. Separate audio session management, speech adapters, inference, tool policy and execution, and storage. Use the ecommerce project as a reference for the local build setup and testing patterns. The reference project contains no reusable voice pipeline.
- **Voice pipeline.** Android communication routing → on-device keyword spotting and voice activity detection → streaming speech recognition → validated tool or local LLM → streaming speech synthesis. Keep audio capture and cancellation independent of inference. Test voice interaction service and headset events for background activation. Use platform echo cancellation where supported and measure the result for each route.
- **Model evaluation.** Compare a quantized Gemma 4 E2B build with a smaller baseline such as Gemma 3 1B in LiteRT-LM. Benchmark sherpa-onnx streaming ASR, a multilingual Whisper-class candidate where appropriate, and installed or bundled offline TTS. Use separately replaceable speaker matching. Verify model redistribution licenses and evaluation results before selecting downloads.
- **Backend.** Use a small authenticated gateway for web search and retrieval, Places and Routes, and any approved online inference. Apply quotas and timeouts, restrict outbound retrieval, and return source and freshness metadata. Keep core tools available offline. Provider selection for web and optional cloud inference depends on language coverage, data handling, cost, and latency.
- **Storage.** Use Room over SQLite with structured memory and full-text search. Evaluate embeddings only if they measurably improve retrieval. Protect sensitive retained data with encryption and Android Keystore-managed keys. Keep speaker embeddings local, separate from general notes and analytics. Consider PostgreSQL if account sync is approved.
- **Release and operations.** Use versioned model downloads with integrity checks and rollback, redact diagnostic data, and track failures by route, language, model, and tool without collecting raw audio or private tool payloads by default.

## Success metrics and release gates

Targets below are proposed for approval. Before the pilot, the product owner and engineering lead agree on the test corpus and numeric floors for wake reliability, language quality, speaker matching, battery drain, and thermal degradation. Release approval requires results against those floors and the blocking gates below. Report results by language, accessory route, locked state, and offline or online mode. Measure latency from real emitted and received audio in hardware tests.

| Metric | Initial target or release gate |
|---|---|
| Tool task success | At least 95% end-to-end success on the agreed supported-command test set. Report correct abstentions and clarify rates separately. |
| Warm local command latency | Proposed p95 under 1 second from end of speech to first audible response for simple calculator and similar local commands. Track cold starts, LLM and online turns separately. |
| Interruption latency | Proposed p95 under 300 ms from detected user speech onset to audible playback stop. Record false interruptions and missed interruptions. |
| Wake and gesture reliability | Publish measured successful activations, misses, and false wakes per listening hour for advertised combinations, including locked-screen tests. Set the release floor following the hardware baseline. |
| Language quality | Report transcription error, critical entity accuracy, task completion, and speech intelligibility for each advertised language and code-switch pair. Only certify combinations that pass the product evaluation. |
| Speaker and memory quality | Report false matches and missed matches for known and unknown speakers. Test stale facts, corrected facts, cross-profile separation, deletion, and appropriate uncertainty. Set match thresholds with representative samples. |
| Stability and security | Complete a 30-minute mixed workload on the 6 GB M35 without a crash, out-of-memory kill, or stuck microphone. Pass all defined unauthorized-action, injection, permission, replay, and duplicate-write blocking cases. Review battery drain and thermal throttling against measured device baselines. |

## Delivery and dependencies

1. **Build before the phone is available.** Scaffold the Kotlin project, verify SDK and Gradle alignment, define tool contracts and permissions, and add fixtures for transcript-to-tool decisions, language handling, speaker matching, and memory. Keep the hardware-dependent paths behind interfaces with test inputs.
2. **Prove the hardware path.** On the 6 GB M35, test multiple earbuds across routes, verify microphone and playback endpoints, measure barge-in, and exercise lock screen, call handling, and route recovery. Compare sustained model results with speech components running together.
3. **Pilot the full workflows.** Deliver local tool flows, maps and sourced web integration, editable memory, and consent-based voice profiles. Add permission, retention, low-confidence, and offline tests. Publish the capability matrix and run the pilot against the agreed release gates.

Hardware validation is pending because the phone is currently disconnected. The laptop has the SDK, ADB, JDK, NDK, and a Gradle wrapper cache. The reference checkout requests API 37 while the inspected SDK has API 36. Verify the toolchain selected for the new project before starting implementation.

## Decisions for approval

- Approve the first release scope and the proposed latency and task-success targets after reviewing baseline measurements.
- Decide whether users can opt into online inference and online speech fallback. Approve the provider data and retention terms before enabling either.
- Choose the first language and accessory certification matrix from usage priorities and test results. Keep broad support as the product direction.
- Approve the final model, web provider, and cost ceiling after measured quality and resource comparisons. Keep persistent cloud sync out of the initial implementation unless needed for the pilot.

## Research

- [Architecture discovery](research/architecture-discovery.md)
- [Voice assistant decisions and research references](research/voice-assistant-decisions.md)
- [Laptop and Android reference inventory](research/android-reference-inventory.md)

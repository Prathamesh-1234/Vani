# Vani execution plan

**Progress** · 9 of 25 steps complete (36% by checklist count). **16 steps remaining.** Steps vary in effort.

**Next laptop step** · 10, extend automatic voice interruption and speaker enrollment. The installed calculator check in step 09 is deferred to the final device pass.

Use [PRD.md](PRD.md) for requirements and release thresholds. Tick a step and strike through its title once its completion check passes. Record the date and a link to the relevant build, test result, or document. Update the counts and next open step in the same edit. Keep blocked steps unchecked and record the blocker beside them.

## Phase 1 · Define the product and prepare the workspace

- [x] **01** ~~Inspect existing Android setup and reference app~~ — SDK, build tools and reuse opportunities recorded in the [tooling inventory](research/android-reference-inventory.md).
- [x] **02** ~~Research architecture and constraints~~ — Findings stored in [architecture discovery](research/architecture-discovery.md) and the [decision notes](research/voice-assistant-decisions.md).
- [x] **03** ~~Draft and review the PRD~~ — [PRD](PRD.md) covers product scope, acceptance conditions, unresolved approvals, and release gates. Status remains proposed.
- [x] **04** ~~Illustrate the architecture and action flows~~ — [Voice architecture](visuals/vani-voice-architecture.png) and [tool decisions](visuals/vani-tool-decisions.png) saved in the workspace.
- [x] **05** ~~Set up the project folders~~ — Android source sets, backend, evaluation, research, and visuals are documented in the [README](README.md).

## Phase 2 · Build and test on the laptop

- [x] **06** ~~Scaffold the Android app~~ — Verified 3 December 2026. [Debug APK](android/app/build/outputs/apk/debug/app-debug.apk) built successfully and [local smoke test](android/app/build/reports/tests/testDebugUnitTest/index.html) passed. Starter application ID is com.vani.assistant.
- [x] **07** ~~Build the session controller~~ — Verified 3 December 2026. [JVM tests](android/app/src/test/java/com/vani/assistant/SessionControllerTest.kt) cover canceled turns, stale callbacks, and releasing capture on stop.
- [x] **08** ~~Define tools and action policy~~ — Verified 3 December 2026. [JVM tests](android/app/src/test/java/com/vani/assistant/ToolsTest.kt) verify typed requests, scope checks, exact calendar confirmation, and duplicate handling with a fake provider.
- [ ] **09** **Deliver the text-to-calculator flow.** Route text to a deterministic calculator, then display and format the result for speech. Verify routing with local tests now and defer the installed-screen check to the final device pass.
- [ ] **10** **Add the model adapters and evaluation fixtures.** Make recognition, synthesis, local inference, and speaker matching replaceable. Record candidate runtime and licensing details. Initial adapter boundaries and fixtures are in place. A foreground English calculator trial uses Android on-device recognition and an installed offline voice. The streaming turn pipeline is covered with fake speech events, fake playback, and a fake reply engine. A 16 kHz mono PCM input adapter and fake-source tests cover frame delivery, cancellation, and release. A streaming PCM output adapter has fake-sink checks for partial writes, drain, interrupt, and release. The opt-in sherpa-onnx debug adapter and simulated PCM-to-calculator path are in place. Real Zipformer decoding passes the Windows prerecorded [smoke test](evaluation/device-benchmarks/zipformer-smoke.ps1). The opt-in Android lab stages verified English assets and wires the phone mic and offline TTS into a foreground command. The lab can also request a confirmed headset route and stop queued TTS when the next command starts. The information screen and headset lab can route open questions to LiteRT-LM, validate Qwen tool proposals through Android specialists, and answer clear calculations and local time and date deterministically. Android native execution, automatic voice interruption and speaker enrollment remain open.
- [x] **11** ~~Prepare the device test protocol~~ — Verified 3 December 2026. [Protocol and matrices](evaluation/device-benchmarks/PROTOCOL.md) specify the procedures and release evidence.

The installed LiteRT-LM question and follow-up checks in step 10 passed on December 3, 2026. Gemma 4 is the only installed model on the M35 after Vani removed Qwen and its native cache. [Model results](evaluation/MODEL_CANDIDATES.md#gemma-4-e2b-default)

## Phase 3 · Prove the voice and model path on hardware

The Galaxy M35 pilot passed typed answers, calculator, the classifier timer review, and master pause during foreground phone capture. Steps 12–15 still require acoustic tests with representative earbuds, along with the provider, latency, and stability checks. [Pilot release verification](research/pilot-release-verification.md)

- [ ] **12** **Prove Bluetooth audio routing.** Install the debug app, verify the actual capture and playback endpoints, and test route changes, incoming calls, disconnects, and phone-mic fallback. The communication-device adapter and tested route state machine are available for integration with live audio capture.
- [ ] **13** **Prove the spoken calculator flow and barge-in.** Run earbud mic → streaming recognition → calculator → synthesis → earbud playback. Interrupt a reply and record the audible stop and next-turn behavior.
- [ ] **14** **Validate hands-free activation.** Test wake word, exposed earbud gestures, and manual activation in unlocked and locked conditions. Measure false wakes and misses and publish the supported combinations.
- [ ] **15** **Benchmark and select the shipping voice and LLM stack.** Compare candidate accuracy, time to first audible response, interruption performance, peak memory, battery, and thermal behavior with concurrent speech processing. Record model choice and approved release thresholds.

## Phase 4 · Implement production workflows

- [ ] **16** **Ship local Android tools in the pilot build.** Add notes, calendar read and confirmed write, scoped contacts, dialer handoff, and navigation handoff. The Android tools screen implements encrypted notes, calendar read and explicit editor handoff, scoped contact selection, dialer, and Maps handoff. The agent registry also covers timer, alarm, SMS drafts, Camera, and supported Settings pages. JVM policy tests cover invalid input, ambiguous times, tool-call validation, and one-use confirmation. Installed provider workflows remain pending.
- [ ] **17** **Build the online gateway and integrations.** Approve providers and data handling, then implement authenticated web search with sources, Places and Routes where in scope, quotas, and timeouts. The local gateway implements scoped JWT validation, consent, request limits, and search/Places/Routes clients. Loopback tests use fake providers. The connected pilot adds consented debug weather and reviewed handoffs to Maps, Browser, YouTube, and Play Store. Android gateway authentication, live provider approval, and deployment remain open. [Connected assistant design](research/connected-product-design.md)
- [ ] **18** **Implement language coverage and fallback.** Add detection, language override, offline voices or downloadable packs, and permitted online or text fallback. Certify end-to-end recognition, tool accuracy, and replies per advertised language.
- [ ] **19** **Implement editable long-term memory.** Store notes and preferences in Room with provenance, retention, correction, and deletion. Room-backed notes now support edit, deletion, owner isolation, and 90-day expiry. JVM tests cover scope, expiry, and authenticated encryption. Encrypted note storage and recall after reopening chat passed on the Galaxy M35. Automatic preference learning remains open.
- [ ] **20** **Implement consent-based speaker profiles.** Add enrollment, Unknown handling, attribution correction, and deletion. Measure false and missed matches through real earbuds. The optional sherpa embedding adapter and fake-vector matcher support Unknown and ambiguous-match rejection. Enrollment, consented storage and deletion, calibrated thresholds, and earbud measurements remain pending. Attribution is separate from permissions.
- [ ] **21** **Complete production UX and accessibility.** Test onboarding, session indicators, text input, readable results, confirmation, and denied-permission recovery. Verify keyboard, screen reader, and microphone-off controls. The chat, headset and tools screens now share a persistent pause switch and Quick Settings tile. Their M35 checks passed; accessibility testing remains open.
  - [x] ~~Add visible Back controls, chat attachments, and an installed-app directory~~. On the M35, Back returned to chat, Gemma answered from an attached text file, and Calculator launched after explicit approval. All 18 device tests passed.
- [ ] **22** **Harden privacy, security, and operations.** Verify encryption, sensitive log redaction, replay and prompt-injection handling, secrets management, and model download integrity and rollback where applicable. Record evidence for the PRD blocking cases.

## Phase 5 · Pilot and release review

- [ ] **23** **Run the release evaluation.** Deliver a report against the PRD for supported-tool success, p95 audio timing, lock-screen and headset coverage, multilingual quality, speaker and memory behavior, and 30-minute device stability.
- [ ] **24** **Run a limited pilot and fix blockers.** Test real workflows with approved participants. Capture reproducible issues, fix launch blockers, and rerun relevant evaluations and privacy checks.
- [ ] **25** **Complete release sign-off.** Record approved scope, supported headset and language matrix, model and provider decisions, release package, and recovery instructions. Close after product and engineering sign off on the pilot results.

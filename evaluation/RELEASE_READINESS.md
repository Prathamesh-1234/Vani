# Release readiness

Use [the execution plan](../EXECUTION_PLAN.md) for step completion. This summary separates laptop evidence from device and service gates.

| Area | Evidence available | Still required |
|---|---|---|
| Android build | The sherpa-enabled debug app and Android instrumentation APK built successfully on 3 December 2026. All 32 JVM tests passed. JVM fixtures cover the calculator, voice turn handling, PCM, routes, local tool policy, note encryption and access scope, and speaker attribution. | Run Android instrumentation, including the calculator screen and Room database, on an authorized device or emulator. |
| Local LLM | Pinned Qwen model produced a relevant explanation on Windows LiteRT-LM 0.18.1. The Android app routes questions through this runtime. A desktop Qwen smoke test proposed a Maps tool call with automatic execution disabled. | Install the model on the M35 and measure quality, memory, first-token and audible response timing. |
| Device voice | Pre-recorded Zipformer decode on Windows and opt-in Android lab with phone/headset route selection and tap interruption. | Galaxy M35 and earbuds for actual routing, real audible timing, locked wake/gesture, automatic voice interruption, and 30-minute workload. |
| Local actions | The generalist routes validated requests through four Android delegates. Tests cover malformed and multi-action proposals, locked-state checks, and one-use confirmation. Calendar and SMS drafts stay in the destination app for review. | Test granted, denied, and revoked Calendar permission, chooser cancellation, installed provider handoffs, and screenshot privacy on Android. |
| Online tools | All five loopback tests passed, covering RSA token validation, consent, quotas, errors, and source fields with fake provider responses. | Choose an identity provider and complete Android auth, approve provider data and cost terms, then test configured endpoints and deploy behind HTTPS. |
| Personalization | Encrypted Room notes and opt-in speaker extraction adapter with synthetic matching checks. | Verify Android Keystore, editable preferences and recall, opt-in speaker enrollment and removal, and real false/missed match rates. |
| Release | The [device protocol](device-benchmarks/PROTOCOL.md) records the evidence and procedures. | Freeze supported languages and accessories, meet agreed thresholds, approve the release build, run a consented pilot, and obtain sign-off. |

ADB returned no connected device for this pass. Model, provider, and release thresholds stay proposed until the corresponding evidence and approvals exist.

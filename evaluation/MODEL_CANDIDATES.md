# Candidate model checks

Candidate references are recorded in the [architecture research](../research/architecture-discovery.md) and [product decision notes](../research/voice-assistant-decisions.md). No model files are bundled. Resolve the exact artifact, redistribution terms, expected format, integrity hash, and measured memory footprint before including a model in the app.

- ASR and wake word. sherpa-onnx streaming ASR and keyword spotting. Evaluate a multilingual Whisper-class model as a coverage candidate separately from the streaming latency path.
- Synthesis. Android installed offline voices and a bundled sherpa-onnx voice as alternatives. Speech playback and cancellation use the SessionAudio boundary.
- Inference. LiteRT-LM with quantized Gemma 4 E2B and a smaller Gemma 3 1B baseline.
- Speaker matching. An Android-ready sherpa-onnx speaker model as an initial candidate. Compare known, unknown, noise, and overlap cases. Treat attribution separately from Android authentication.

The app defines local recognition, inference, and speaker matching contracts. The opt-in Android debug build includes the sherpa-onnx 2.0.3 Zipformer2 adapter. The opt-in lab variant supplies four verified Android assets for encoder, decoder, joiner, and tokens and labels this recognizer English. The standalone stream session is tested with a fake decoder. Windows native decoding is validated with the candidate model and prerecorded audio. The Android lab build provisions the English files and wires single-command phone microphone capture and offline TTS. Android native inference, hardware latency, and duplex headset playback still require device verification.

The first English streaming candidate is [Zipformer en 2023-06-26](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/online-transducer/zipformer-transducer-models.html#sherpa-onnx-streaming-zipformer-en-2023-06-26-english). Use its matching encoder, decoder, joiner, and token files. Review model licensing and verify file integrity before distribution. The runtime checksum is published in the [sherpa-onnx 2.0.3 release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3).
## Windows decoding smoke check

Run the [Windows smoke script](device-benchmarks/zipformer-smoke.ps1) with PowerShell and the Python launcher. It checks the published runtime digest and pins the model archive to the digest observed during evaluation. By default it decodes the included example WAV. Use the WavePath parameter to supply a different prerecorded WAV, or CalculatorPrompt to generate and decode the calculator fixture with Windows speech synthesis.

On 3 December 2026, sherpa-onnx 2.0.3 and the English Zipformer candidate decoded two included WAVs and a synthesized calculator prompt on the laptop. In two calculator runs with two CPU threads, model creation took 4.1 and 10.0 seconds, and decoding the 3.6-second WAV took 1.0 and 2.6 seconds. The actual transcript used “per cent” and spelled-out numbers. The JVM regression test feeds that transcript into the calculator and expects 133.2. These are laptop smoke results. Android performance, audible latency, and model fit remain unmeasured.
## Local language model smoke check

Vani uses LiteRT-LM 0.18.1. The pinned Qwen 2.5 1.5B model was downloaded and matched the SHA-256 on its [artifact record](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/blob/60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm). The Windows LiteRT-LM CLI running on CPU correctly explained how photovoltaic cells generate electricity. Running the same prompt with 0.16.1 produced a generic greeting. The model card specifies 0.18.0 or later.

To reproduce with a verified local copy of the model and the 0.18.1 CLI:

    litert-lm run ./qwen.litertlm --backend cpu --cpu-thread-count 4 --max-num-tokens 3072 --temperature 0 --prompt "How do solar panels generate electricity? Explain in two short sentences for a beginner."

The [desktop acceptance smoke](device-benchmarks/llm-smoke.py) also passed with the supported runtime. It checked the explanation and verified that a follow-up can recover a name from prior turns. This verifies the model and native desktop runtime. Android generation, time to first token, memory pressure, and sustained headset use require the M35 pass. The app also accepts the exact Gemma 3 1B int4 artifact as an import candidate. Gemma generation has not been tested in Vani.

### Qwen first-token delay

A warm Windows A/B check used the same model, runtime, system instructions, and short Tokyo question. With all 11 Android tool schemas attached, the first token took 59.7 and 58.2 seconds. With no tool schemas, it took 7.2 and 7.4 seconds. All four runs answered Tokyo. Vani now omits tool schemas for ordinary information questions and selects relevant tool groups using English action cues. The app distinguishes loading from generation and ends the visible wait after 90 seconds if a local request stalls.

On December 3, 2026, the Samsung Galaxy M35 (SM-M356B, API 37) passed the typed-question and follow-up smoke test with the SHA-256-verified Qwen model. The cold engine load took 9.0 seconds and the first output took another 6.5 seconds after submission to the runtime. The follow-up produced first text in 4.8 seconds on the warm engine. Both generated answers used zero tool schemas. The same run confirmed a browser offer for an information request that needs current sources. These measurements cover the typed flow. Headset response timing is pending.

### Gemma 4 E2B default

Android offers the 2.59 GB [Gemma 4 E2B LiteRT-LM artifact](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/6e5c4f1e395deb959c494953478fa5cec4b8008f/gemma-4-E2B-it.litertlm) as the default download. The artifact uses Apache 2.0. Vani checks its size and SHA-256, then runs a short offline answer check while retaining the previous model. A successful check activates Gemma 4 and removes the previous model files. Vani keeps the previous model available if the check fails. Gemma 4 uses the same request-specific tool schemas, argument validation and confirmation as Qwen. Gemma 3 1B remains available as an import when no model is active.

Gemma 4 E2B passed the [desktop smoke test](device-benchmarks/llm-smoke.py) with LiteRT-LM 0.18.1. It explained how solar panels work, recalled the project name from the conversation and proposed directions to Delhi Station without executing a tool. The Android debug and instrumentation APKs built, and all 34 unit tests passed.

The M35 switched to Gemma 4 on December 3, 2026. The one-time answer check took 7.1 seconds to initialize and 3.0 seconds to emit its first text. The model directory and native cache then contained only Gemma 4 files. Both Android smoke tests passed after cleanup. With the model cache present, the two typed prompts took about 1.9 and 2.1 seconds to first text, including engine initialization for the first prompt. Headset time to first spoken audio remains open.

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
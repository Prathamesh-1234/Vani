# Candidate model checks

Candidate references are recorded in the [architecture research](../research/architecture-discovery.md) and [product decision notes](../research/voice-assistant-decisions.md). No model files are bundled. Resolve the exact artifact, redistribution terms, expected format, integrity hash, and measured memory footprint before including a model in the app.

- ASR and wake word. sherpa-onnx streaming ASR and keyword spotting. Evaluate a multilingual Whisper-class model as a coverage candidate separately from the streaming latency path.
- Synthesis. Android installed offline voices and a bundled sherpa-onnx voice as alternatives. Speech playback and cancellation use the SessionAudio boundary.
- Inference. LiteRT-LM with quantized Gemma 4 E2B and a smaller Gemma 3 1B baseline.
- Speaker matching. An Android-ready sherpa-onnx speaker model as an initial candidate. Compare known, unknown, noise, and overlap cases. Treat attribution separately from Android authentication.

The app defines local recognition, inference, and speaker matching contracts. The opt-in Android debug build includes the sherpa-onnx 2.0.3 Zipformer2 adapter. It requires four app-accessible model files for encoder, decoder, joiner, and tokens plus a language tag. The standalone stream session is tested with a fake decoder. Native inference, model provisioning, and the live microphone and playback wiring remain open.

The first English streaming candidate is [Zipformer en 2023-06-26](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/online-transducer/zipformer-transducer-models.html#sherpa-onnx-streaming-zipformer-en-2023-06-26-english). Use its matching encoder, decoder, joiner, and token files. Review model licensing and verify file integrity before distribution. The runtime checksum is published in the [sherpa-onnx 2.0.3 release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3).
# Candidate model checks

Candidate references are recorded in the [architecture research](../research/architecture-discovery.md) and [product decision notes](../research/voice-assistant-decisions.md). No model files are bundled. Resolve the exact artifact, redistribution terms, expected format, integrity hash, and measured memory footprint before including a model in the app.

- ASR and wake word. sherpa-onnx streaming ASR and keyword spotting. Evaluate a multilingual Whisper-class model as a coverage candidate separately from the streaming latency path.
- Synthesis. Android installed offline voices and a bundled sherpa-onnx voice as alternatives. Speech playback and cancellation use the SessionAudio boundary.
- Inference. LiteRT-LM with quantized Gemma 4 E2B and a smaller Gemma 3 1B baseline.
- Speaker matching. An Android-ready sherpa-onnx speaker model as an initial candidate. Compare known, unknown, noise, and overlap cases. Treat attribution separately from Android authentication.

The app defines local recognition, inference, and speaker matching contracts. Concrete runtime adapters and streamed recognition remain open.

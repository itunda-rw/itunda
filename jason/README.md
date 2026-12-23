# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

- One screen: Jason. Tap him and type or talk; there are no menus or settings
- Picks a model for the phone (Gemma 4 E2B or Qwen3 0.6B, both Apache-2.0) and downloads it itself
- Measures graphics chip and processor on first run and keeps the fastest; timers, alarms and "today" are answered by plain code (`Quick.kt`)
- Speaks with a bundled Piper voice (`en_US-norman`, public-domain recordings) through
  [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx); its phonemizer, espeak-ng, is GPL-3.0
- Offline chat via [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)
- Calendar reading; calendar events, alarms and timers that wait for a yes
- Manager mode: morning briefing, get-ready reminders, evening wrap-up, clash warnings,
  to-dos and remembered preferences (timing is plain code in `Plan.kt`, not the model)
- Animated character from the web prototype

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./fetch-voice.sh && ./gradlew :app:assembleDebug`.

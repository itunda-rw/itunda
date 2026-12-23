# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

- Model download inside the app (Gemma 4 E2B or Qwen3 0.6B, both Apache-2.0)
- Offline chat via [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)
- Calendar reading; calendar events, alarms and timers that wait for a Confirm tap
- Manager mode: morning briefing, get-ready reminders, evening wrap-up, clash warnings,
  to-dos and remembered preferences (timing is plain code in `Plan.kt`, not the model)
- Animated character from the web prototype

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./gradlew :app:assembleDebug`.

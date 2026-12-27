# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

A personal manager that runs on the phone. The manager work is plain code, so it is instant and
predictable. A language model is used for one thing only: free chat.

- Everything happens in one chat, in Korean or English. Ask "뭐 할 수 있어?" or "what can you do" for the phrases
- "7시에 깨워줘" or "call me at 7": Jason rings like a phone call instead of setting an alarm, says it in his own voice
  ([Supertonic 3](https://huggingface.co/Supertone/supertonic-3), OpenRAIL-M, via [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)), and sends a message if you don't pick up
- "치과까지 40분 걸려" and "치과 갈 때 보험증 챙겨": he says when to leave and what to take
- Move or cancel events in the chat, a warning when a new time is already taken, and daily calls
- Morning briefing, get-ready reminders, evening wrap-up, clash warnings, follow-ups ("how did the interview go?")
- Plain-code phrases (`Quick.kt`, `QuickKo.kt`) for events, alarms, timers, to-dos and preferences; anything that writes to the calendar or clock waits for a yes
- Free chat in English and Korean with Gemma 4 E2B (Apache-2.0) through [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM).
  Downloaded the first time you chat, loaded only when needed, and unloaded when idle
- Chat in short bubbles, with replies to a chosen message or a few words of it
- itunda colours, icons and the Pretendard font

You cannot talk to him on a call, and there are no video calls or camera. The version that had them is on the `jason-full-ai` branch.

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./fetch-voice.sh && ./gradlew :app:assembleDebug`.

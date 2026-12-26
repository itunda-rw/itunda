# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

A personal manager that runs on the phone. The manager work is plain code, so it is instant and
predictable. A language model is used for one thing only: free chat.

- Opens into a chat with Jason. 📋 오늘 shows today and tomorrow, to-dos and what he remembers, with forms to add events and to-dos
- Morning briefing, get-ready reminders, evening wrap-up, clash warnings, follow-ups ("how did the interview go?")
- Set phrases for events, alarms, timers, to-dos and preferences (`Quick.kt`, `Overheard.kt`); anything that writes to the calendar or clock waits for a yes
- Free chat in English and Korean with Gemma 4 E2B (Apache-2.0) through [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM).
  Downloaded the first time you chat, loaded only when needed, and unloaded when idle
- Chat in short bubbles, with replies to a chosen message or a few words of it
- itunda colours, icons and the Pretendard font

There are no voice or video calls and no camera. The version that had them is on the `jason-full-ai` branch.

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./gradlew :app:assembleDebug`.

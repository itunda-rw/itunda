# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

- The app opens straight into a chat with Jason, like a messaging app; voice and video calls are at the top. Everything is dark
- Picks a model for the phone (Gemma 4 E2B, or E4B if asked; both Apache-2.0) and downloads it itself
- Measures graphics chip and processor on first run and keeps the fastest; timers, alarms and "today" are answered by plain code (`Quick.kt`)
- Speaks English and Korean with [Supertonic 3](https://huggingface.co/Supertone/supertonic-3)
  (OpenRAIL-M model licence) through [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).
  Say "next voice", "voice 3", "cuter" or "lower voice" to change how Jason sounds
- Sends messages you can reply to, and rings like a call when you ask ("call me at 8")
- On calls he acts out the conversation: faces and gestures, and lips that follow his voice
- With the big brain, talks more like a friend; remembers recent conversations on the phone and asks how things went
- Hears you only during a call (SenseVoice speech-to-text, Silero speech detection, English and Korean)
- "What do you see" / "read this" takes one photo, labelled and read on the phone with ML Kit
- Offline chat via [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)
- Calendar reading; calendar events, alarms and timers that wait for a yes
- Manager mode: morning briefing, get-ready reminders, evening wrap-up, clash warnings,
  to-dos and remembered preferences (timing is plain code in `Plan.kt`, not the model)
- itunda colours, icons and the Pretendard font (`assets/icons/`, `assets/fonts/`)
- Chat in short bubbles: several messages are read together, and any message (or a few words of it) can be quoted
- Send a photo with + in the chat: Gemma looks at it on the phone (if that keeps crashing, Jason only names what is in it)
- Voice and video calls with Jason, from the top of the chat. On a call you can cut in while he talks, and he waits if your sentence sounds unfinished
- A character with a drawing for each mood (`assets/cat/`), animated in `assets/cat.js`

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./fetch-voice.sh && ./gradlew :app:assembleDebug`.

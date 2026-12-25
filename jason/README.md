# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

- One screen: Jason. Tap him and type or talk; there are no menus or settings
- Picks a model for the phone (Gemma 4 E2B, or E4B if asked; both Apache-2.0) and downloads it itself
- Measures graphics chip and processor on first run and keeps the fastest; timers, alarms and "today" are answered by plain code (`Quick.kt`)
- Speaks English and Korean with [Supertonic 3](https://huggingface.co/Supertone/supertonic-3)
  (OpenRAIL-M model licence) through [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).
  Say "next voice", "voice 3", "cuter" or "lower voice" to change how Jason sounds
- Three ways to be with him: talk (voice only, nothing written), silent text chat, and screen mode (a room of panels to look round, by dragging or turning the phone); everything is dark
- Silent text chat; sends messages you can reply to, and rings like a call when you ask ("call me at 8")
- Acts out the conversation: faces and gestures for what you say, lips that follow his voice, a closer view while you talk
- With the big brain, talks more like a friend; remembers recent conversations on the phone and asks how things went
- Keeps listening with the screen off (a notification shows it); answers to "Jason", offers to save plans he overhears, remembers what you tell him about yourself
- Listens (SenseVoice speech-to-text, Silero speech detection, English and Korean)
- "What do you see" / "read this" takes one photo, labelled and read on the phone with ML Kit
- Offline chat via [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)
- Calendar reading; calendar events, alarms and timers that wait for a yes
- Manager mode: morning briefing, get-ready reminders, evening wrap-up, clash warnings,
  to-dos and remembered preferences (timing is plain code in `Plan.kt`, not the model)
- itunda colours, icons and the Pretendard font (`assets/icons/`, `assets/fonts/`)
- Chat in short bubbles: several messages are read together, and any message (or a few words of it) can be quoted
- Voice and video calls with Jason, from the top of the chat. On a call you can cut in while he talks, and he waits if your sentence sounds unfinished
- A character with a drawing for each mood (`assets/cat/`), animated in `assets/cat.js`

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./fetch-voice.sh && ./gradlew :app:assembleDebug`.

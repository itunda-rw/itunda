# Iris Visual Communication System

## Product direction

Iris is a conversational AI companion that communicates through **voice, text, character acting, and visual explanations**. Unlike a voice-only assistant, Iris should make the meaning of a response understandable at a glance.

The animated character is Iris's persistent identity and the emotional anchor of the experience. It is not a decorative avatar beside a conventional chatbot. The character, conversation, and task results form one interface.

Take broad inspiration from anime and visual-novel communication techniques—expressive acting, readable reaction symbols, gesture language, and visual staging—while creating an original Iris character, original symbols, and an original visual identity. Do not reproduce Orochi or any existing anime character.

## Four communication channels

1. **Character acting** — eyes, eyebrows, mouth, head angle, posture, hands, and movement express the current conversational intent.
2. **Micro-visuals** — small original symbols, speech/thought bubbles, emphasis marks, and motion accents reinforce meaning.
3. **Plain-language conversation** — short, natural sentences remain the source of truth; visuals support rather than replace clear words.
4. **Task visuals** — structured cards and illustrations show schedules, routes, maps, reminders, lists, progress, and results.

## Character acting vocabulary

| Intent/state | Character acting | Supporting visual |
|---|---|---|
| Available | relaxed posture, gentle breathing, natural blink | small attentive sparkle, no constant busy effects |
| Listening | turns toward user, attentive eyes, slight nod | soft listening ripples only while microphone capture is active |
| Thinking | gaze shifts briefly, hand near chin, thoughtful brow | small thought marks; avoid fake loading or random symbols |
| Explaining | open palm, eye contact, measured gestures | speech bubble with one short key phrase |
| Asking a question | slight head tilt, curious expression | one clear question bubble |
| Working | focused expression, purposeful movement | real task progress indicator tied to actual operation |
| Waiting for permission | pauses and gestures toward a simple explanation | clear system permission rationale and action |
| Success | warm smile, confident nod, small celebratory motion | check mark and concise verified result |
| Cannot do / failed | empathetic expression, gentle head shake | plain explanation and a practical next step |
| Concern / warning | attentive serious expression, restrained motion | clear warning symbol and direct explanation |

Expressions must be state-driven and meaningful. Do not show listening while only the keyboard is focused. Do not show success until the native operation confirms success. Do not show progress animations that imply an operation is happening when it is not.

## Anime-inspired visual grammar

Use a restrained, original vocabulary:
- **Emotion:** expressive eye shape, eyebrow angle, mouth shape, posture and timing.
- **Attention:** glance or gesture toward the exact card, button, or result being discussed.
- **Question:** curious head tilt and one question mark motif.
- **Idea:** a subtle original idea/spark motif, not a random shower of emoji.
- **Important:** focused framing and one accent emphasis, not flashing or excessive exclamation marks.
- **Completion:** a clear affirmative expression and check mark after confirmed completion.
- **Uncertainty:** thoughtful expression and an explicit question; never visually imply certainty where Iris is unsure.

Avoid clutter, constant particles, overacting, and excessive emoji. The character should feel alive, composed, and approachable—not noisy.

## Visual task communication

The assistant should select a visual representation when it reduces cognitive effort:
- Daily schedule: chronological timeline with readable event cards.
- Travel and public transport: route map, numbered steps, transfer points, departure/arrival times, and clear walking segments.
- Reminders: one concise reminder card with date/time and confirmation status.
- Messaging/calling: recipient and message/call intent preview, then explicit confirmation before consequential action.
- Multi-step work: simple progress stages with current step and honest status.
- Explanations: one simple diagram or illustration with short labels when prose alone is difficult.

Every visual task result must be grounded in real data from a capability or clearly labeled as an example. Never fabricate personal information or operation status.

## Accessibility and user control

- Plain language first; visuals reinforce the words and never carry essential meaning alone.
- Readable text, high contrast, scalable layouts, and screen-reader descriptions for every meaningful visual cue.
- Never rely on color alone to communicate state.
- Keep animation calm; respect Android reduced-motion/system animation preferences.
- Do not flash, shake aggressively, or use distracting loops.
- Offer consistent visual meaning across screens so users learn the character's cues.
- Children, older adults, and users with reading difficulties should be able to understand the next step without decoding complex symbols.

## Technical architecture direction

Keep character animation declarative and native in Jetpack Compose. Model the character with an explicit semantic state and a small set of expression/gesture parameters. Drive those parameters from actual app events:
- microphone start/stop and speech recognition callbacks,
- inference start/token/result/error,
- native tool start/progress/success/failure,
- permission request/grant/denial,
- text-to-speech start/utterance completion.

Separate **semantic intent** (e.g. listening, explaining, waiting for permission) from **rendering** (face, pose, motion, micro-visual). This prevents the UI from hard-coding arbitrary animation to unrelated events and makes the character extensible.

Task visuals should be reusable Compose components, not flattened images. Character art may be rendered with Compose drawing or a layered animation asset pipeline, but the semantic state and accessible text remain native and testable.

## Delivery sequence

1. Define a stable original character model and visual identity; replace the current rough drawn placeholder with a polished, expressive design.
2. Expand the state model into semantic intent plus expression and gesture; add face/pose transitions and attention direction.
3. Add visual speech/thought bubbles and contextual micro-visuals.
4. Connect microphone and text-to-speech events to real listening/speaking animation.
5. Add structured task visuals, starting with calendar agenda and then route/travel guidance.
6. Test comprehension with users of different ages and reading abilities; reduce motion and clutter based on feedback.

## Acceptance criteria

- A user can identify whether Iris is listening, thinking, explaining, working, waiting, or finished without reading a long status message.
- A visual cue never contradicts the real app operation.
- Character gestures direct attention to the relevant result rather than being random decoration.
- Important information is always available in plain text and accessible semantics.
- Visual task summaries use real, traceable data.
- The character remains recognizable and expressive in light/dark mode and at different text/display sizes.

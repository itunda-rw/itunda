# Jason

A standalone Android assistant that runs an open-weight LLM on the phone.
Separate from the itunda apps: its own Gradle build, nothing shared.

A personal manager that runs on the phone. The manager work is plain code, so it is instant and
predictable. A language model is used only for free chat and for talking and looking on calls.

- Everything happens in one chat, in Korean or English. Ask "뭐 할 수 있어?" or "what can you do" for the phrases
- "7시에 깨워줘" or "call me at 7": Jason rings like a phone call instead of setting an alarm, says it in his own voice
  ([Supertonic 3](https://huggingface.co/Supertone/supertonic-3), OpenRAIL-M, via [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)), and sends a message if you don't pick up
- "치과까지 40분 걸려" and "치과 갈 때 보험증 챙겨": he says when to leave and what to take
- Move or cancel events in the chat, a warning when a new time is already taken, and daily calls
- After an appointment he asks how it went, at most twice a day
- With the microphone allowed and the ears downloaded, picking up his call starts a two-way conversation
- Morning briefing, get-ready reminders, evening wrap-up, clash warnings, follow-ups ("how did the interview go?")
- Plain-code phrases (`Quick.kt`, `QuickKo.kt`) for events, alarms, timers, to-dos and preferences; anything that writes to the calendar or clock waits for a yes
- Free chat in English and Korean with Gemma 4 E2B (Apache-2.0) through [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM).
  Downloaded the first time you chat, loaded only when needed, and unloaded when idle
- Chat in short bubbles, with replies to a chosen message or a few words of it
- itunda colours, icons and the Pretendard font

## His own map

The map button, or "강남역 어디야" / "지도 보여줘". `fetch-maps.sh` builds it from raw OpenStreetMap data (ODbL) for all of
South Korea with [Planetiler](https://github.com/onthegomap/planetiler); [MapLibre Native](https://github.com/maplibre/maplibre-native)
draws it. The "Jason map" workflow publishes it as the `jason-map` release; the app downloads it once, then works offline.

Walking and driving directions ("강남역까지 얼마나 걸려", "directions to City Hall") come from our own road graph
(`maps/roads.py`) and A* search (`Router.kt`). Times assume typical city speeds: no traffic or public
transport. Cars obey OpenStreetMap's one-way streets and simple banned turns.

The map comes light or dark, with the subway in its line colours (`maps/style.py` writes both looks). Choosing a place on the map offers spoken turn-by-turn guidance, on foot or by car (`Guide.kt`). It works while the
map is open. A station card shows the next scheduled trains, and subway trips use real departure times (Seoul Metro lines 1-9 and Korail's lines around them, packed by tools/timetable.py; rebuild it when the timetables change). Trips over 50 km offer KTX and regular trains by Korail's timetables (packed by tools/intercity.py), with the way to the first station counted in. Keys are optional and never asked for: with your own (⋯ → 실시간 키), a stop or station card shows live arrivals for Gyeonggi buses and Seoul-area subways; the keys stay on the phone. Bus stops show close up; tapping one lists the numbers that leave it and draws their way. 길찾기 also offers journeys on one bus or two. Seoul and Gyeonggi routes are the official ones (packed by tools/busroutes.py); elsewhere the map's OpenStreetMap routes are used, which lack many. Stations carry the badges of their lines, and a train ride shows every stop, with where to get on, change and get off. Markers, shortcuts and tabs use itunda's own icons, and its faces show what Jason is up to (searching, lost, arrived). The map is flat (2D) to stay light. A shortcut such as 카페 lists the places nearest first, and after dragging the map 이 지역에서 다시 검색 looks again there. 길찾기 takes any start and destination, swaps them, and compares train, car and walking. Subway journeys (lines, changes and estimated times, no timetables) come from the same data. Places can be saved as 집, 회사 or a star ("집까지 얼마나 걸려" then works in chat). "근처 카페" or "pharmacies near me" lists the closest places of a kind.

## Voice and video calls

The buttons at the top of the chat. Speech is written down by SenseVoice on the phone (about 240 MB, downloaded on the first call).
He picks up with a hello that mentions what is coming soon, speaks up once after a long silence, and says goodbye.
On a video call he reacts to a few things the camera notices, and looks with Gemma when your words point at something
("이거 어때?"). The ears, eyes and camera are loaded only while a call is on. The older all-AI version is on `jason-full-ai`.

The APK is built by `.github/workflows/jason-apk.yml` (artifact `jason-apk`).
Local build: `cd jason && ./fetch-voice.sh && ./fetch-maps.sh && ./gradlew :app:assembleDebug`.

When an event names a place the map knows, Jason works out when to leave from where you are (or home), by walking, transit at that hour, or car, and reminds you then. A travel time you tell him takes priority.
Far-off events use the Korail timetable (the last train that arrives in time). Jason asks to see location all the time and to run without battery limits, so the reminder is right and on time.
Seoul bus riding times are the measured ones for the hour and kind of day (data.seoul.go.kr OA-21217, week of 2026-12-14, packed by `tools/bustimes.py`); Gyeonggi buses and cars near Seoul are scaled by the same hourly pattern. Nothing is live.
The route screen also takes an arrival time and shows when to set out for each way of going.
The chat answers the same question: "3시까지 서울역 가려면 언제 나가?"
He then offers to call you ten minutes before it is time to go.
The route screen keeps the last few ways looked up, and sorts bus ways by time, changes or walking.
Every place card has 출발 and 도착, and a long-pressed spot is named after the station or shop beside it.
Station cards show the first and last trains, and a way that rides a last train says so.
Tapping a bus number at a stop shows its route, with the riding time to every stop ahead.

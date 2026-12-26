# Iris native Android capability plan

Iris is a chat-first native Android assistant. The chat is the single user-facing control surface; Android APIs are the action layer behind it. The animated Iris character remains visible and reflects real assistant states.

## Principles

- Do not request permissions at install or on first launch unless a feature truly requires them.
- Request the smallest permission at the moment the user asks for the related task.
- Explain permission prompts in plain language before Android displays them.
- If access is denied, explain what cannot be done and offer a useful alternative.
- Never claim an action succeeded until the Android API confirms success.
- Require explicit confirmation before sending messages, placing calls, changing calendar entries, sharing location, or other consequential actions.
- Keep private data on-device where practical; retrieve only the fields needed for the requested task.
- Do not add fake integrations, simulated purchases, or UI controls for unsupported actions.
- Keep the character's listening, thinking, working, speaking, and completed states synchronized with actual work.

## Capability roadmap

| Capability | Android integration | Permission / consent | Status |
|---|---|---|---|
| Read calendar | CalendarContract.Instances | READ_CALENDAR at time of request | First integration in this branch |
| Local reminders | AlarmManager + NotificationManager | POST_NOTIFICATIONS where required; explicit confirmation | Existing implementation |
| Camera | Activity Result camera capture; image pipeline for model vision | Prefer system camera intent; CAMERA only for in-app camera | Planned |
| Voice input | Android SpeechRecognizer / speech-to-text | RECORD_AUDIO at time of request | Planned |
| Spoken responses | Android TextToSpeech | No runtime permission for local TTS | Planned |
| Contacts | ContactsContract | READ_CONTACTS at time of request | Planned |
| Location | Fused Location Provider or platform location APIs | Fine/coarse location only when requested | Planned |
| Calls | ACTION_DIAL initially | User confirms call; ACTION_CALL requires CALL_PHONE | Planned |
| SMS / messaging | ACTION_SENDTO first | User reviews and sends; direct SMS needs SEND_SMS and policy review | Planned |
| Calendar creation/editing | CalendarContract intents or provider operations | WRITE_CALENDAR / explicit confirmation | Planned |
| Files and sharing | Storage Access Framework | User chooses files through system picker | Planned |
| Maps/navigation | Maps intents and location APIs | Location permission only when needed | Planned |

## First implemented path: today's schedule

1. User asks in chat for today's schedule.
2. Iris stores the user message in encrypted conversation history.
3. If READ_CALENDAR is not granted, Iris requests it only then.
4. On grant, CalendarAgendaReader reads today's event instances in local device time.
5. Iris returns a concise, chronological list in the conversation.
6. Empty calendars and denied permissions are reported honestly.

The calendar reader is read-only. It does not create, edit, or delete events.

## Implementation sequence

1. Validate calendar read end-to-end on a physical Android device and refine natural-language intent matching.
2. Add speech input and text-to-speech, with visible character reactions.
3. Add camera capture and a verified on-device image-understanding path.
4. Add contacts, location, calls, and message composition with confirmation gates.
5. Add calendar create/edit flows after the read path is stable.
6. Build a typed tool/action router so the model proposes structured actions and app code validates and executes them. Never execute arbitrary model-generated code or intents.

## Release gate

A capability is not considered complete until its permission flow, denied-permission path, cancellation path, real API result, offline/error behavior, privacy boundary, and physical-device test have been verified. A passing source build alone is not proof that the capability works on a user's phone.

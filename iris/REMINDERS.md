# Iris local reminders

## Implemented platform foundations

- Android uses the native AlarmManager inexact idle-allowed scheduling path and a private BroadcastReceiver that posts a local notification.
- iOS uses UserNotifications and requests alert, sound and badge authorization when scheduling.
- Both scheduling APIs require an explicit `userConfirmed: true` argument and reject past reminders.
- Android checks notification permission before creating the alarm. The calling UI must request Android 13+ `POST_NOTIFICATIONS` permission first.
- iOS persists a local reminder record and removes the pending notification if record persistence fails.
- No server, Itunda account, cloud scheduler or remote push service is involved.

## Current limitations

- A manual native reminder flow is now available from the chat header on Android and iOS. The user enters a title and local date/time, reviews the exact details, then explicitly confirms scheduling.
- Android requests `POST_NOTIFICATIONS` at the point the user confirms a reminder (Android 13+); the editor explains why the permission is needed. A granted permission is not treated as consent to schedule—the separate confirmation is still required.
- iOS requests notification authorization from the native scheduler only after the user confirms the reviewed reminder.
- The model tool event path is still not connected. No model-originated reminder can currently be scheduled.
- Reminder editing and confirmation are implemented, but the reminder list, edit/reschedule UI and cancellation controls are not yet exposed.
- Android uses an inexact alarm and may deliver later than requested. Durable reminder records and reboot rescheduling are not yet implemented on Android.
- iOS notification authorization can be denied or changed in Settings. The UI must present that state clearly.
- Time-zone presentation and daylight-saving behavior need a deliberate product decision; the tool contract currently accepts an absolute timestamp.
- Add tests for permission denial, cancellation, past timestamps, duplicate requests, reboot/relaunch behavior and notification delivery on real devices.

## Safety

A model tool call is only a proposal. The deterministic policy validates it, and a separate native confirmation surface must authorize scheduling. Permission alone is not consent to create a particular reminder. This scheduler does not provide messaging, calling, payment, banking or financial tools.

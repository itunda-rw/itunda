# Iris local reminders

## Implemented platform foundations

- Android uses the native AlarmManager inexact idle-allowed scheduling path and a private BroadcastReceiver that posts a local notification.
- iOS uses UserNotifications and requests alert, sound and badge authorization when scheduling.
- Both scheduling APIs require an explicit `userConfirmed: true` argument and reject past reminders.
- Android checks notification permission before creating the alarm. The calling UI must request Android 13+ `POST_NOTIFICATIONS` permission first.
- iOS persists a local reminder record and removes the pending notification if record persistence fails.
- No server, Itunda account, cloud scheduler or remote push service is involved.

## Current limitations

- The scheduler APIs are not yet connected to the chat UI or the model tool event path. No model-originated reminder can currently be scheduled.
- A dedicated review/confirmation UI must show the exact title and local date/time, then invoke the scheduler only after the user taps confirm.
- Android's inexact alarm may be delivered later than requested. This avoids special exact-alarm access. Reboot rescheduling and durable reminder-record storage are not yet implemented on Android.
- iOS notification authorization can be denied or changed in Settings. The UI must present that state clearly.
- Time-zone presentation and daylight-saving behavior need a deliberate product decision; the tool contract currently accepts an absolute timestamp.
- Add tests for permission denial, cancellation, past timestamps, duplicate requests, reboot/relaunch behavior and notification delivery on real devices.

## Safety

A model tool call is only a proposal. The deterministic policy validates it, and a separate native confirmation surface must authorize scheduling. Permission alone is not consent to create a particular reminder. This scheduler does not provide messaging, calling, payment, banking or financial tools.

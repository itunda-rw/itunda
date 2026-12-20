# Iris local reminders

## Implemented platform foundations

- Android uses native AlarmManager inexact idle-allowed scheduling and a private BroadcastReceiver for local notifications.
- Android persists confirmed reminder IDs, titles and due times in app-private SharedPreferences before installing alarms. Cancellation removes both the alarm and its saved record.
- Android restores future reminders after `BOOT_COMPLETED`; expired records are discarded. Restoration is independent of notification permission, which is checked again when an alarm fires.
- iOS uses UserNotifications and requests alert, sound and badge authorization when scheduling.
- Both scheduling APIs require an explicit `userConfirmed: true` argument and reject past reminders.
- Android checks notification permission before creating the alarm. The calling UI requests Android 13+ `POST_NOTIFICATIONS` permission first.
- iOS persists reminder records as an atomically replaced JSON file in app-private Application Support, with file protection set to complete-until-first-user-authentication. Existing UserDefaults records are migrated on first read and removed only after the file write succeeds. A failed write rolls back the newly installed notification; corrupt data is surfaced rather than silently treated as an empty list or overwritten.
- No server, Itunda account, cloud scheduler or remote push service is involved.

## Current limitations

- A manual native reminder flow is available from the chat header on Android and iOS. The user enters a title and local date/time, reviews the exact details, then explicitly confirms scheduling.
- Android requests `POST_NOTIFICATIONS` at the point the user confirms a reminder (Android 13+); the editor explains why the permission is needed. A granted permission is not treated as consent to schedule—the separate confirmation is still required.
- iOS requests notification authorization from the native scheduler only after the user confirms the reviewed reminder.
- The model tool event path is still not connected. No model-originated reminder can currently be scheduled.
- Native reminder-manager screens are exposed on Android and iOS. They list future reminders saved on the device and provide cancel and reschedule actions. Rescheduling preloads the existing title and date/time, presents an edit screen, and requires a separate explicit confirmation before the replacement is installed. The old reminder remains active until its replacement is successfully registered; stale Android alarms are ignored if their saved record has been replaced or cancelled.
- Android uses an inexact alarm and may deliver later than requested. Reboot restoration is implemented but still needs device testing, including force-stop behavior, vendor battery restrictions and permission changes.
- If Android notification permission is revoked after scheduling, the alarm record is consumed at delivery but no notification is shown.
- iOS notification authorization can be denied or changed in Settings. The UI must present that state clearly.
- Time-zone presentation and daylight-saving behavior need a deliberate product decision; the tool contract currently accepts an absolute timestamp.
- iOS reminder persistence now uses atomic file replacement instead of relying on UserDefaults' asynchronous persistence semantics. The migration path and file-protection behavior still need simulator/device validation. Unit tests cover deterministic reminder validation on both platforms: explicit confirmation, title constraints, and past/future timestamps. Scheduler dependencies are now injectable on Android and iOS. Added fake-backed tests cover Android permission denial, alarm-install rollback, cancellation ordering, replacement rollback, and iOS permission denial, persistence rollback, replacement rollback, cancellation ordering, and cancellation-persistence failure. These tests are committed but have not been executed. Duplicate requests, reboot/relaunch, notification delivery and real platform permission transitions still need device-level testing.

## Safety

A model tool call is only a proposal. The deterministic policy validates it, and a separate native confirmation surface must authorize scheduling. Permission alone is not consent to create a particular reminder. This scheduler does not provide messaging, calling, payment, banking or financial tools.

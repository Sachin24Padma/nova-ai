# Permissions

| Permission | Why | When asked | Required? |
|---|---|---|---|
| INTERNET, ACCESS_NETWORK_STATE | Reach the AI provider and APIs you configure; show an offline state | Install time | Yes |
| POST_NOTIFICATIONS (Android 13+) | Reminders, automation results, tap-to-open actions | First reminder or Permissions screen | For reminders and automations |
| RECORD_AUDIO | Push-to-talk voice input, only while the mic button is active | First tap on the mic | For voice |
| SCHEDULE_EXACT_ALARM (Android 12+) | Reminders on the exact minute | Permissions screen (system settings page) | Optional; without it reminders may be a few minutes late |
| RECEIVE_BOOT_COMPLETED | Re-schedule reminders after a restart | Install time | Yes |
| SET_ALARM | Hand alarms and timers to your Clock app | Install time | Yes |
| Notification access (listener service) | `read_notifications` / `clear_notifications` tools and notification-triggered automations | You enable it in system settings | Optional |
| Accessibility service | Global actions only: back, home, recents, notifications shade, lock screen, screenshot | You enable it in system settings | Optional |

**Not requested:** contacts, SMS, call log, location, camera, storage/all-files, overlay, device admin. Documents are opened one at a time via the system file picker.

Settings → Permissions shows the live status of each, with a button to grant or manage it. Revoking any permission just disables the related tools, and they report clearly why.

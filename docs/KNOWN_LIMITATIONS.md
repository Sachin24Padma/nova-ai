# Known limitations

These are honest constraints. Most come from Android's platform rules, and NOVA follows those rules rather than working around them.

1. **Compiled and unit-tested in CI, but not yet verified on a physical phone.** Voice, hands-free, app launching, calling/SMS and the morning greeting behave differently per phone brand and Android version, so real-device feedback is needed. See TESTING.md.
2. **Wake word is opt-in hands-free mode.** Say "Nova" while the Hands-free switch is on (visible mic notification, battery cost, uses the phone's speech recogniser which may send audio to Google). It does not auto-start after a reboot, and some phone brands kill background services unless NOVA is exempt from battery optimisation.
3. **Background app launches are restricted** (Android 10+) unless you allow "Display over other apps" in Permissions. When an automation needs to open an app or screen, it posts a tap-to-open notification instead. Opening several apps in a row from one command may also be limited by the system.
4. **No direct Wi-Fi, Bluetooth, mobile data or brightness toggles.** Modern Android doesn't let regular apps change these. NOVA opens the right settings panel instead.
5. **Calendar events** use the system insert screen, so you confirm each event. Silent calendar writes would need calendar permissions, which NOVA doesn't request.
6. **Alarms and timers** are handed to your Clock app. Some OEM clock apps ignore the "skip UI" flag.
7. **Accessibility** is limited to global actions. NOVA does not read the screen or tap inside other apps.
8. **Local database** (chats, notes and so on) is protected by the app sandbox and Android file-based encryption, not by SQLCipher. API keys are separately encrypted with Keystore. App-level database encryption is on the roadmap.
9. **Image understanding** is OCR text extraction only. Sending images to multimodal models is on the roadmap.
10. **Web search** needs a Brave Search API key.
11. **Scheduling precision:** WorkManager can be delayed by Doze or battery savers, and the minimum interval is 15 minutes. Battery triggers are checked every 15 minutes. Some OEMs (Xiaomi, Oppo, Vivo, Samsung) kill background work unless you exempt NOVA from battery optimisation.
12. **Default model names** may become outdated. Use "Fetch models".
13. **LAN model servers** must use HTTPS. Only localhost or the emulator host may use plain HTTP.
14. **Large documents** are summarised from the first ~120k characters (10 chunks) to limit cost.
15. **Release builds** are not minified/obfuscated yet (R8 rules for reflection-heavy libraries still need tuning).
16. **Voice recognition** quality and offline availability depend on the speech service installed on the phone (usually Google).

17. **Email and WhatsApp** are pre-filled; you tap Send. SMS delivery cannot be confirmed by Android.
18. **Voice quality** uses the phone's own text-to-speech (free, unlimited). Neural voices such as Piper are not bundled yet.
19. **Model overload:** if a model is busy, NOVA retries and switches to a lighter backup model; if all are busy you see a clear message.

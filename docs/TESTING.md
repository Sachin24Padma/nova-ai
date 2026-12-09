# Testing

## What was actually verified (2026-12-08)
The build environment used to write this project had **no Android SDK and no network access**, so:

| Check | Result |
|---|---|
| Pure-logic unit tests compiled with Kotlin 2.0.21 and run with JUnit 4.13.2 (`CalculatorTest`, `UnitConverterTest`, `TextUtilsTest`, `TemplatesTest`, `ConditionsTest`, `SseParserTest`, `InstalledAppsTest`) | **29 / 29 passed** |
| Project-wide import check (every `com.nova.ai.*` import resolves to a declaration; no identifier used without an import) | Passed |
| Manual line-by-line compile review of all 77 source files, the manifest and resources (2026-12-09) | Done. Fixed: a name clash in `SpeechController` (a callback property and `RecognitionListener.onError(Int)` were both `onError`), a non-local `continue` inside a lambda in `WorkflowEngine`, and locale-dependent number formatting in `Calculator`. |
| Full Android compile (`assembleDebug`) | **Not yet run.** First run happens in GitHub Actions |
| `PlanParserTest`, `ProvidersTest` (MockWebServer streaming for OpenAI/Gemini) | Written; they need the serialization plugin and OkHttp, so they run in CI |
| Instrumented tests (`DatabaseTest`, `AppLaunchTest`) | Written; run with the *Instrumented tests* workflow or `./gradlew connectedDebugAndroidTest` |
| Installation and real-device behaviour | **Not yet tested** |

The local harness used test-only stubs for three types that need Android or the serialization compiler plugin (`StepCondition`, `LlmException`, `ProviderId`). The code under test was the real source.

## Running tests
```bash
./gradlew testDebugUnitTest               # JVM unit tests
./gradlew connectedDebugAndroidTest       # needs a device/emulator
```

## Manual device checklist
Use this checklist for the first real-device pass. Each item should be ticked before it's called "verified".

**Setup and chat**
- [ ] App installs and launches on Android 8 (API 26) and Android 14/15.
- [ ] Add an OpenAI or Gemini key, then **Test** and **Fetch models**.
- [ ] Chat streams replies. Switch provider mid-conversation.

**Agent**
- [ ] "Add a task to buy milk and remind me at 6 pm": plan card appears, approve it, and the task and reminder exist and fire.
- [ ] "Open YouTube": the app opens.
- [ ] "Turn on flashlight": the light turns on.
- [ ] "What's my battery?": the reply shows the real value.
- [ ] Airplane mode: the chat shows a clear offline error, and notes and tasks still work.

**Voice and documents**
- [ ] Voice: mic permission prompt, Hindi and English recognition, spoken reply, "open settings" navigation.
- [ ] Import a PDF and a photo of text, summarise them, and ask a question answered from them.

**Automations**
- [ ] Create from the "Morning task briefing" template, then **Run now**: history entry plus notification.
- [ ] Low-battery workflow fires below its threshold, within about 15 minutes.
- [ ] Notification access enabled: a notification-triggered workflow runs.

**Permissions, data and system**
- [ ] Accessibility enabled: "go home" works. Disabled: the tool reports clearly that it's off.
- [ ] Delete everything: the data is gone and the keys are removed.
- [ ] Reboot: pending reminders still fire.
- [ ] Rotate the screen and change dark mode mid-stream: no crash, and state is kept.

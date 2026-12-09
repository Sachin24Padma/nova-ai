# NOVA AI — Personal Android AI Agent

NOVA is an open-source Android assistant that **plans and executes tasks with real tools**, not just a chatbot.
You type or speak a request. A planner model breaks it into steps and assigns each step to one of eight specialist agents. Anything risky waits for your approval, the tools run on the device, and you get a report built only from the real results.

> **Status — please read.** This code was written without access to an Android SDK.
> - The pure-logic unit tests (29) were compiled and passed with Kotlin 2.0.21.
> - **The full Android build has not been compiled or run on a device yet.**
>
> The first GitHub Actions run is the real compile check. See [docs/TESTING.md](docs/TESTING.md).

## Highlights
- **AI providers**
  - OpenAI, Google Gemini, or any OpenAI-compatible endpoint (OpenRouter, Groq, Together, Mistral, DeepSeek, Ollama, LM Studio…).
  - Streaming replies, model picker with "Fetch models", and connection test.
- **Agent system**
  - Planner → validated plan → approval gate → tool executor with retries and one-shot argument repair → honest report.
  - 8 scoped agents: Android, Productivity, Task Manager, Research, Web, Coding, Files, Knowledge.
- **42 built-in tools + custom HTTP plugins**: device control, notes, tasks, reminders, calendar, web search and fetch, PDF/OCR documents, calculator, unit conversion, JSON analysis, translation, workflows. See [docs/FEATURES.md](docs/FEATURES.md).
- **Automations**
  - If/then steps, daily/interval schedules, battery and notification triggers, manual runs.
  - Templates, natural-language workflow builder, history, pause/resume, failure notifications.
- **Voice**: push-to-talk speech recognition, text-to-speech, Hindi + English, voice navigation ("open settings", "नोट्स खोलो").
- **Privacy**
  - API keys encrypted with Android Keystore (AES-256-GCM); no keys in the source.
  - Backups disabled and full activity log.
  - Per-tool disable switches, and delete controls for every data type.
- **Offline**: notes, tasks, reminders, saved chats, documents, calculator, unit converter and automations work without internet. Cloud AI does not.

## Build
Requirements: JDK 17 and the Android SDK (API 35). Android Studio Ladybug or newer works.

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # → app/build/outputs/apk/debug/app-debug.apk
```

Install on a phone with USB debugging: `adb install -r app/build/outputs/apk/debug/app-debug.apk`, or copy the APK over and open it (allow "install unknown apps").

### Signed release APK
Signing is read **only from environment variables**. Never commit a keystore or passwords.

```bash
keytool -genkeypair -v -keystore nova-release.jks -alias nova -keyalg RSA -keysize 4096 -validity 10000
export NOVA_KEYSTORE_PATH=$PWD/nova-release.jks NOVA_KEYSTORE_PASSWORD=… NOVA_KEY_ALIAS=nova NOVA_KEY_PASSWORD=…
./gradlew assembleRelease     # → app/build/outputs/apk/release/app-release.apk
```

## GitHub & CI
```bash
git init && git add . && git commit -m "NOVA AI initial import"
git branch -M main
git remote add origin https://github.com/<you>/nova-ai.git
git push -u origin main
```

`.github/workflows/android.yml` runs on every push and PR:
1. Checks out the code and sets up JDK 17 and the Android SDK.
2. Validates Gradle.
3. Runs the unit tests.
4. Builds the debug APK and uploads it as the **`nova-ai-debug-apk`** artifact (open the run → *Artifacts*).
5. Publishes test reports. If the build fails, the failing step and report are shown in the run summary.

For a signed release from CI, add these repository secrets:
- `NOVA_KEYSTORE_BASE64` (`base64 -w0 nova-release.jks`)
- `NOVA_KEYSTORE_PASSWORD`
- `NOVA_KEY_ALIAS`
- `NOVA_KEY_PASSWORD`

Pushing a `v*` tag runs `release.yml`, which attaches the APKs to a GitHub Release. `instrumented-tests.yml`, run manually, runs the on-device tests on an emulator.

## Documentation
- [Architecture](docs/ARCHITECTURE.md)
- [API setup](docs/API_SETUP.md)
- [Permissions](docs/PERMISSIONS.md)
- [Features](docs/FEATURES.md)
- [Known limitations](docs/KNOWN_LIMITATIONS.md)
- [Testing](docs/TESTING.md)
- [Roadmap](docs/ROADMAP.md)
- [Contributing](CONTRIBUTING.md)

## License
MIT. See [LICENSE](LICENSE).

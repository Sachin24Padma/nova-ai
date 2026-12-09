# Roadmap

**Near term**
- Fix anything the first CI compile and device pass uncovers, and keep tests green.
- R8/minify rules for release builds.
- SQLCipher encryption for the Room database, with a key in Keystore.
- Multimodal image understanding (photo → GPT-4o / Gemini vision) with explicit per-image consent.
- Native tool/function-calling APIs as an alternative to JSON planning.

**Mid term**
- Opt-in wake word ("Hey Nova") via an on-device model in a visible foreground service, with a battery budget.
- Embedding-based semantic search for the knowledge base, stored on the device.
- Calendar read/write with explicit READ/WRITE_CALENDAR opt-in.
- Home-screen widget and Quick Settings tile.
- Encrypted export/import of notes, tasks and workflows.

**Later**
- On-device LLM support (e.g. Gemini Nano / MediaPipe LLM) for private offline chat.
- Plugin manifest format with per-plugin permission review.
- Multi-language UI (Hindi strings).
- Wear OS companion for push-to-talk.

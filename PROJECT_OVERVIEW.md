# WhatsApp Health Assessment Assistant

Component 011 — individual messaging integration and Android project evidence.

## Source layout
- `backends/telegram-gemini/server.mjs`: recovered Gemini analysis, Telegram webhook, Cloudflare Llama narration, validation and retries. This is the successful cloud integration.
- `backends/earlier-openai/server.mjs`: earlier direct Android meal-analysis backend using OpenAI. It is not the historical WhatsApp Web bridge.
- Each backend has its original package manifest and README in its own directory. Root backend files are retained so the branch still contains the original service layout.
- `android/`: Android project snapshot, with original Gradle folder structure. The uploaded snapshot was verified on 7 December 2026: 47 files, including Kotlin source, Gradle configuration, TensorFlow Lite model and labels. See `android/MyApplication/FILE_INDEX.md` for the file descriptions.
- `docs/`: documentation describing available files, earlier stages and limitations.

## Development history and limitations
The original WhatsApp Web prototype used a Node.js bridge and Flask and returned live text and photo responses. Official Meta verification and Twilio webhook setup remained incomplete. Telegram was the successful alternative. Original WhatsApp bridge source has not been recovered; no replacement code is represented as historical evidence. Comments were added retrospectively with AI assistance; the live main branches are unchanged. Nutrition outputs are estimates, not clinically validated. Do not commit API credentials, bot tokens or private test images.

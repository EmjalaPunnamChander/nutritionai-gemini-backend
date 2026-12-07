# FreshPlate AI / NutritionAI — Android project

Android source snapshot for the university project. The original ZIP contained one snapshot, not a Git history. This documentation pass adds comments to existing code and configuration; it does not recreate earlier source versions or change application logic. A fresh build and device test are still required.

## Workflows
- **Current Android scanner:** Compose UI sends a resized JPEG to a Render analysis endpoint, displays estimates, and stores meal history locally. The URL in `analyzeMeal` differs from the BuildConfig endpoint; both are preserved as supplied, and their availability is unverified.
- **Earlier local integration:** `TelegramBotWorker.kt` polls the Mac bridge at localhost and uses the TensorFlow Lite model plus a caption-based answer callback. `macConnection.kt` sends manual text results to the bridge. These files are retained as historical implementation evidence, not proof that the current scanner calls them.
- **WhatsApp prototype:** documented in Component 010 as a Flask/Node.js WhatsApp Web bridge with successful text and photo replies. Official Meta verification and Twilio webhook setup remained incomplete. The original backend code is not present in this archive.
- **Telegram cloud bot:** documented successful meal and non-food responses using the Telegram webhook, Render and Gemini. The cloud backend source is separate and not included in this Android ZIP. Nutrition estimates are not clinically validated.

## Open in Android Studio
Open this directory (the one containing `settings.gradle.kts`), sync Gradle and use a compatible Android SDK/toolchain. Run on a test device. The original SDK settings and dependencies are retained. No build or live endpoint test was carried out during this documentation pass.

## Security and academic submission
Keep the repository private unless the group and asset owners permit publication. Do not commit bot tokens, API keys, personal test images, signing keys or local configuration. Verify the model/labels' redistribution rights. The included example tests are starter tests and do not establish nutrition accuracy. See [file index](FILE_INDEX.md) for every original file. Comments and documentation were assisted by ChatGPT and should be reviewed by the student before academic submission.

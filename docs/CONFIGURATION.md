# Backend configuration and operation

Both cloud services use Node.js and their package manifests specify the start script and minimum Node version. In each backend folder run `npm start` after configuring the necessary environment variables.

Telegram/Gemini service: PORT, GEMINI_API_KEY, TELEGRAM_BOT_TOKEN, TELEGRAM_WEBHOOK_SECRET; optional Cloudflare narration uses CLOUDFLARE_ACCOUNT_ID and CLOUDFLARE_API_TOKEN. Routes: GET /health, POST /analyze (JPEG up to 4 MB), POST /telegram/webhook (secret-authenticated). The webhook accepts private-chat photos and sends a response to the originating chat. Cloudflare narration failure falls back to structured Gemini estimates. Never place actual secrets in Git.

Earlier OpenAI service: PORT, OPENAI_API_KEY, optional OPENAI_MODEL. Routes: GET /health and POST /analyze. Neither service provides clinically verified nutrient values. Package JSON cannot contain inline comments; this document explains its role. No live API calls or build tests were run for this documentation commit.

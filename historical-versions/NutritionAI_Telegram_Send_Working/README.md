# NutritionAI_Telegram_Send_Working

Historical Android source snapshot for **WhatsApp Health Assessment Assistant**. The original uploaded archive is preserved separately; explanatory comments have been added retrospectively with AI assistance. Runtime logic was not intentionally modified. This is not a new historical commit or a claim of independently verified test results.

## What this version contains

- Local TensorFlow Lite food recognition and top-five candidate scores.
- User-confirmed food, portion/toppings and question, passed to the local Llama text model.
- ExecuTorch `LlmModule` reads `models/llama32_1b_instruct.pte` and `models/tokenizer.model` under Android `context.filesDir`. These binaries are provisioned separately; see the repository's root `models/` directory and the applicable Llama licence. Copying them into the repository alone does not provision the Android device.
- Manual Telegram sharing to `http://127.0.0.1:8765/send`. This historical workflow requires a compatible bridge; the bridge server is not included. The later independent cloud Telegram webhook is in `backends/telegram-gemini/`.

## Verification limits

Source inspection only. Not compiled or run. The model scores are not nutritional measurements. The original WhatsApp Flask/Node.js bridge is not in this archive. Common credential patterns were checked, but a final manual review is recommended before public publication.

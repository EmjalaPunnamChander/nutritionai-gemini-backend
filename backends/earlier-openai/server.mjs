// Documentation: WhatsApp Health Assessment Assistant / FreshPlate AI.
// Earlier OpenAI-based Android analysis service; not the WhatsApp Web bridge.
// Comments added retrospectively; application logic is unchanged.

import http from "node:http";

// Read deployment settings and API configuration from environment variables.
const PORT = Number(process.env.PORT || 10000);
const API_KEY = process.env.OPENAI_API_KEY;
const MODEL = process.env.OPENAI_MODEL || "gpt-4.1-mini";

// Define limits on upload size and requests per minute.
const MAX_IMAGE_BYTES = 4 * 1024 * 1024;
const MAX_REQUESTS = 5;
const WINDOW_MS = 60 * 1000;
const rateLimits = new Map();

// Return a JSON response without caching meal data.
function sendJson(res, status, data) {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store"
  });
  res.end(JSON.stringify(data));
}

// Collect request chunks while enforcing a four-megabyte limit.
function readImage(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    let finished = false;

    req.on("data", (chunk) => {
      if (finished) return;
      size += chunk.length;

      if (size > MAX_IMAGE_BYTES) {
        finished = true;
        reject(new Error("Image is too large (maximum 4 MB)."));
        req.destroy();
        return;
      }

      chunks.push(chunk);
    });

    req.on("end", () => {
      if (!finished) {
        finished = true;
        resolve(Buffer.concat(chunks));
      }
    });

    req.on("error", (error) => {
      if (!finished) {
        finished = true;
        reject(error);
      }
    });
  });
}

// Track requests by socket IP in a one-minute window.
function checkRateLimit(req) {
  const ip = req.socket.remoteAddress || "unknown";
  const now = Date.now();
  const record = rateLimits.get(ip);

  if (!record || now - record.start >= WINDOW_MS) {
    rateLimits.set(ip, { start: now, count: 1 });
    return true;
  }

  if (record.count >= MAX_REQUESTS) return false;

  record.count++;
  return true;
}

// Define the expected structured meal-analysis response.
const nutritionSchema = {
  type: "object",
  additionalProperties: false,
  properties: {
    title: { type: "string" },
    foods: {
      type: "array",
      items: { type: "string" }
    },
    calories: { type: "number" },
    protein: { type: "number" },
    carbs: { type: "number" },
    fat: { type: "number" },
    advice: { type: "string" },
    uncertainty: { type: "string" }
  },
  required: [
    "title",
    "foods",
    "calories",
    "protein",
    "carbs",
    "fat",
    "advice",
    "uncertainty"
  ]
};

// Send a meal image to the configured OpenAI model for nutritional estimates.
async function analyzeFood(image) {
  if (!API_KEY) {
    throw new Error("OPENAI_API_KEY is not configured.");
  }

  // Encode the image for the multimodal API request.
  const base64 = image.toString("base64");

  const response = await fetch(
    "https://api.openai.com/v1/responses",
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${API_KEY}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: MODEL,
        instructions:
          "You are NutritionAI, a food recognition and nutrition " +
          "estimation assistant. Examine the food photograph and " +
          "identify visible food items. Estimate the total calories, " +
          "protein, carbohydrates, and fat for the entire meal. " +
          "All nutrition values must be nonnegative numbers. " +
          "Calories are in kcal and macros are in grams. " +
          "Use realistic portion estimates. " +
          "Never claim exact measurements from an image. " +
          "If the image does not clearly contain food, return " +
          "an empty foods array, zero nutrition values, and " +
          "explain the problem in uncertainty. " +
          "Keep advice brief, helpful, and nonjudgmental.",
        input: [
          {
            role: "user",
            content: [
              {
                type: "input_text",
                text: "Identify this meal and estimate its nutrition."
              },
              {
                type: "input_image",
                image_url: `data:image/jpeg;base64,${base64}`
              }
            ]
          }
        ],
        text: {
          format: {
            type: "json_schema",
            name: "nutrition_analysis",
            strict: true,
            schema: nutritionSchema
          }
        },
        max_output_tokens: 700
      }),
      signal: AbortSignal.timeout(60000)
    }
  );

  if (!response.ok) {
    const errorText = await response.text();
    console.error(
      "OpenAI request failed:",
      response.status,
      errorText.slice(0, 500)
    );
    throw new Error("Food analysis service failed.");
  }

  // Extract and parse the structured response returned by the API.
  const result = await response.json();

  const outputText = (result.output || [])
    .flatMap((item) => item.content || [])
    .filter((item) => item.type === "output_text")
    .map((item) => item.text)
    .join("");

  if (!outputText) {
    throw new Error("AI returned no analysis.");
  }

  return JSON.parse(outputText);
}

// Route the health check and direct JPEG analysis endpoint.
const server = http.createServer(async (req, res) => {
  const path = (req.url || "/").split("?")[0];

  if (req.method === "GET" && path === "/health") {
    return sendJson(res, 200, { status: "ok" });
  }

  if (req.method !== "POST" || path !== "/analyze") {
    return sendJson(res, 404, {
      error: "Endpoint not found."
    });
  }

  // Reject requests exceeding the in-memory rate limit.
  if (!checkRateLimit(req)) {
    return sendJson(res, 429, {
      error: "Too many requests. Please try again later."
    });
  }

  // Accept JPEG uploads only.
  const contentType = req.headers["content-type"] || "";

  if (!contentType.toLowerCase().startsWith("image/jpeg")) {
    return sendJson(res, 415, {
      error: "Please upload a JPEG image."
    });
  }

  // Reject oversized declared uploads before buffering.
  const declaredSize = Number(req.headers["content-length"]);

  if (
    Number.isFinite(declaredSize) &&
    declaredSize > MAX_IMAGE_BYTES
  ) {
    return sendJson(res, 413, {
      error: "Image is too large."
    });
  }

  try {
    const image = await readImage(req);

    if (
      image.length < 4 ||
      image[0] !== 0xff ||
      image[1] !== 0xd8 ||
      image[image.length - 2] !== 0xff ||
      image[image.length - 1] !== 0xd9
    ) {
      return sendJson(res, 400, {
        error: "Invalid JPEG image."
      });
    }

    const analysis = await analyzeFood(image);
    return sendJson(res, 200, analysis);
  } catch (error) {
    console.error("NutritionAI error:", error.message);

    if (res.destroyed) return;

    return sendJson(res, 500, {
      error: "Unable to analyze this image. Please try again."
    });
  }
});

// Start the HTTP service on the configured deployment port.
server.listen(PORT, "0.0.0.0", () => {
  console.log(`NutritionAI backend running on port ${PORT}`);
});

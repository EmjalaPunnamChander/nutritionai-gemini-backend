import http from "node:http";

const PORT = Number(process.env.PORT || 10000);
const MAX_IMAGE_BYTES = 4 * 1024 * 1024;
const MAX_REQUESTS = 5;
const WINDOW_MS = 60 * 1000;
const rateLimits = new Map();

const nutritionFields = ["calories", "protein", "carbs", "fat"];

const nutritionSchema = {
  type: "object",
  properties: {
    title: { type: "string" },
    foods: { type: "array", items: { type: "string" } },
    calories: { type: "number", minimum: 0 },
    protein: { type: "number", minimum: 0 },
    carbs: { type: "number", minimum: 0 },
    fat: { type: "number", minimum: 0 },
    advice: { type: "string" },
    uncertainty: { type: "string" }
  },
  required: [
    "title",
    "foods",
    ...nutritionFields,
    "advice",
    "uncertainty"
  ]
};

function sendJson(res, status, data) {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store"
  });
  res.end(JSON.stringify(data));
}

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

async function analyzeFood(image) {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    throw new Error("GEMINI_API_KEY is not configured in Render.");
  }

  const response = await fetch(
    "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
    {
      method: "POST",
      headers: {
        "x-goog-api-key": apiKey,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        contents: [{
          role: "user",
          parts: [
            {
              text:
                "Analyse this meal photo. Identify each clearly visible food. " +
                "Estimate total calories in kcal and protein, carbs, and fat " +
                "in grams for the visible meal. Use nonnegative numbers. " +
                "Explain uncertainty about portions and ingredients. " +
                "Keep advice brief and practical. If no food is clearly " +
                "visible, return an empty foods array and zero nutrition values."
            },
            {
              inlineData: {
                mimeType: "image/jpeg",
                data: image.toString("base64")
              }
            }
          ]
        }],
        generationConfig: {
          responseMimeType: "application/json",
          responseJsonSchema: nutritionSchema,
          maxOutputTokens: 1024
        }
      }),
      signal: AbortSignal.timeout(60000)
    }
  );

  if (!response.ok) {
    const details = await response.json().catch(() => null);
    console.error(
      "Gemini request failed:",
      response.status,
      details?.error?.status ?? ""
    );

    if (response.status === 429) {
      return {
        status: 429,
        body: { error: "Gemini's usage limit was reached. Try again later." }
      };
    }

    throw new Error("Gemini could not analyse the image.");
  }

  const result = await response.json();
  const parts = result.candidates?.[0]?.content?.parts ?? [];
  const output = parts
    .filter(part => !part.thought && typeof part.text === "string")
    .map(part => part.text)
    .join("");

  if (!output) {
    throw new Error("Gemini returned no analysis.");
  }

  const analysis = JSON.parse(output);
  if (
    !analysis ||
    !Array.isArray(analysis.foods) ||
    !analysis.foods.every(food => typeof food === "string") ||
    ![analysis.title, analysis.advice, analysis.uncertainty]
      .every(value => typeof value === "string") ||
    !nutritionFields.every(field =>
      Number.isFinite(analysis[field]) && analysis[field] >= 0
    )
  ) {
    throw new Error("Gemini returned an invalid nutrition result.");
  }

  return { status: 200, body: analysis };
}

const server = http.createServer(async (req, res) => {
  const path = (req.url || "/").split("?")[0];

  if (req.method === "GET" && path === "/health") {
    return sendJson(res, 200, { status: "ok" });
  }

  if (req.method !== "POST" || path !== "/analyze") {
    return sendJson(res, 404, { error: "Endpoint not found." });
  }

  if (!checkRateLimit(req)) {
    return sendJson(res, 429, { error: "Too many requests. Try again later." });
  }

  const contentType = (req.headers["content-type"] || "")
    .split(";")[0].trim().toLowerCase();
  if (contentType !== "image/jpeg") {
    return sendJson(res, 415, { error: "Please upload a JPEG image." });
  }

  if (Number(req.headers["content-length"]) > MAX_IMAGE_BYTES) {
    return sendJson(res, 413, { error: "Image is too large. Maximum 4 MB." });
  }

  try {
    const chunks = [];
    let size = 0;

    for await (const chunk of req.iterator({ destroyOnReturn: false })) {
      size += chunk.length;
      if (size > MAX_IMAGE_BYTES) {
        res.setHeader("Connection", "close");
        return sendJson(res, 413, { error: "Image is too large. Maximum 4 MB." });
      }
      chunks.push(chunk);
    }

    const image = Buffer.concat(chunks, size);
    if (
      image.length < 4 ||
      image[0] !== 0xff ||
      image[1] !== 0xd8 ||
      image[image.length - 2] !== 0xff ||
      image[image.length - 1] !== 0xd9
    ) {
      return sendJson(res, 400, { error: "Invalid JPEG image." });
    }

    const result = await analyzeFood(image);
    return sendJson(res, result.status, result.body);
  } catch (error) {
    console.error("NutritionAI error:", error.message);
    if (!res.destroyed) {
      return sendJson(res, 500, {
        error: "Unable to analyse this image. Please try again."
      });
    }
  }
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`NutritionAI backend running on port ${PORT}`);
});

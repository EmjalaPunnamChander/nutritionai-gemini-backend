// FreshPlate AI: Local TensorFlow Lite inference, image preprocessing, label mapping and heuristic ranking.
package com.example.myapplication

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Log
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Represents a label and original model score.
data class FoodPrediction(
    val name: String,
    val confidence: Float
)

// Load the model and prepare the interpreter on demand.
class FoodClassifier(private val context: Context) {

    // Validate the input tensor, encode RGB pixels, run inference and decode predictions.
    fun classify(uri: Uri): List<FoodPrediction> {
        val modelBytes = context.assets.open("food_model.tflite").use {
            it.readBytes()
        }

        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size)
            .order(ByteOrder.nativeOrder())
        modelBuffer.put(modelBytes)
        modelBuffer.rewind()

        val interpreter = Interpreter(modelBuffer)

        try {
            val inputTensor = interpreter.getInputTensor(0)
            val shape = inputTensor.shape()

            require(
                shape.size == 4 &&
                        shape[0] == 1 &&
                        shape[1] > 0 &&
                        shape[2] > 0 &&
                        shape[3] == 3 &&
                        inputTensor.dataType() == DataType.UINT8
            ) {
                "Expected UINT8 RGB input, but found: " +
                        "${shape.contentToString()}, ${inputTensor.dataType()}"
            }

            val height = shape[1]
            val width = shape[2]
            val bitmap = loadOrientedCroppedBitmap(context, uri, width, height)

            val pixels = IntArray(width * height)
            try {
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            } finally {
                bitmap.recycle()
            }

            val inputBuffer = ByteBuffer.allocateDirect(inputTensor.numBytes())
                .order(ByteOrder.nativeOrder())

            for (pixel in pixels) {
                inputBuffer.put((pixel shr 16 and 0xFF).toByte())
                inputBuffer.put((pixel shr 8 and 0xFF).toByte())
                inputBuffer.put((pixel and 0xFF).toByte())
            }
            inputBuffer.rewind()

            val outputTensor = interpreter.getOutputTensor(0)
            val outputType = outputTensor.dataType()

            require(
                outputType == DataType.FLOAT32 ||
                        outputType == DataType.UINT8 ||
                        outputType == DataType.INT8
            ) {
                "Unsupported output type: $outputType"
            }

            val outputBuffer = ByteBuffer.allocateDirect(outputTensor.numBytes())
                .order(ByteOrder.nativeOrder())

            interpreter.run(inputBuffer, outputBuffer)
            outputBuffer.rewind()

            val scores = FloatArray(outputTensor.numElements())

            if (outputType == DataType.FLOAT32) {
                for (i in scores.indices) {
                    scores[i] = outputBuffer.getFloat()
                }
            } else {
                val params = outputTensor.quantizationParams()
                val scale = params.getScale()
                val zeroPoint = params.getZeroPoint()

                require(scale > 0f) {
                    "Output quantization scale is invalid: $scale"
                }

                for (i in scores.indices) {
                    val raw = outputBuffer.get().toInt()
                    val value = if (outputType == DataType.UINT8) {
                        raw and 0xFF
                    } else {
                        raw
                    }
                    scores[i] = (value - zeroPoint) * scale
                }
            }

            // Map numeric output indices to food names from the bundled CSV.
            val labels = context.assets.open("food_labels.csv")
                .bufferedReader()
                .useLines { lines ->
                    lines.mapNotNull { line ->
                        val parts = line.split(",", limit = 2)
                        val id = parts.firstOrNull()
                            ?.trim()
                            ?.removePrefix("\uFEFF")
                            ?.trim('"')
                            ?.toIntOrNull()
                        val name = parts.getOrNull(1)?.trim()?.trim('"')

                        if (id != null && !name.isNullOrBlank()) {
                            id to name
                        } else {
                            null
                        }
                    }.toMap()
                }

            require(labels.isNotEmpty()) {
                "No labels found. Expected CSV rows: id,food_name"
            }

            // Read the Idli score before taking the top five.
            logIdliResult(scores, labels)

            // Filter out background (0) and raw Knowledge Graph IDs ("/g/")
            val rawPredictions = scores.indices
                .filter { it != 0 && scores[it].isFinite() }
                .mapNotNull { i ->
                    val label = labels[i]
                    if (!label.isNullOrBlank() && !label.startsWith("/g/")) {
                        FoodPrediction(name = label, confidence = scores[i])
                    } else null
                }

            // List of keywords for Indian dishes
            val indianKeywords = listOf(
                "idli", "dosa", "samosa", "biryani", "paneer", "dal", "paratha",
                "vada", "pakora", "chole", "gulab", "rasgulla", "rajma", "khichdi",
                "kheer", "upma", "jalebi", "tikka", "roti", "curry", "halwa",
                "naan", "puri", "bhature", "rice", "sambar", "chutney", "bhaji"
            )

            // Format name nicely and prioritize Indian dishes
            val distinctPredictions = mutableListOf<FoodPrediction>()
            val seenNames = mutableSetOf<String>()

            // Apply the existing Indian-food ranking heuristic; scores are not recalibrated probabilities.
            val sortedPredictions = rawPredictions.sortedByDescending { pred ->
                val isIndian = indianKeywords.any { pred.name.contains(it, ignoreCase = true) }
                if (isIndian) pred.confidence * 1.5f else pred.confidence
            }

            for (pred in sortedPredictions) {
                val cleanName = pred.name.replace("_", " ")
                    .split(" ")
                    .joinToString(" ") { word -> word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() } }
                    .trim()

                if (cleanName.isNotBlank() && seenNames.add(cleanName.lowercase())) {
                    distinctPredictions.add(FoodPrediction(cleanName, pred.confidence))
                }
                if (distinctPredictions.size >= 8) break
            }

            return distinctPredictions
        } finally {
            interpreter.close()
        }
    }

    // Log Idli ranking for development diagnostics.
    private fun logIdliResult(scores: FloatArray, labels: Map<Int, String>) {
        val tag = "NutritionClassifier"
        val id = 327

        // Check that the label IDs cover the model's output indices.
        // This does not, by itself, prove that the class order is correct.
        if (labels.size != scores.size ||
            scores.indices.any { it !in labels } ||
            !labels[id].equals("Idli", ignoreCase = true) ||
            id !in scores.indices
        ) {
            Log.w(
                tag,
                "Cannot verify Idli rank: model outputs=${scores.size}, " +
                        "CSV labels=${labels.size}, label at 327=${labels[id]}."
            )
            return
        }

        val score = scores[id]
        if (!score.isFinite()) {
            Log.w(tag, "Idli (class 327): model returned a non-finite score.")
            return
        }

        // Include zero and negative scores for ranking. Exclude background.
        // Equal scores share the same rank.
        val foods = scores.indices.filter { it != 0 && scores[it].isFinite() }
        val rank = 1 + foods.count { scores[it] > score }
        val tied = foods.count { scores[it] == score }

        Log.i(
            tag,
            "Idli (class 327): score=$score, rank=$rank of ${foods.size}; " +
                    "classes sharing this score=$tied"
        )
    }

    // Decode and crop the input image to the tensor dimensions.
    private fun loadOrientedCroppedBitmap(context: Context, uri: Uri, targetWidth: Int, targetHeight: Int): Bitmap {
        val original = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: error("Cannot decode meal image")

        val rotation = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = android.media.ExifInterface(stream)
                when (exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }

        val rotated = if (rotation != 0f) {
            val matrix = android.graphics.Matrix().apply { postRotate(rotation) }
            val r = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
            if (r !== original) original.recycle()
            r
        } else {
            original
        }

        val size = minOf(rotated.width, rotated.height)
        val x = (rotated.width - size) / 2
        val y = (rotated.height - size) / 2
        val cropped = Bitmap.createBitmap(rotated, x, y, size, size)
        if (cropped !== rotated) rotated.recycle()

        val scaled = Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true)
        if (scaled !== cropped) cropped.recycle()

        return scaled
    }
}
// WhatsApp Health Assessment Assistant — historical snapshot. Local TFLite classifier: UINT8 RGB preprocessing, output decoding, CSV mapping and top-five ranking.
package com.example.myapplication

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Store the predicted label and model score, not a measured nutrition value.
data class FoodPrediction(
    val name: String,
    val confidence: Float
)

// Run the packaged TensorFlow Lite image classifier.
class FoodClassifier(private val context: Context) {

    // Decode the selected image, resize it and rank food predictions.
    fun classify(uri: Uri): List<FoodPrediction> {

        // Load the existing model asset into a native-order buffer.
        val modelBytes = context.assets
            .open("food_model.tflite")
            .use { it.readBytes() }

        val modelBuffer = ByteBuffer
            .allocateDirect(modelBytes.size)
            .order(ByteOrder.nativeOrder())

        modelBuffer.put(modelBytes)
        modelBuffer.rewind()

        val interpreter = Interpreter(modelBuffer)

        try {
            // Validate the model input contract (batch size one, RGB, UINT8).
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
                        shape.contentToString() +
                        ", ${inputTensor.dataType()}"
            }

            val height = shape[1]
            val width = shape[2]

            // Read the selected content URI and resize to the tensor dimensions.
            val bitmap = context.contentResolver
                .openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: error("Cannot read meal image")

            val pixels = IntArray(width * height)

            try {
                val resized = Bitmap.createScaledBitmap(
                    bitmap,
                    width,
                    height,
                    true
                )

                try {
                    resized.getPixels(
                        pixels,
                        0,
                        width,
                        0,
                        0,
                        width,
                        height
                    )
                } finally {
                    if (resized !== bitmap) {
                        resized.recycle()
                    }
                }
            } finally {
                bitmap.recycle()
            }

            // UINT8 uses one byte per colour channel.
            // Assumes this model accepts raw RGB values 0–255.
            val inputBuffer = ByteBuffer
                .allocateDirect(inputTensor.numBytes())
                .order(ByteOrder.nativeOrder())

            for (pixel in pixels) {
                inputBuffer.put(Color.red(pixel).toByte())
                inputBuffer.put(Color.green(pixel).toByte())
                inputBuffer.put(Color.blue(pixel).toByte())
            }

            inputBuffer.rewind()

            // Inspect output type and element count before reading predictions.
            val outputTensor = interpreter.getOutputTensor(0)
            val outputType = outputTensor.dataType()
            val count = outputTensor.numElements()

            require(
                outputType == DataType.FLOAT32 ||
                        outputType == DataType.UINT8 ||
                        outputType == DataType.INT8
            ) {
                "Unsupported output type: $outputType"
            }

            val outputBuffer = ByteBuffer
                .allocateDirect(outputTensor.numBytes())
                .order(ByteOrder.nativeOrder())

            // Execute inference using the prepared input and output buffers.
            interpreter.run(inputBuffer, outputBuffer)
            outputBuffer.rewind()

            val scores = FloatArray(count)

            if (outputType == DataType.FLOAT32) {
                for (index in scores.indices) {
                    scores[index] = outputBuffer.getFloat()
                }
            } else {
                // Convert quantised output scores using scale and zero point.
                val quantization = outputTensor.quantizationParams()
                val scale = quantization.getScale()
                val zeroPoint = quantization.getZeroPoint()

                require(scale > 0f) {
                    "Output quantization scale is invalid: $scale"
                }

                for (index in scores.indices) {
                    val value = if (outputType == DataType.UINT8) {
                        outputBuffer.get().toInt() and 0xFF
                    } else {
                        outputBuffer.get().toInt()
                    }

                    scores[index] = (value - zeroPoint) * scale
                }
            }

            // Expects CSV rows in the form: numeric_id,food_name
            // A header is skipped automatically because its ID is not numeric.
            // Read numeric class IDs and labels from the bundled CSV.
            val labels = context.assets
                .open("food_labels.csv")
                .bufferedReader()
                .useLines { lines ->
                    lines.mapNotNull { line ->
                        val parts = line.split(",", limit = 2)

                        val id = parts.firstOrNull()
                            ?.trim()
                            ?.removePrefix("\uFEFF")
                            ?.trim('"')
                            ?.toIntOrNull()

                        val name = parts.getOrNull(1)
                            ?.trim()
                            ?.trim('"')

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

            // Keep class 0 until we verify whether it is background.
            // Exclude class zero and invalid scores, then return the five highest candidates.
            return scores.indices
                .filter {
                    it != 0 &&
                            scores[it].isFinite() &&
                            scores[it] > 0f
                }
                .sortedByDescending { scores[it] }
                .take(5)
                .map { index ->
                    FoodPrediction(
                        name = labels[index] ?: "Class $index",
                        confidence = scores[index]
                    )
                }

        } finally {
            // Release the interpreter resources.
            interpreter.close()
        }
    }
}
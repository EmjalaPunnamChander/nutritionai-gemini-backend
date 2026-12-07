// WhatsApp Health Assessment Assistant — historical snapshot. Manual Telegram result sharing through the historical localhost HTTP bridge.
package com.example.myapplication

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Composable
// Display a manual sharing action for an already generated local Llama response.
fun SendMealToTelegram(
    food: String,
    portion: String,
    question: String,
    answer: String,
    enabled: Boolean
) {
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var status by remember(food, portion, question, answer) {
        mutableStateOf("")
    }

    Column {
        Button(
            enabled = enabled &&
                    !sending &&
                    food.isNotBlank() &&
                    portion.isNotBlank() &&
                    answer.isNotBlank(),
            onClick = {
                // Format the confirmed meal, portion, question and answer into a text report.
                val message = """
                    NutritionAI meal assessment

                    Food: $food
                    Portion and toppings: $portion
                    Question: $question

                    Llama answer:
                    $answer

                    AI-generated information based on your description.
                    Nutrition measurements are not provided.
                """.trimIndent()

                sending = true
                status = "Sending..."

                // Perform the network request on the IO dispatcher and update the UI status.
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            sendTelegramMessage(message)
                        }
                        status = "Sent! Check your Telegram bot."
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        status = "Sending failed: " +
                                (error.localizedMessage ?: "Unknown error")
                    } finally {
                        sending = false
                    }
                }
            }
        ) {
            Text(if (sending) "Sending..." else "Send to Telegram")
        }

        if (status.isNotBlank()) {
            Text(status)
        }
    }
}

// POST the formatted report to the historical localhost bridge; this is not the cloud webhook.
private fun sendTelegramMessage(message: String) {
    require(message.length <= 4000) {
        "Message is too long. Ask Llama for a shorter answer."
    }

    // The localhost endpoint requires the earlier bridge setup or forwarding to be available.
    val connection = URL("http://127.0.0.1:8765/send")
        .openConnection() as HttpURLConnection

    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 5000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty(
            "Content-Type",
            "application/json; charset=UTF-8"
        )

        // Encode the report as a UTF-8 JSON request.
        val body = JSONObject()
            .put("text", message)
            .toString()
            .toByteArray(Charsets.UTF_8)

        connection.setFixedLengthStreamingMode(body.size)

        connection.outputStream.use {
            it.write(body)
        }

        // Read the HTTP result and parse the bridge response.
        val code = connection.responseCode
        val stream = if (code in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }

        val response = stream?.bufferedReader()?.use {
            it.readText()
        }.orEmpty()

        val json = try {
            JSONObject(response)
        } catch (_: Exception) {
            throw IllegalStateException(
                "Unexpected response from Mac (HTTP $code)."
            )
        }

        check(
            code == 200 &&
                    json.optString("status") == "SENT TO TELEGRAM"
        ) {
            json.optString("error", "Mac returned HTTP $code")
        }
    } finally {
        // Close the connection in all cases.
        connection.disconnect()
    }
}
// FreshPlate AI: Earlier manual result sharing via the local Mac bridge; not the deployed cloud webhook.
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
// Build the manual sharing control and display delivery status.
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

// POST a formatted text assessment to the legacy localhost send endpoint.
private fun sendTelegramMessage(message: String) {
    require(message.length <= 4000) {
        "Message is too long. Ask Llama for a shorter answer."
    }

    val connection = URL("http://127.0.0.1:8765/send")
        .openConnection() as HttpURLConnection

    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 5000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Connection", "close")
        connection.setRequestProperty(
            "Content-Type",
            "application/json; charset=UTF-8"
        )

        val body = JSONObject()
            .put("text", message)
            .toString()
            .toByteArray(Charsets.UTF_8)

        connection.setFixedLengthStreamingMode(body.size)

        connection.outputStream.use {
            it.write(body)
        }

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
        connection.disconnect()
    }
}
// FreshPlate AI: Earlier Android worker: polls a localhost Mac bridge for Telegram jobs and sends replies.
package com.example.myapplication

import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
// Manage the legacy polling loop within the Compose lifecycle.
fun TelegramBotWorker(
    canStart: Boolean,
    onRunningChanged: (Boolean) -> Unit,
    generateAnswer: (String, String, String) -> String
) {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentGenerateAnswer by rememberUpdatedState(generateAnswer)
    val currentOnRunningChanged by rememberUpdatedState(onRunningChanged)

    var running by remember { mutableStateOf(false) }
    var stopRequested by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf("Telegram automatic processing is stopped.")
    }
    var pendingReplyId by remember { mutableStateOf<String?>(null) }
    var pendingReplyText by remember { mutableStateOf<String?>(null) }

    DisposableEffect(view, running) {
        val previousSetting = view.keepScreenOn
        if (running) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previousSetting }
    }

    Column {
        Button(
            enabled = if (running) !stopRequested else canStart,
            onClick = {
                if (running) {
                    stopRequested = true
                    status = "Stopping after the current operation..."
                } else {
                    running = true
                    stopRequested = false
                    currentOnRunningChanged(true)

                    scope.launch {
                        try {
                            // Poll for new jobs, retaining an unsent reply until delivery is confirmed.
                            while (isActive && !stopRequested) {
                                try {
                                    if (pendingReplyId == null) {
                                        status = "Waiting for a Telegram meal..."
                                        val response = withContext(Dispatchers.IO) {
                                            botBridgeRequest("/job")
                                        }
                                        val job = response.optJSONObject("job")
                                        if (job == null) {
                                            delay(2000)
                                            continue
                                        }

                                        val jobId = job.getString("id")
                                        val food = job.getString("food")
                                        val portion = job.getString("portion")
                                        val question = job.getString("question")
                                        status = "Photo received. Analysing on Android..."

                                        val reply = try {
                                            // Validate incoming photo size before decoding and caching.
                                            val encodedPhoto = job.getString("photo_base64")
                                            require(encodedPhoto.length <= 7_000_000) {
                                                "Photo is too large."
                                            }

                                            val photoFile = withContext(Dispatchers.IO) {
                                                val bytes = Base64.decode(encodedPhoto, Base64.DEFAULT)
                                                require(bytes.size <= 5 * 1024 * 1024) {
                                                    "Photo is too large."
                                                }
                                                val file = File.createTempFile(
                                                    "telegram_meal_", ".jpg", context.cacheDir
                                                )
                                                try {
                                                    file.writeBytes(bytes)
                                                    file
                                                } catch (error: Exception) {
                                                    file.delete()
                                                    throw error
                                                }
                                            }

                                            // Run the on-device classifier and delete the temporary photo afterwards.
                                            val predictions = try {
                                                withContext(Dispatchers.Default) {
                                                    FoodClassifier(context)
                                                        .classify(Uri.fromFile(photoFile))
                                                }
                                            } finally {
                                                photoFile.delete()
                                            }

                                            status = "Food classification finished. Running Llama..."
                                            // Call the supplied caption-based answer generator, separate from image classification.
                                            val answer = withContext(Dispatchers.Default) {
                                                currentGenerateAnswer(food, portion, question)
                                            }

                                            val predictionsText = predictions.take(3)
                                                .joinToString("\n") {
                                                    val score = String.format(
                                                        Locale.US, "%.3f", it.confidence
                                                    )
                                                    "${it.name}: $score"
                                                }
                                                .ifBlank { "No food predictions returned." }

                                            buildString {
                                                append("NutritionAI meal assessment\n\n")
                                                append("Photo classifier predictions:\n")
                                                append(predictionsText)
                                                append("\n\nThese are model scores, ")
                                                append("not nutrition measurements.\n\n")
                                                append("Food you entered: $food\n")
                                                append("Portion: $portion\n")
                                                append("Question: $question\n\n")
                                                append("Llama answer:\n")
                                                append(answer)
                                                append("\n\nLlama used your caption, ")
                                                append("not the photo. AI output may be inaccurate.")
                                            }
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            "Android could not analyse this meal: " +
                                                    (error.localizedMessage ?: "Unknown error") +
                                                    "\nPlease check the Android app and try again."
                                        } catch (error: LinkageError) {
                                            "Android could not load its AI library. " +
                                                    "Please check the Android app."
                                        }

                                        // Keep the result pending so delivery can be retried.
                                        pendingReplyId = jobId
                                        pendingReplyText = limitBotReply(reply)
                                    }

                                    status = "Sending the result to Telegram..."
                                    val payload = JSONObject()
                                        .put("id", pendingReplyId)
                                        .put("text", pendingReplyText)

                                    withContext(Dispatchers.IO) {
                                        val response = botBridgeRequest("/complete", payload)
                                        check(response.optString("status") == "SENT TO TELEGRAM") {
                                            "Mac did not confirm delivery."
                                        }
                                    }

                                    pendingReplyId = null
                                    pendingReplyText = null
                                    status = "Reply sent to Telegram."
                                    delay(2000)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    val message = error.localizedMessage ?: "Unknown error"
                                    val userFriendlyMsg = if (message.contains("unexpected end of stream") || message.contains("Connection refused")) {
                                        "Mac server is not running on port 8765"
                                    } else {
                                        message
                                    }
                                    status = "Bridge connection problem: $userFriendlyMsg. Retrying in 5 seconds."
                                    delay(5000)
                                }
                            }
                        } finally {
                            running = false
                            stopRequested = false
                            currentOnRunningChanged(false)
                            status = "Telegram automatic processing is stopped."
                        }
                    }
                }
            }
        ) {
            Text(
                when {
                    stopRequested -> "Stopping..."
                    running -> "Stop Telegram Bot"
                    else -> "Start Telegram Bot"
                }
            )
        }
        Text(status)
    }
}

// Keep the message within a safe Telegram text length.
private fun limitBotReply(text: String): String {
    if (text.length <= 3900) return text

    var end = 3800
    if (Character.isHighSurrogate(text[end - 1])) end--
    return text.substring(0, end) + "\n\n[Reply shortened to fit Telegram.]"
}

// Send HTTP requests to the earlier localhost bridge.
private fun botBridgeRequest(path: String, payload: JSONObject? = null): JSONObject {
    val connection = URL("http://127.0.0.1:8765$path")
        .openConnection() as HttpURLConnection

    try {
        connection.connectTimeout = 5000
        connection.readTimeout = 40000
        connection.setRequestProperty("Connection", "close")

        if (payload == null) {
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
        } else {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            val body = payload.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }

        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw IllegalStateException("Unexpected Mac response (HTTP $code).")
        }

        check(code in 200..299) {
            json.optString("error", "Mac returned HTTP $code")
        }
        return json
    } finally {
        connection.disconnect()
    }
}
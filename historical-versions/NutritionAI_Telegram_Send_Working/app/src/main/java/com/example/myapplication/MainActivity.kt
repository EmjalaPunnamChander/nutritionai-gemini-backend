// WhatsApp Health Assessment Assistant — historical snapshot. Historical Compose meal screen, local TFLite predictions, user confirmation and on-device ExecuTorch Llama responses; manual Telegram sharing.
package com.example.myapplication

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.pytorch.executorch.extension.llm.LlmCallback
import org.pytorch.executorch.extension.llm.LlmModule

// Launch the Android activity and install the Compose content.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    NutritionScreen()
                }
            }
        }
    }
}

@Composable
// Manage photo selection, candidate recognition, manual confirmation and local text generation.
fun NutritionScreen() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var question by rememberSaveable { mutableStateOf("") }
    var confirmedFood by rememberSaveable { mutableStateOf("") }
    var portionDescription by rememberSaveable { mutableStateOf("") }

    var result by remember {
        mutableStateOf("No meal assessed yet.")
    }

    var llamaAnswer by remember { mutableStateOf("") }
    var answerReady by remember { mutableStateOf(false) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }

    val isBusy = isAnalyzing || isGenerating

    // Select an image using the Android content picker and clear previous meal state.
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            photoUri = uri
            confirmedFood = ""
            portionDescription = ""
            llamaAnswer = ""
            answerReady = false
            result = "Photo selected successfully."
        }
    }

    // Decode a reduced-size image for display in the meal screen.
    val preview = remember(photoUri) {
        photoUri?.let { loadMealPreview(context, it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "NutritionAI",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )

        Text(
            text = "Smart Meal Assessment Assistant",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(28.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Upload Your Meal",
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = "Selected meal photograph",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                } else {
                    Text("No meal photograph selected")
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { photoPicker.launch("image/*") },
                    enabled = !isBusy
                ) {
                    Text("Choose Meal Photo")
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = question,
            onValueChange = {
                question = it
                llamaAnswer = ""
                answerReady = false
            },
            label = { Text("Ask about your meal") },
            placeholder = {
                Text("Describe this meal in two sentences.")
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isBusy,
            minLines = 2,
            maxLines = 4
        )

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                val selectedPhoto = photoUri

                if (selectedPhoto == null) {
                    result = "Please select a meal photo first."
                } else {
                    result = "Recognising your food..."
                    llamaAnswer = ""
                    answerReady = false
                    isAnalyzing = true

                    coroutineScope.launch {
                        try {
                            // Run TensorFlow Lite classification off the UI thread.
                            val predictions = withContext(
                                Dispatchers.Default
                            ) {
                                FoodClassifier(
                                    context.applicationContext
                                ).classify(selectedPhoto)
                            }

                            if (predictions.isEmpty()) {
                                result = "No food dishes recognised."
                            } else {
                                val foodList = predictions.joinToString("\n") {
                                    "${it.name}: ${it.confidence}"
                                }

                                result =
                                    "Possible food dishes:\n\n" +
                                            foodList +
                                            "\n\nPlease confirm the correct dish." +
                                            "\n\nThese are model scores, " +
                                            "not nutrition measurements."
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            result =
                                "Food recognition failed: " +
                                        (error.localizedMessage ?: "Unknown error")
                        } finally {
                            isAnalyzing = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isBusy
        ) {
            Text(
                if (isAnalyzing) {
                    "Analysing Meal..."
                } else {
                    "Analyse Meal"
                }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Assessment Status",
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(result)

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = confirmedFood,
                    onValueChange = {
                        confirmedFood = it
                        llamaAnswer = ""
                        answerReady = false
                    },
                    label = {
                        Text("Confirm or correct the food name")
                    },
                    placeholder = {
                        Text("For example: waffle or mixed fruit")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy,
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = portionDescription,
                    onValueChange = {
                        portionDescription = it
                        llamaAnswer = ""
                        answerReady = false
                    },
                    label = { Text("Portion and toppings") },
                    placeholder = {
                        Text("For example: 2 waffles, berries and syrup")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isBusy,
                    minLines = 2
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        val food = confirmedFood.trim()
                        val portion = portionDescription.trim()
                        val mealQuestion = question.trim()

                        answerReady = false

                        if (
                            food.isBlank() ||
                            portion.isBlank() ||
                            mealQuestion.isBlank()
                        ) {
                            llamaAnswer =
                                "Please enter the food name, portion " +
                                        "and your question."
                        } else if (
                            food.length > 80 ||
                            portion.length > 160 ||
                            mealQuestion.length > 160
                        ) {
                            llamaAnswer =
                                "Please use no more than 80 characters " +
                                        "for the food name and 160 characters " +
                                        "each for the portion and question."
                        } else {
                            isGenerating = true
                            llamaAnswer =
                                "Loading Llama and preparing your answer..."

                            coroutineScope.launch {
                                try {
                                    val generatedAnswer = withContext(
                                        Dispatchers.Default
                                    ) {
                                        generateMealAnswer(
                                            context.applicationContext,
                                            food,
                                            portion,
                                            mealQuestion
                                        )
                                    }

                                    llamaAnswer = generatedAnswer
                                    answerReady = true
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    llamaAnswer =
                                        "Llama failed: " +
                                                (error.localizedMessage
                                                    ?: "Unknown error")
                                } catch (error: LinkageError) {
                                    llamaAnswer =
                                        "ExecuTorch library could not load: " +
                                                error.message
                                } finally {
                                    isGenerating = false
                                }
                            }
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isGenerating) {
                            "Preparing answer..."
                        } else {
                            "Ask Llama"
                        }
                    )
                }

                if (isGenerating) {
                    Spacer(modifier = Modifier.height(12.dp))
                    CircularProgressIndicator()
                }

                if (llamaAnswer.isNotBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Llama answer",
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(llamaAnswer)
                }

                if (answerReady) {
                    Spacer(modifier = Modifier.height(16.dp))

                    // Expose manual Telegram sharing after the local answer has been prepared.
                    SendMealToTelegram(
                        food = confirmedFood.trim(),
                        portion = portionDescription.trim(),
                        question = question.trim(),
                        answer = llamaAnswer,
                        enabled = !isBusy
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text =
                "Food recognition prototype. " +
                        "Llama answers use your food description, not the photo. " +
                        "AI answers may be inaccurate; " +
                        "nutrition measurements are not provided.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// Decode a sampled preview to reduce display memory use.
private fun loadMealPreview(
    context: Context,
    uri: Uri
): ImageBitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }

        var sampleSize = 1

        while (
            bounds.outWidth / sampleSize > 1200 ||
            bounds.outHeight / sampleSize > 1200
        ) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }

        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                options
            )?.asImageBitmap()
        }
    } catch (error: Exception) {
        null
    }
}

// Generate a text-only response using the on-device ExecuTorch model.
private fun generateMealAnswer(
    context: Context,
    food: String,
    portion: String,
    question: String
): String {
    // The model is provisioned separately in the app private files directory, not bundled in this backup.
    val modelFile = File(
        context.filesDir,
        "models/llama32_1b_instruct.pte"
    )

    // Load the matching tokenizer from the same private model directory.
    val tokenizerFile = File(
        context.filesDir,
        "models/tokenizer.model"
    )

    check(modelFile.isFile && modelFile.canRead()) {
        "Model file missing: ${modelFile.absolutePath}"
    }

    check(tokenizerFile.isFile && tokenizerFile.canRead()) {
        "Tokenizer file missing: ${tokenizerFile.absolutePath}"
    }

    // Constrain the response to user-confirmed food, portion and question; no measured nutrition is claimed.
    val prompt =
        "<|begin_of_text|>" +
                "<|start_header_id|>system<|end_header_id|>\n\n" +
                "You are a meal information assistant. " +
                "Use only the user's food description; you cannot see the photo. " +
                "Answer briefly in plain English. " +
                "Do not invent calorie or nutrient measurements. " +
                "If exact nutrition is requested, explain that ingredient weights " +
                "and a reliable nutrition database are needed. " +
                "Do not diagnose or prescribe treatment." +
                "<|eot_id|>" +
                "<|start_header_id|>user<|end_header_id|>\n\n" +
                "Confirmed food: $food\n" +
                "Portion and toppings: $portion\n" +
                "Question: $question" +
                "<|eot_id|>" +
                "<|start_header_id|>assistant<|end_header_id|>\n\n"

    // Initialize the native LLM runtime using the model and tokenizer paths.
    val module = LlmModule(
        modelFile.absolutePath,
        tokenizerFile.absolutePath,
        0.0f
    )

    try {
        // Check the native model loading status before generating text.
        val loadCode = module.load()

        check(loadCode == 0) {
            "Model loading returned error code $loadCode"
        }

        val answer = StringBuilder()

        // Accumulate the text chunks returned by the LLM callback.
        val callback = object : LlmCallback {
            override fun onResult(result: String) {
                answer.append(result)
            }

            override fun onStats(stats: String) {
                // Optional generation statistics.
            }
        }

        // Generate up to the configured sequence length and check the native return code.
        val generationCode = module.generate(
            prompt,
            512,
            callback,
            false
        )

        check(generationCode == 0) {
            "Text generation returned error code $generationCode"
        }

        // Remove remaining chat special tokens before displaying the answer.
        val cleanedAnswer = answer.toString()
            .replace("<|eot_id|>", "")
            .replace("<|end_of_text|>", "")
            .trim()

        check(cleanedAnswer.isNotBlank()) {
            "Llama returned no text. Try a shorter question."
        }

        return cleanedAnswer
    } finally {
        // Release the native model resources even if generation fails.
        module.resetNative()
    }
}
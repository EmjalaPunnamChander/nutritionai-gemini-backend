// FreshPlate AI: Main Compose application: scanner, diary, insights, profile, local history and cloud meal analysis.
package com.example.myapplication

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// ---------- Theme (accent colour is user-selectable and drives the whole palette) ----------

// Centralise visual styling for the Compose screens.
private object Theme {
    var accent by mutableStateOf(Color(0xFF167A5A))
}

private val accents = listOf(
    "Forest" to Color(0xFF167A5A),
    "Ocean" to Color(0xFF1E6FD9),
    "Berry" to Color(0xFFC2326B),
    "Sunset" to Color(0xFFD9651F),
    "Violet" to Color(0xFF6A4CC9)
)

private val forest: Color get() = Theme.accent
private val deepForest: Color get() = lerp(Theme.accent, Color.Black, 0.45f)
private val mint: Color get() = lerp(Theme.accent, Color.White, 0.88f)
private val laser: Color get() = lerp(Theme.accent, Color.White, 0.6f)
private val bg: Color get() = lerp(Theme.accent, Color.White, 0.96f)
private val amber = Color(0xFFF2A93B)
private val coral = Color(0xFFE5694F)
private val waterBlue = Color(0xFF4FA3E0)
private val ink = Color(0xFF14231C)

private val mealTypes = listOf(
    "Breakfast" to "🌅",
    "Lunch" to "🍝",
    "Snack" to "🍎",
    "Dinner" to "🌙"
)

private fun typeEmoji(type: String) = mealTypes.firstOrNull { it.first == type }?.second ?: "🍽️"

private fun defaultMealType(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        h < 11 -> "Breakfast"
        h < 15 -> "Lunch"
        h < 18 -> "Snack"
        else -> "Dinner"
    }
}

// Android entry point; installs the application UI.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Theme.accent = accents[Store(this).accent.coerceIn(0, accents.lastIndex)].second
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = forest,
                    background = bg,
                    onBackground = ink
                )
            ) {
                AppRoot()
            }
        }
    }
}

// ---------- Data ----------

// Stores the backend response as display-ready fields.
private data class MealResult(
    val title: String,
    val foods: List<String>,
    val calories: String,
    val protein: String,
    val carbs: String,
    val fat: String,
    val advice: String,
    val uncertainty: String,
    val narration: String = ""
)

/** id doubles as the timestamp of the scan. */
// Pairs a meal result with diary metadata.
private data class HistoryItem(
    val id: Long,
    val thumb: Bitmap?,
    val meal: MealResult,
    val type: String,
    val fav: Boolean
) {
    val time: Long get() = id
}

// Holds observable scan state for loading, errors and results.
private class ScanState {
    var bitmap by mutableStateOf<Bitmap?>(null)
    var loading by mutableStateOf(false)
    var result by mutableStateOf<MealResult?>(null)
    var error by mutableStateOf<String?>(null)
    var autoReadPending by mutableStateOf(false)
    var savedId by mutableStateOf<Long?>(null)
    var mealType by mutableStateOf(defaultMealType())
}

private fun dayKey(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

private fun dayLabel(key: String): String {
    val now = Calendar.getInstance()
    if (key == dayKey(now.timeInMillis)) return "Today"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (key == dayKey(now.timeInMillis)) return "Yesterday"
    return try {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(key)
        SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(d!!)
    } catch (e: Exception) {
        key
    }
}

/** Reads a number from strings like "520 kcal" or "400-500 kcal" (ranges are averaged). */
private fun parseNum(s: String): Float? {
    val nums = Regex("""\d+(\.\d+)?""").findAll(s).mapNotNull { it.value.toFloatOrNull() }.toList()
    return when {
        nums.isEmpty() -> null
        nums.size >= 2 -> (nums[0] + nums[1]) / 2f
        else -> nums[0]
    }
}

private fun kcalOf(item: HistoryItem) = parseNum(item.meal.calories) ?: 0f

private fun itemsOnDay(history: List<HistoryItem>, key: String) =
    history.filter { dayKey(it.time) == key }

private fun computeStreak(history: List<HistoryItem>): Int {
    val days = history.map { dayKey(it.time) }.toSet()
    val cal = Calendar.getInstance()
    if (dayKey(cal.timeInMillis) !in days) cal.add(Calendar.DAY_OF_YEAR, -1)
    var n = 0
    while (dayKey(cal.timeInMillis) in days) {
        n++
        cal.add(Calendar.DAY_OF_YEAR, -1)
    }
    return n
}

/** Rough 0-100 score of how close the macro split is to 50% carbs / 25% protein / 25% fat. */
// Heuristic balance score for display, not a clinically validated metric.
private fun balanceScore(m: MealResult): Int? {
    val p = parseNum(m.protein) ?: return null
    val c = parseNum(m.carbs) ?: return null
    val f = parseNum(m.fat) ?: return null
    val kc = p * 4 + c * 4 + f * 9
    if (kc <= 0f) return null
    val dev = abs(p * 4 / kc - 0.25f) + abs(c * 4 / kc - 0.5f) + abs(f * 9 / kc - 0.25f)
    return (100 - dev * 100f).toInt().coerceIn(30, 98)
}

private fun scoreLabel(score: Int) = when {
    score >= 80 -> "Well balanced"
    score >= 60 -> "Decent balance"
    else -> "Room to improve"
}

private fun thumbOf(src: Bitmap): Bitmap {
    val scale = minOf(1f, 360f / maxOf(src.width, src.height))
    if (scale >= 1f) return src
    return Bitmap.createScaledBitmap(
        src,
        (src.width * scale).toInt().coerceAtLeast(1),
        (src.height * scale).toInt().coerceAtLeast(1),
        true
    )
}

// ---------- Local storage ----------

// Persist diary metadata and thumbnails locally.
private class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("nutritionai", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "thumbs").apply { mkdirs() }

    var goal: Int
        get() = p.getInt("goal", 2000)
        set(v) { p.edit().putInt("goal", v).apply() }

    var waterGoal: Int
        get() = p.getInt("waterGoal", 8)
        set(v) { p.edit().putInt("waterGoal", v).apply() }

    var accent: Int
        get() = p.getInt("accent", 0)
        set(v) { p.edit().putInt("accent", v).apply() }

    fun water(day: String) = p.getInt("water_$day", 0)
    fun setWater(day: String, v: Int) { p.edit().putInt("water_$day", v).apply() }

    fun saveThumb(id: Long, bmp: Bitmap) {
        try {
            File(dir, "$id.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 78, it) }
        } catch (e: Exception) { /* thumbnail is optional */ }
    }

    private fun thumb(id: Long): Bitmap? =
        File(dir, "$id.jpg").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    fun deleteThumb(id: Long) { File(dir, "$id.jpg").delete() }

    fun saveHistory(list: List<HistoryItem>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(JSONObject().apply {
                put("id", h.id)
                put("type", h.type)
                put("fav", h.fav)
                put("title", h.meal.title)
                put("foods", JSONArray(h.meal.foods))
                put("calories", h.meal.calories)
                put("protein", h.meal.protein)
                put("carbs", h.meal.carbs)
                put("fat", h.meal.fat)
                put("advice", h.meal.advice)
                put("uncertainty", h.meal.uncertainty)
            })
        }
        p.edit().putString("history", arr.toString()).apply()
    }

    fun loadHistory(): List<HistoryItem> {
        val raw = p.getString("history", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val fj = o.getJSONArray("foods")
                val id = o.getLong("id")
                HistoryItem(
                    id = id,
                    thumb = thumb(id),
                    meal = MealResult(
                        title = o.getString("title"),
                        foods = (0 until fj.length()).map { fj.getString(it) },
                        calories = o.getString("calories"),
                        protein = o.getString("protein"),
                        carbs = o.getString("carbs"),
                        fat = o.getString("fat"),
                        advice = o.getString("advice"),
                        uncertainty = o.getString("uncertainty")
                    ),
                    type = o.optString("type", "Lunch"),
                    fav = o.optBoolean("fav", false)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun clearMeals() {
        dir.listFiles()?.forEach { it.delete() }
        val e = p.edit()
        e.remove("history")
        p.all.keys.filter { it.startsWith("water_") }.forEach { e.remove(it) }
        e.apply()
    }
}

// ---------- App shell ----------

@Composable
// Coordinates navigation, state and persistence across screens.
private fun AppRoot() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { Store(ctx) }
    val scan = remember { ScanState() }

    val history = remember { mutableStateListOf<HistoryItem>().apply { addAll(store.loadHistory()) } }
    var goal by remember { mutableStateOf(store.goal) }
    var waterGoal by remember { mutableStateOf(store.waterGoal) }
    var accentIdx by remember { mutableStateOf(store.accent.coerceIn(0, accents.lastIndex)) }
    val today = dayKey(System.currentTimeMillis())
    var water by remember { mutableStateOf(store.water(today)) }
    var tab by remember { mutableStateOf(0) }

    fun addMeal(photo: Bitmap, meal: MealResult, type: String): Long {
        val id = System.currentTimeMillis()
        val thumb = thumbOf(photo)
        store.saveThumb(id, thumb)
        history.add(0, HistoryItem(id, thumb, meal, type, false))
        if (history.size > 200) {
            val old = history.removeAt(history.lastIndex)
            store.deleteThumb(old.id)
        }
        store.saveHistory(history)
        return id
    }

    fun toggleFav(id: Long) {
        val i = history.indexOfFirst { it.id == id }
        if (i >= 0) {
            history[i] = history[i].copy(fav = !history[i].fav)
            store.saveHistory(history)
        }
    }

    fun deleteMeal(id: Long) {
        history.removeAll { it.id == id }
        store.deleteThumb(id)
        store.saveHistory(history)
    }

    // Run network analysis off the UI thread and save successful results.
    fun startScan(photo: Bitmap) {
        scan.bitmap = photo
        scan.result = null
        scan.error = null
        scan.savedId = null
        scan.autoReadPending = false
        scan.loading = true
        val type = scan.mealType
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { analyzeMeal(photo) }
                scan.autoReadPending = true
                scan.result = r
                scan.savedId = addMeal(photo, r, type)
            } catch (e: Exception) {
                scan.error = e.message ?: "Unable to analyse photo."
            } finally {
                scan.loading = false
            }
        }
    }

    val todayCount = itemsOnDay(history, today).size

    Scaffold(
        containerColor = bg,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                val colors = NavigationBarItemDefaults.colors(indicatorColor = mint)
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Text("📷", fontSize = 20.sp) },
                    label = { Text("Scan") }, colors = colors
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = {
                        BadgedBox(badge = {
                            if (todayCount > 0) Badge { Text("$todayCount") }
                        }) { Text("📒", fontSize = 20.sp) }
                    },
                    label = { Text("Diary") }, colors = colors
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Text("📊", fontSize = 20.sp) },
                    label = { Text("Insights") }, colors = colors
                )
                NavigationBarItem(
                    selected = tab == 3, onClick = { tab = 3 },
                    icon = { Text("👤", fontSize = 20.sp) },
                    label = { Text("Profile") }, colors = colors
                )
            }
        }
    ) { inner ->
        Box(Modifier.padding(inner)) {
            Crossfade(targetState = tab, animationSpec = tween(250), label = "tab") { t ->
                when (t) {
                    0 -> ScannerScreen(
                        scan = scan,
                        history = history,
                        goal = goal,
                        onPhoto = { startScan(it) },
                        onFav = { toggleFav(it) }
                    )
                    1 -> DiaryScreen(
                        history = history,
                        goal = goal,
                        onFav = { toggleFav(it) },
                        onDelete = { deleteMeal(it) }
                    )
                    2 -> InsightsScreen(
                        history = history,
                        goal = goal,
                        water = water,
                        waterGoal = waterGoal,
                        onWater = { v ->
                            water = v.coerceIn(0, waterGoal)
                            store.setWater(today, water)
                        }
                    )
                    else -> ProfileScreen(
                        goal = goal,
                        waterGoal = waterGoal,
                        accentIdx = accentIdx,
                        mealCount = history.size,
                        onGoal = { goal = it; store.goal = it },
                        onWaterGoal = {
                            waterGoal = it
                            store.waterGoal = it
                            if (water > it) { water = it; store.setWater(today, it) }
                        },
                        onAccent = {
                            accentIdx = it
                            store.accent = it
                            Theme.accent = accents[it].second
                        },
                        onClear = {
                            history.clear()
                            store.clearMeals()
                            water = 0
                            scan.bitmap = null
                            scan.result = null
                            scan.savedId = null
                        }
                    )
                }
            }
        }
    }
}

// ---------- Scan screen ----------

@Composable
// Photo selection and scanner user interface.
private fun ScannerScreen(
    scan: ScanState,
    history: List<HistoryItem>,
    goal: Int,
    onPhoto: (Bitmap) -> Unit,
    onFav: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var galleryError by remember { mutableStateOf<String?>(null) }

    val gallery = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val photo = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)
                            ?.use { stream -> BitmapFactory.decodeStream(stream) }
                            ?: throw IllegalStateException("Could not read image")
                    }
                    galleryError = null
                    onPhoto(photo)
                } catch (e: Exception) {
                    galleryError = e.message ?: "Could not read image"
                }
            }
        }
    }

    val camera = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { photo ->
        if (photo != null) onPhoto(photo)
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    val streak = computeStreak(history)
    val todayKcal = itemsOnDay(history, dayKey(System.currentTimeMillis())).sumOf { kcalOf(it).toInt() }
    val left = goal - todayKcal
    val errorText = scan.error ?: galleryError

    Page(
        title = "🥗 NutritionAI",
        subtitle = "$greeting. What are we eating?",
        trailing = { StreakChip(streak) }
    ) {
        // Today progress
        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Today", fontWeight = FontWeight.Bold, color = ink)
                Text("$todayKcal / $goal kcal", fontWeight = FontWeight.SemiBold, color = deepForest)
            }
            ProgressBar(todayKcal / goal.toFloat(), if (left < 0) coral else forest, 10.dp)
            Text(
                if (left >= 0) "$left kcal left today" else "${-left} kcal over your goal",
                fontSize = 12.sp,
                color = Color.Gray
            )
        }

        // Meal type selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Logging as", fontWeight = FontWeight.SemiBold, color = ink)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                mealTypes.forEach { (name, emoji) ->
                    ChoiceChip("$emoji $name", scan.mealType == name) { scan.mealType = name }
                }
            }
        }

        // Viewfinder / photo card
        Panel {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(mint),
                contentAlignment = Alignment.Center
            ) {
                val photo = scan.bitmap
                if (photo != null) {
                    Image(
                        bitmap = photo.asImageBitmap(),
                        contentDescription = "Meal photo",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = scan.loading,
                        enter = fadeIn(tween(300)),
                        exit = fadeOut(tween(400))
                    ) { ScanOverlay() }
                } else {
                    ViewfinderPlaceholder()
                }
            }

            AnimatedVisibility(visible = scan.loading) { ScanStatus() }

            PressButton(
                text = "📷  Take photo",
                onClick = { camera.launch(null) },
                enabled = !scan.loading,
                filled = true,
                modifier = Modifier.fillMaxWidth()
            )
            PressButton(
                text = "🖼️  Choose from gallery",
                onClick = { gallery.launch("image/*") },
                enabled = !scan.loading,
                filled = false,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Error
        AnimatedVisibility(
            visible = errorText != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut()
        ) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFFDECE8)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Scan failed", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    Text(errorText.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Check your internet connection, then try again. The server can take up to a minute to wake up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                    scan.bitmap?.let { b ->
                        TextButton(onClick = { onPhoto(b) }) { Text("Retry scan") }
                    }
                }
            }
        }

        // Result
        scan.result?.let { meal ->
            val id = scan.savedId
            val fav = id?.let { sid -> history.firstOrNull { it.id == sid }?.fav } ?: false
            ResultCard(
                meal = meal,
                autoRead = scan.autoReadPending,
                onAutoRead = { scan.autoReadPending = false },
                type = history.firstOrNull { it.id == id }?.type ?: scan.mealType,
                goal = goal,
                fav = fav,
                onFav = { if (id != null) onFav(id) },
                onShare = {
                    val message = """
                        ${meal.title}
                        Foods: ${meal.foods.joinToString(", ")}
                        Calories: ${meal.calories}
                        Protein: ${meal.protein}
                        Carbs: ${meal.carbs}
                        Fat: ${meal.fat}

                        ${meal.advice}

                        ${meal.uncertainty}
                    """.trimIndent()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share meal result"))
                }
            )
        }

        // Tips
        AnimatedVisibility(visible = scan.result == null && !scan.loading) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tips for accurate scans", fontWeight = FontWeight.SemiBold, color = ink)
                val tips = listOf(
                    Triple("☀️", "Use good light", "Natural light shows colours and textures best."),
                    Triple("📐", "Shoot from above", "A top-down angle shows every item on the plate."),
                    Triple("🍽️", "Whole plate in frame", "Include sides, sauces and drinks."),
                    Triple("🥄", "Add a size cue", "A fork or your hand helps estimate portions.")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(tips) { (emoji, title, body) ->
                        Column(
                            modifier = Modifier
                                .width(210.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(mint)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(emoji, fontSize = 26.sp)
                            Text(title, fontWeight = FontWeight.Bold, color = deepForest)
                            Text(body, fontSize = 12.sp, color = ink)
                        }
                    }
                }
            }
        }

        Text(
            "AI estimates are approximate and cannot confirm ingredients, quantities, allergens or medical suitability from a photo.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
// Displays estimated meal nutrition, advice and uncertainty.
private fun ResultCard(
    meal: MealResult,
    autoRead: Boolean,
    onAutoRead: () -> Unit,
    type: String,
    goal: Int,
    fav: Boolean,
    onFav: () -> Unit,
    onShare: () -> Unit
) {
    val kcal = parseNum(meal.calories)
    val pctOfGoal = kcal?.let { (it / goal * 100).toInt() }
    val score = balanceScore(meal)

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color.White,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Reveal(0) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            meal.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = ink
                        )
                        Text(
                            buildString {
                                append("${typeEmoji(type)} $type")
                                if (pctOfGoal != null) append("  ·  $pctOfGoal% of your daily goal")
                            },
                            fontSize = 13.sp,
                            color = forest,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    HeartButton(fav, onFav)
                }
            }

            Reveal(120) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    meal.foods.forEachIndexed { i, food ->
                        Reveal(200 + i * 90) {
                            Text(
                                food,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(mint)
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                color = deepForest,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Reveal(350) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    CalorieRing(meal.calories, goal)
                    val p = parseNum(meal.protein)
                    val c = parseNum(meal.carbs)
                    val f = parseNum(meal.fat)
                    val total = ((p ?: 0f) + (c ?: 0f) + (f ?: 0f)).coerceAtLeast(1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        MacroBar("Protein", meal.protein, (p ?: 0f) / total, forest)
                        MacroBar("Carbs", meal.carbs, (c ?: 0f) / total, amber)
                        MacroBar("Fat", meal.fat, (f ?: 0f) / total, coral)
                    }
                }
            }

            if (score != null) {
                Reveal(480) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Balance score", fontWeight = FontWeight.Bold, color = ink)
                            Text(
                                "$score · ${scoreLabel(score)}",
                                fontWeight = FontWeight.SemiBold,
                                color = if (score >= 60) forest else coral
                            )
                        }
                        ProgressBar(score / 100f, if (score >= 60) forest else coral, 10.dp)
                    }
                }
            }

            Reveal(600) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(bg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("✨ AI assessment", fontWeight = FontWeight.Bold, color = deepForest)
                    Text(meal.advice, color = ink, lineHeight = 20.sp)
                }
            }

            Reveal(720) {
                Text(meal.uncertainty, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }

            Reveal(800) {
                Text(
                    "✓ Saved to your diary",
                    fontSize = 12.sp,
                    color = forest,
                    fontWeight = FontWeight.Medium
                )
            }

            MealVoiceControls(meal, autoRead, onAutoRead)
            PressButton("Share result", onShare, true, true, Modifier.fillMaxWidth())
        }
    }
}

// ---------- Diary ----------

@Composable
// Displays and filters saved meal history.
private fun DiaryScreen(
    history: List<HistoryItem>,
    goal: Int,
    onFav: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    var filter by remember { mutableStateOf("All") }
    var confirmDelete by remember { mutableStateOf<Long?>(null) }
    val todayKey = dayKey(System.currentTimeMillis())
    val todayItems = itemsOnDay(history, todayKey)
    val todayKcal = todayItems.sumOf { kcalOf(it).toInt() }

    val filtered = history.filter {
        when (filter) {
            "All" -> true
            "Favourites" -> it.fav
            else -> it.type == filter
        }
    }
    val groups = filtered.groupBy { dayKey(it.time) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Header(
                "Diary",
                if (todayItems.isEmpty()) "Nothing logged today"
                else "${todayItems.size} meal${if (todayItems.size > 1) "s" else ""} today · $todayKcal kcal"
            )
        }
        item {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChoiceChip("All", filter == "All") { filter = "All" }
                mealTypes.forEach { (n, e) -> ChoiceChip("$e $n", filter == n) { filter = n } }
                ChoiceChip("❤️ Favourites", filter == "Favourites") { filter = "Favourites" }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("🍽️", fontSize = 48.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (history.isEmpty()) "Scan a meal to start your diary" else "No meals match this filter",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Meals are saved on this device.", color = Color.Gray, fontSize = 13.sp)
                }
            }
        }

        groups.forEach { (key, list) ->
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(dayLabel(key), fontWeight = FontWeight.Bold, color = deepForest)
                    Text(
                        "${list.sumOf { kcalOf(it).toInt() }} kcal",
                        color = Color.Gray,
                        fontSize = 13.sp
                    )
                }
            }
            items(list, key = { it.id }) { item ->
                DiaryRow(
                    item = item,
                    onFav = { onFav(item.id) },
                    onDelete = { confirmDelete = item.id },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }
    }

    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this meal?") },
            text = { Text("It will be removed from your diary and insights.") },
            confirmButton = {
                TextButton(onClick = { onDelete(id); confirmDelete = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DiaryRow(
    item: HistoryItem,
    onFav: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember(item.id) { mutableStateOf(false) }
    val timeText = remember(item.id) { SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(item.time)) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(tween(300))
                .clickable { open = !open }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val t = item.thumb
                if (t != null) {
                    Image(
                        bitmap = t.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(mint),
                        contentAlignment = Alignment.Center
                    ) { Text(typeEmoji(item.type), fontSize = 28.sp) }
                }
                Column(Modifier.weight(1f)) {
                    Text(item.meal.title, fontWeight = FontWeight.Bold, maxLines = 1, color = ink)
                    Text(
                        item.meal.foods.joinToString(", "),
                        fontSize = 12.sp, color = Color.Gray, maxLines = 1
                    )
                    Text(
                        "${typeEmoji(item.type)} ${item.type} · $timeText · ${item.meal.calories}",
                        fontSize = 12.sp, color = forest, fontWeight = FontWeight.Medium, maxLines = 1
                    )
                }
                HeartButton(item.fav, onFav)
            }

            if (open) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniStat("Protein", item.meal.protein, forest)
                    MiniStat("Carbs", item.meal.carbs, amber)
                    MiniStat("Fat", item.meal.fat, coral)
                }
                Text(item.meal.advice, fontSize = 13.sp, color = ink, lineHeight = 19.sp)
                TextButton(onClick = onDelete) { Text("Delete meal", color = coral) }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, color = color, fontSize = 14.sp)
        Text(label, fontSize = 11.sp, color = Color.Gray)
    }
}

// ---------- Insights ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
// Summarises diary-derived nutrition and water intake.
private fun InsightsScreen(
    history: List<HistoryItem>,
    goal: Int,
    water: Int,
    waterGoal: Int,
    onWater: (Int) -> Unit
) {
    // Last 7 days, oldest first
    val dayKeys = (6 downTo 0).map { back ->
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -back) }
    }
    val totals = dayKeys.map { c ->
        itemsOnDay(history, dayKey(c.timeInMillis)).sumOf { kcalOf(it).toInt() }.toFloat()
    }
    val labels = dayKeys.map { SimpleDateFormat("EEE", Locale.getDefault()).format(it.time).take(1) }
    val activeDays = totals.count { it > 0 }
    val avg = if (activeDays > 0) (totals.sum() / activeDays).toInt() else 0
    val weekMeals = dayKeys.sumOf { c -> itemsOnDay(history, dayKey(c.timeInMillis)).size }
    val streak = computeStreak(history)

    val todayItems = itemsOnDay(history, dayKey(System.currentTimeMillis()))
    val p = todayItems.sumOf { (parseNum(it.meal.protein) ?: 0f).toDouble() }.toFloat()
    val c = todayItems.sumOf { (parseNum(it.meal.carbs) ?: 0f).toDouble() }.toFloat()
    val f = todayItems.sumOf { (parseNum(it.meal.fat) ?: 0f).toDouble() }.toFloat()

    Page(title = "Insights", subtitle = "Your last 7 days at a glance") {
        // Stat tiles
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("🔥", "$streak", "day streak", Modifier.weight(1f))
            StatTile("📈", "$avg", "avg kcal/day", Modifier.weight(1f))
            StatTile("🍽️", "$weekMeals", "meals", Modifier.weight(1f))
        }

        // Weekly chart
        Panel {
            Text("Calories this week", fontWeight = FontWeight.Bold, color = ink)
            WeekChart(totals, labels, goal)
            Text("Dashed line is your $goal kcal goal.", fontSize = 12.sp, color = Color.Gray)
        }

        // Macro split today
        Panel {
            Text("Today's macro split", fontWeight = FontWeight.Bold, color = ink)
            if (p + c + f <= 0f) {
                Text("Scan a meal to see your split.", color = Color.Gray, fontSize = 13.sp)
            } else {
                SplitBar(listOf(p, c, f), listOf(forest, amber, coral))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniStat("Protein", "${p.toInt()} g", forest)
                    MiniStat("Carbs", "${c.toInt()} g", amber)
                    MiniStat("Fat", "${f.toInt()} g", coral)
                }
            }
        }

        // Water
        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("💧 Hydration", fontWeight = FontWeight.Bold, color = ink)
                    Text("$water of $waterGoal glasses", fontSize = 13.sp, color = Color.Gray)
                }
                RoundIconButton("−") { onWater(water - 1) }
                Spacer(Modifier.width(8.dp))
                RoundIconButton("+") { onWater(water + 1) }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(waterGoal) { i ->
                    Glass(filled = i < water) { onWater(if (i + 1 == water) i else i + 1) }
                }
            }
            AnimatedVisibility(visible = water >= waterGoal && waterGoal > 0) {
                Text("🎉 Hydration goal reached!", color = waterBlue, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StatTile(emoji: String, value: String, label: String, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(emoji, fontSize = 22.sp)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = ink)
            Text(label, fontSize = 11.sp, color = Color.Gray)
        }
    }
}

@Composable
// Visualises daily recorded calorie totals.
private fun WeekChart(values: List<Float>, labels: List<String>, goal: Int) {
    val started = rememberStarted()
    val anim = values.mapIndexed { i, v ->
        animateFloatAsState(
            targetValue = if (started) v else 0f,
            animationSpec = tween(900, delayMillis = i * 80, easing = FastOutSlowInEasing),
            label = "bar$i"
        ).value
    }
    val maxV = maxOf(goal * 1.15f, values.maxOrNull() ?: 0f, 1f)
    val strong = forest
    val soft = forest.copy(alpha = 0.35f)

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val slot = size.width / values.size
            val barW = slot * 0.5f
            anim.forEachIndexed { i, v ->
                val h = (v / maxV * size.height).coerceAtLeast(0f)
                drawRoundRect(
                    color = if (i == values.lastIndex) strong else soft,
                    topLeft = Offset(i * slot + (slot - barW) / 2, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(8.dp.toPx())
                )
            }
            val gy = size.height - goal / maxV * size.height
            drawLine(
                color = amber,
                start = Offset(0f, gy),
                end = Offset(size.width, gy),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            values.forEachIndexed { i, v ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        labels[i], fontSize = 12.sp,
                        fontWeight = if (i == values.lastIndex) FontWeight.Bold else FontWeight.Normal,
                        color = ink
                    )
                    Text(if (v > 0) "${v.toInt()}" else "–", fontSize = 10.sp, color = Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun SplitBar(parts: List<Float>, colors: List<Color>) {
    val started = rememberStarted()
    val total = parts.sum().coerceAtLeast(1f)
    val weights = parts.mapIndexed { i, v ->
        animateFloatAsState(
            targetValue = if (started) (v / total).coerceAtLeast(0.001f) else 0.001f,
            animationSpec = tween(1000, easing = FastOutSlowInEasing),
            label = "split$i"
        ).value
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(50))
    ) {
        weights.forEachIndexed { i, w ->
            Box(
                modifier = Modifier
                    .weight(w)
                    .fillMaxHeight()
                    .background(colors[i])
            )
        }
    }
}

@Composable
private fun Glass(filled: Boolean, onClick: () -> Unit) {
    val level by animateFloatAsState(
        targetValue = if (filled) 1f else 0f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
        label = "glass"
    )
    Canvas(
        Modifier
            .size(34.dp, 46.dp)
            .clickable(onClick = onClick)
    ) {
        val r = CornerRadius(8.dp.toPx())
        val h = size.height * 0.9f * level.coerceIn(0f, 1f)
        drawRoundRect(waterBlue.copy(alpha = 0.12f), cornerRadius = r)
        drawRoundRect(
            waterBlue,
            topLeft = Offset(0f, size.height - h),
            size = Size(size.width, h),
            cornerRadius = r
        )
        drawRoundRect(waterBlue, cornerRadius = r, style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun RoundIconButton(symbol: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(mint)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(symbol, fontSize = 20.sp, color = deepForest, fontWeight = FontWeight.Bold) }
}

// ---------- Profile ----------

@Composable
// Displays preferences and personal controls.
private fun ProfileScreen(
    goal: Int,
    waterGoal: Int,
    accentIdx: Int,
    mealCount: Int,
    onGoal: (Int) -> Unit,
    onWaterGoal: (Int) -> Unit,
    onAccent: (Int) -> Unit,
    onClear: () -> Unit
) {
    var g by remember(goal) { mutableStateOf(goal.toFloat()) }
    var confirmClear by remember { mutableStateOf(false) }

    Page(title = "Profile", subtitle = "Goals and appearance") {
        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Daily calorie goal", fontWeight = FontWeight.Bold, color = ink)
                Text("${g.toInt()} kcal", fontWeight = FontWeight.Bold, color = forest, fontSize = 18.sp)
            }
            Slider(
                value = g,
                onValueChange = { g = (it / 50f).toInt() * 50f },
                onValueChangeFinished = { onGoal(g.toInt()) },
                valueRange = 1200f..3500f
            )
            Text("Quick presets", fontSize = 12.sp, color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Lose" to 1600, "Maintain" to 2000, "Gain" to 2500).forEach { (n, v) ->
                    ChoiceChip(n, goal == v) { g = v.toFloat(); onGoal(v) }
                }
            }
        }

        Panel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("💧 Water goal", fontWeight = FontWeight.Bold, color = ink)
                    Text("$waterGoal glasses a day", fontSize = 13.sp, color = Color.Gray)
                }
                RoundIconButton("−") { onWaterGoal((waterGoal - 1).coerceAtLeast(4)) }
                Spacer(Modifier.width(8.dp))
                RoundIconButton("+") { onWaterGoal((waterGoal + 1).coerceAtMost(14)) }
            }
        }

        Panel {
            Text("Theme colour", fontWeight = FontWeight.Bold, color = ink)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                accents.forEachIndexed { i, (_, col) ->
                    val selected = i == accentIdx
                    val s by animateFloatAsState(
                        if (selected) 1.15f else 1f,
                        spring(Spring.DampingRatioMediumBouncy),
                        label = "accent"
                    )
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .scale(s)
                            .border(3.dp, if (selected) ink else Color.Transparent, CircleShape)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(col)
                            .clickable { onAccent(i) }
                    )
                }
            }
            Text(accents[accentIdx].first, fontSize = 12.sp, color = Color.Gray)
        }

        Panel {
            Text("Your data", fontWeight = FontWeight.Bold, color = ink)
            Text(
                "$mealCount meal${if (mealCount == 1) "" else "s"} saved on this device. Photos are only sent to the analysis server when you scan.",
                fontSize = 13.sp, color = Color.Gray
            )
            OutlinedButton(
                onClick = { confirmClear = true },
                enabled = mealCount > 0,
                shape = RoundedCornerShape(14.dp)
            ) { Text("Clear all meals", color = coral) }
        }

        Text(
            "NutritionAI gives general estimates, not medical or dietary advice.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all meals?") },
            text = { Text("This deletes every saved meal and water log from this device.") },
            confirmButton = {
                TextButton(onClick = { onClear(); confirmClear = false }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

// ---------- Shared layout ----------

@Composable
private fun Header(title: String, subtitle: String, trailing: @Composable () -> Unit = {}) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(Brush.verticalGradient(listOf(deepForest, forest)))
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(subtitle, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
            }
            trailing()
        }
    }
}

@Composable
private fun Page(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Header(title, subtitle, trailing)
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content
        )
    }
}

// FIX: content is a plain () -> Unit (no ColumnScope receiver), so it no longer
// creates a second implicit ColumnScope that clashes with Page's ColumnScope.
@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun StreakChip(days: Int) {
    val t = rememberInfiniteTransition(label = "streak")
    val s by t.animateFloat(
        initialValue = 1f,
        targetValue = if (days > 0) 1.1f else 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "streakScale"
    )
    Text(
        "🔥 $days",
        modifier = Modifier
            .scale(s)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = Color.White,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val bgc by animateColorAsState(if (selected) forest else mint, tween(250), label = "chip")
    val fg by animateColorAsState(if (selected) Color.White else deepForest, tween(250), label = "chipFg")
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bgc)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        color = fg,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun HeartButton(on: Boolean, onClick: () -> Unit) {
    val s by animateFloatAsState(
        targetValue = if (on) 1.2f else 1f,
        animationSpec = spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMedium),
        label = "heart"
    )
    Text(
        if (on) "❤️" else "🤍",
        fontSize = 22.sp,
        modifier = Modifier
            .scale(s)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(6.dp)
    )
}

@Composable
private fun ProgressBar(fraction: Float, color: Color, height: Dp = 8.dp) {
    val started = rememberStarted()
    val f by animateFloatAsState(
        targetValue = if (started) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(1000, easing = FastOutSlowInEasing),
        label = "bar"
    )
    val barColor by animateColorAsState(color, tween(400), label = "barColor")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFFE9EFEA))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .clip(RoundedCornerShape(50))
                .background(barColor)
        )
    }
}

// ---------- Nutrition visuals ----------

@Composable
private fun CalorieRing(raw: String, goal: Int) {
    val kcal = parseNum(raw)
    val started = rememberStarted()
    val progress by animateFloatAsState(
        targetValue = if (started) ((kcal ?: 0f) / goal).coerceIn(0f, 1f) else 0f,
        animationSpec = tween(1300, easing = FastOutSlowInEasing),
        label = "ring"
    )
    val shown by animateFloatAsState(
        targetValue = if (started) (kcal ?: 0f) else 0f,
        animationSpec = tween(1300, easing = FastOutSlowInEasing),
        label = "kcal"
    )
    val track = mint
    val c1 = laser
    val c2 = forest
    val c3 = deepForest

    Box(modifier = Modifier.size(128.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 13.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(
                color = track, startAngle = 0f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(c1, c2, c3)),
                startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (kcal != null) {
                Text("${shown.toInt()}", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = ink)
                Text("kcal", fontSize = 12.sp, color = Color.Gray)
            } else {
                Text(raw, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun MacroBar(label: String, raw: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 13.sp, color = ink)
            Text(raw, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink)
        }
        ProgressBar(fraction, color, 8.dp)
    }
}

// ---------- Scan visuals ----------

@Composable
private fun ViewfinderPlaceholder() {
    val t = rememberInfiniteTransition(label = "idle")
    val pulse by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val bob by t.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob"
    )
    val accent = forest

    Canvas(Modifier.fillMaxSize()) {
        drawBrackets(accent.copy(alpha = pulse), inset = 22.dp.toPx(), len = 34.dp.toPx(), w = 4.dp.toPx())
        drawRoundRect(
            color = accent.copy(alpha = 0.25f),
            topLeft = Offset(14.dp.toPx(), 14.dp.toPx()),
            size = Size(size.width - 28.dp.toPx(), size.height - 28.dp.toPx()),
            cornerRadius = CornerRadius(16.dp.toPx()),
            style = Stroke(
                width = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f))
            )
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🍽️", fontSize = 44.sp, modifier = Modifier.scale(bob))
        Spacer(Modifier.height(8.dp))
        Text("Point at your meal", color = deepForest, fontWeight = FontWeight.SemiBold)
        Text("Everything is detected from the photo", color = forest, fontSize = 12.sp)
    }
}

@Composable
private fun ScanOverlay() {
    val t = rememberInfiniteTransition(label = "scan")
    val y by t.animateFloat(
        initialValue = 0.02f,
        targetValue = 0.98f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "laser"
    )
    val glow by t.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "glow"
    )
    val beam = laser

    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0x55062A1F))
        val ly = size.height * y
        val trail = 110.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, beam.copy(alpha = 0.35f * glow)),
                startY = ly - trail,
                endY = ly
            ),
            topLeft = Offset(0f, ly - trail),
            size = Size(size.width, trail)
        )
        drawLine(beam, Offset(0f, ly), Offset(size.width, ly), strokeWidth = 3.dp.toPx())
        drawBrackets(beam, inset = 16.dp.toPx(), len = 30.dp.toPx(), w = 4.dp.toPx())
    }
}

private fun DrawScope.drawBrackets(color: Color, inset: Float, len: Float, w: Float) {
    val l = inset
    val t = inset
    val r = size.width - inset
    val b = size.height - inset
    fun line(from: Offset, to: Offset) = drawLine(color, from, to, w, StrokeCap.Round)
    line(Offset(l, t), Offset(l + len, t)); line(Offset(l, t), Offset(l, t + len))
    line(Offset(r, t), Offset(r - len, t)); line(Offset(r, t), Offset(r, t + len))
    line(Offset(l, b), Offset(l + len, b)); line(Offset(l, b), Offset(l, b - len))
    line(Offset(r, b), Offset(r - len, b)); line(Offset(r, b), Offset(r, b - len))
}

@Composable
private fun ScanStatus() {
    val steps = remember {
        listOf(
            "Identifying foods…",
            "Estimating portions…",
            "Calculating nutrition…",
            "Writing your assessment…"
        )
    }
    var i by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1700)
            i = (i + 1) % steps.size
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp)
        Spacer(Modifier.width(10.dp))
        AnimatedContent(
            targetState = i,
            transitionSpec = {
                (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
            },
            label = "status"
        ) { idx ->
            Text(steps[idx], color = deepForest, fontWeight = FontWeight.Medium)
        }
    }
}

// ---------- Animation helpers ----------

@Composable
private fun rememberStarted(): Boolean {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(350)
        started = true
    }
    return started
}

@Composable
private fun Reveal(delayMs: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        shown = true
    }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(420)) +
                slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 4 } +
                expandVertically(tween(420))
    ) { content() }
}

@Composable
private fun PressButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    filled: Boolean,
    modifier: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    val m = modifier
        .height(54.dp)
        .graphicsLayer { scaleX = scale; scaleY = scale }

    if (filled) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = m,
            shape = RoundedCornerShape(16.dp),
            interactionSource = source
        ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = m,
            shape = RoundedCornerShape(16.dp),
            interactionSource = source
        ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
    }
}

// ---------- Networking (unchanged) ----------

// Resize/compress the image, POST JPEG to the cloud endpoint and parse JSON; estimates are not measurements.
private fun analyzeMeal(bitmap: Bitmap): MealResult {
    val maxSide = 1024
    val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))

    val small = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else {
        bitmap
    }

    val bytes = ByteArrayOutputStream().use { out ->
        small.compress(Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    }

    if (small !== bitmap) small.recycle()

    require(bytes.size <= 4_000_000) {
        "Image is too large"
    }

    val url = URL("https://nutritionai-gemini-backend.onrender.com/analyze")
    val connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 90000
        doOutput = true
        setRequestProperty("Content-Type", "image/jpeg")
    }

    try {
        connection.outputStream.use { stream ->
            stream.write(bytes)
        }

        val code = connection.responseCode
        val responseStream = if (code in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }
        val text = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()

        if (code !in 200..299) {
            throw IllegalStateException("Server HTTP $code: ${text.take(180)}")
        }

        val obj = JSONObject(text)
        val foodsJson = obj.getJSONArray("foods")
        val foods = (0 until foodsJson.length()).map { foodsJson.getString(it) }

        return MealResult(
            title = obj.getString("title"),
            foods = foods,
            calories = obj.getString("calories"),
            protein = obj.getString("protein"),
            carbs = obj.getString("carbs"),
            fat = obj.getString("fat"),
            advice = obj.getString("advice"),
            uncertainty = obj.getString("uncertainty"),
            narration = obj.optString("narration")
        )
    } finally {
        connection.disconnect()
    }
}

@Composable
// Text-to-speech controls for the estimated meal report.
private fun MealVoiceControls(meal: MealResult, autoRead: Boolean, onAutoRead: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    var error by remember(meal) { mutableStateOf<String?>(null) }

    DisposableEffect(context, meal) {
        val main = Handler(Looper.getMainLooper())
        var disposed = false
        val speech = TextToSpeech(context) { status ->
            main.post {
                if (!disposed) {
                    ready = status == TextToSpeech.SUCCESS
                    if (!ready) error = "Text to speech is unavailable on this device."
                }
            }
        }
        engine = speech
        onDispose {
            disposed = true
            ready = false
            engine = null
            speech.stop()
            speech.shutdown()
        }
    }

    val summary = meal.narration.replace("**", "").trim().ifBlank {
        buildString {
            append("${meal.title}. ")
            if (meal.foods.isNotEmpty()) {
                append("Foods detected: ${meal.foods.joinToString(", ")}. ")
            }
            append("Estimated nutrition. Calories: ${meal.calories}. ")
            append("Protein: ${meal.protein}. Carbohydrates: ${meal.carbs}. ")
            append("Fat: ${meal.fat}. ${meal.advice}. ${meal.uncertainty}")
        }
    }

    fun speakMeal() {
        val status = engine?.speak(
            summary.take(TextToSpeech.getMaxSpeechInputLength()),
            TextToSpeech.QUEUE_FLUSH,
            null,
            "meal-result"
        )
        error = if (status == TextToSpeech.SUCCESS) null else "Could not read the result aloud."
    }

    LaunchedEffect(ready, autoRead) {
        if (ready && autoRead) {
            speakMeal()
            onAutoRead()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (meal.narration.isNotBlank()) "Llama meal summary" else "Gemini meal summary",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        Button(
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                onAutoRead()
                engine?.stop()
            }
        ) { Text("Stop voice") }

        OutlinedButton(
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
            onClick = { speakMeal() }
        ) { Text("Read result aloud") }

        Text(summary, style = MaterialTheme.typography.bodyMedium)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

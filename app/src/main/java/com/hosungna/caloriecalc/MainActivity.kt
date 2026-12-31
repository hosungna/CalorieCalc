package com.hosungna.caloriecalc

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.LocaleList
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

private const val PREFS_NAME = "caloriecalc_prefs"
private const val KEY_SETTINGS = "settings_v1"
private const val KEY_ENTRIES = "entries_v1"

// ─────────────────────────────────────────────────────────────────────────────
// AdMob — real Calorie Calc banner unit (hosungna.cpa@gmail.com / pub-2947983745736162)
// ─────────────────────────────────────────────────────────────────────────────
// The matching app ID (ca-app-pub-2947983745736162~7185939880) is the
// com.google.android.gms.ads.APPLICATION_ID meta-data in AndroidManifest.xml.
const val ADMOB_BANNER_UNIT_ID: String = "ca-app-pub-2947983745736162/5803684802"

/** Host (Activity) context, kept outside the in-app localized context override. */
val LocalHostContext = staticCompositionLocalOf<Context> { error("Host context not provided") }

/**
 * Every visible label is read through this wrapper, built from a Context resolved for the
 * chosen in-app language (KO/EN) — never through Compose's stringResource resource cache.
 */
class LocalizedStrings(private val res: Resources) {
    fun get(id: Int, vararg args: Any): String =
        if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
}

val LocalStrings = staticCompositionLocalOf<LocalizedStrings> { error("Localized strings not provided") }

/** Composable shorthand: the string for the active in-app language (KO or EN). */
@Composable
@ReadOnlyComposable
fun str(id: Int, vararg args: Any): String = LocalStrings.current.get(id, *args)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        MobileAds.initialize(this) {}
        setContent { CalorieCalcApp() }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Root state + persistence + live KO/EN switch
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun CalorieCalcApp() {
    val hostContext = LocalContext.current
    val prefs = remember { hostContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var settings by remember { mutableStateOf(loadSettings(prefs, hostContext)) }
    var entries by remember { mutableStateOf(loadEntries(prefs)) }
    var selectedDate by rememberSaveable { mutableStateOf(Logic.todayKey()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var estimate by remember { mutableStateOf<Estimate?>(null) }
    var pendingPhoto by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var showCamera by rememberSaveable { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    var lastDeleted by remember { mutableStateOf<LogEntry?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val repo = remember { FoodRepository(hostContext) }

    fun persistSettings(s: AppSettings) {
        settings = s
        prefs.edit().putString(KEY_SETTINGS, Logic.settingsToJson(s)).apply()
    }

    fun persistEntries(list: List<LogEntry>) {
        entries = list
        prefs.edit().putString(KEY_ENTRIES, Logic.entriesToJson(list)).apply()
    }

    fun addEntry(e: LogEntry) {
        persistEntries(entries + e)
    }

    fun deleteEntry(e: LogEntry) {
        persistEntries(entries.filter { it.id != e.id })
        lastDeleted = e
    }

    fun undoDelete() {
        val d = lastDeleted
        if (d != null && entries.none { it.id == d.id }) persistEntries(entries + d)
        lastDeleted = null
    }

    // The removed-entry bar disappears on its own after 6 seconds.
    LaunchedEffect(lastDeleted) {
        if (lastDeleted != null) {
            delay(6000)
            lastDeleted = null
        }
    }

    suspend fun runOcr(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        val recognizer: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                try {
                    recognizer.close()
                } catch (_: Exception) {
                }
                if (cont.isActive) cont.resume(result.text)
            }
            .addOnFailureListener {
                try {
                    recognizer.close()
                } catch (_: Exception) {
                }
                if (cont.isActive) cont.resume("")
            }
    }

    fun analyzeBitmap(bitmap: Bitmap) {
        notice = null
        busy = true
        scope.launch {
            val id = "p" + System.currentTimeMillis()
            val path = withContext(Dispatchers.IO) { PhotoStore.save(hostContext, bitmap, id) }
            pendingPhoto = path
            val text = withContext(Dispatchers.Default) { runOcr(bitmap) }
            val parsed = OcrParser.parse(text)
            busy = false
            if (parsed.calories != null) {
                estimate = Estimate(
                    title = "",
                    serving = parsed.serving ?: "",
                    kcalLow = parsed.calories,
                    kcalMid = parsed.calories,
                    kcalHigh = parsed.calories,
                    protein = parsed.protein ?: 0.0,
                    carbs = parsed.carbs ?: 0.0,
                    fat = parsed.fat ?: 0.0,
                    source = "label",
                    photoPath = path
                )
            } else if (parsed.hasAnything || parsed.looksLikeLabel) {
                notice = Notice(R.string.label_no_calories)
            } else {
                notice = Notice(R.string.photo_no_match)
            }
        }
    }

    fun lookupBarcode(raw: String) {
        busy = true
        notice = Notice(R.string.barcode_looking_up)
        scope.launch {
            val res = withContext(Dispatchers.IO) { OpenFoodFacts.fetch(raw) }
            busy = false
            res.fold(
                onSuccess = { p ->
                    if (p != null) {
                        notice = null
                        val brandInName = p.brand.isNotBlank() && !p.name.lowercase(Locale.ROOT).contains(p.brand.lowercase(Locale.ROOT))
                        val title = (if (brandInName) p.brand + " " + p.name else p.name).trim().take(60)
                        estimate = Estimate(
                            title = title,
                            serving = p.serving,
                            kcalLow = p.kcalLow,
                            kcalMid = p.kcalMid,
                            kcalHigh = p.kcalHigh,
                            protein = p.protein,
                            carbs = p.carbs,
                            fat = p.fat,
                            source = "barcode",
                            photoPath = pendingPhoto
                        )
                    } else {
                        notice = Notice(R.string.barcode_not_found)
                    }
                },
                onFailure = { notice = Notice(R.string.barcode_offline) }
            )
        }
    }

    fun openLens() {
        val path = pendingPhoto
        try {
            if (path != null && File(path).exists()) {
                // A real photo exists: hand it to the system share sheet (user picks Lens or anything).
                val uri: Uri = PhotoStore.uriFor(hostContext, path)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                hostContext.startActivity(Intent.createChooser(send, null))
            } else {
                // No photo yet: just open Google Lens; nothing from this phone is sent.
                hostContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://lens.google.com/")))
            }
        } catch (_: Exception) {
        }
    }

    fun pickFood(item: FoodItem) {
        val lang = settings.lang
        // A photo that had no readable label/barcode rides along with the estimate the user picks.
        val attach = if (notice != null) pendingPhoto else null
        estimate = Estimate(
            title = item.name(lang),
            serving = item.serving(lang),
            kcalLow = item.kcalLow,
            kcalMid = item.kcalMid,
            kcalHigh = item.kcalHigh,
            protein = item.protein,
            carbs = item.carbs,
            fat = item.fat,
            source = "db",
            photoPath = attach
        )
    }

    fun addFromEstimate(est: Estimate, title: String, mult: Double) {
        val s = Logic.scale(est.kcalLow, est.kcalMid, est.kcalHigh, est.protein, est.carbs, est.fat, mult)
        val entry = LogEntry(
            id = "e" + System.currentTimeMillis() + "-" + (1000..9999).random(),
            dateKey = selectedDate,
            title = title,
            serving = est.serving,
            mult = Logic.clampMult(mult),
            kcalLow = s.low,
            kcalMid = s.mid,
            kcalHigh = s.high,
            protein = s.protein,
            carbs = s.carbs,
            fat = s.fat,
            source = est.source,
            photoPath = est.photoPath,
            createdAt = System.currentTimeMillis()
        )
        addEntry(entry)
        estimate = null
    }

    fun addCustomFood(name: String, serving: String, kcal: Int, p: Double, c: Double, f: Double) {
        val entry = LogEntry(
            id = "e" + System.currentTimeMillis() + "-" + (1000..9999).random(),
            dateKey = selectedDate,
            title = name.take(60),
            serving = serving.take(40),
            mult = 1.0,
            kcalLow = kcal,
            kcalMid = kcal,
            kcalHigh = kcal,
            protein = Logic.round1(p.coerceIn(0.0, 500.0)),
            carbs = Logic.round1(c.coerceIn(0.0, 500.0)),
            fat = Logic.round1(f.coerceIn(0.0, 500.0)),
            source = "custom",
            photoPath = null,
            createdAt = System.currentTimeMillis()
        )
        addEntry(entry)
        showCustomDialog = false
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            notice = null
            busy = true
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { PhotoStore.decodeUri(hostContext, uri, 1600) }
                if (bmp != null) {
                    analyzeBitmap(bmp)
                } else {
                    busy = false
                    notice = Notice(R.string.photo_no_match)
                }
            }
        }
    }

    val today = Logic.todayKey()
    val dayEntries = remember(entries, selectedDate) {
        entries.filter { it.dateKey == selectedDate }.sortedByDescending { it.createdAt }
    }
    val dayTotals = remember(dayEntries) { Logic.totals(dayEntries) }
    val results = remember(searchQuery, settings.lang, repo) { repo.search(searchQuery, settings.lang) }

    CompositionLocalProvider(LocalHostContext provides hostContext) {
        LocalizedContent(settings.lang) {
            CalorieTheme {
                if (showCamera) {
                    CameraScreen(
                        onClose = { showCamera = false },
                        onBarcode = { raw ->
                            showCamera = false
                            lookupBarcode(raw)
                        },
                        onPhoto = { bmp ->
                            showCamera = false
                            analyzeBitmap(bmp)
                        }
                    )
                } else {
                    HomeScreen(
                        lang = settings.lang,
                        goal = settings.goal,
                        totals = dayTotals,
                        entries = dayEntries,
                        dateKey = selectedDate,
                        todayKey = today,
                        foodCount = repo.items.size,
                        results = results,
                        query = searchQuery,
                        busy = busy,
                        notice = notice,
                        pendingPhoto = pendingPhoto,
                        undoEntry = lastDeleted,
                        onLangChange = { persistSettings(settings.copy(lang = it)) },
                        onQueryChange = { searchQuery = it },
                        onPickFood = { pickFood(it) },
                        onTakePhoto = { showCamera = true },
                        onUpload = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onLens = { openLens() },
                        onEditGoal = { showGoalDialog = true },
                        onPrevDay = { selectedDate = Logic.shiftKey(selectedDate, -1) },
                        onNextDay = { if (selectedDate < today) selectedDate = Logic.shiftKey(selectedDate, 1) },
                        onDeleteEntry = { deleteEntry(it) },
                        onUndo = { undoDelete() },
                        onAddCustom = { showCustomDialog = true },
                        onDismissNotice = { notice = null }
                    )
                }

                val est = estimate
                if (est != null) {
                    EstimateSheet(
                        estimate = est,
                        onDismiss = { estimate = null },
                        onAdd = { title, mult -> addFromEstimate(est, title, mult) }
                    )
                }
                if (showGoalDialog) {
                    GoalDialog(
                        goal = settings.goal,
                        onDismiss = { showGoalDialog = false },
                        onSave = { g ->
                            persistSettings(settings.copy(goal = Logic.clampGoal(g)))
                            showGoalDialog = false
                        }
                    )
                }
                if (showCustomDialog) {
                    CustomFoodDialog(
                        onDismiss = { showCustomDialog = false },
                        onAdd = { name, serving, kcal, p, c, f -> addCustomFood(name, serving, kcal, p, c, f) }
                    )
                }
            }
        }
    }
}

/**
 * Wraps the UI in the chosen in-app language (KO or EN) so it switches live on every phone:
 * the Configuration carries the explicit Locale AND LocaleList and is provided via both
 * LocalConfiguration and LocalContext, every label goes through LocalStrings, and key(lang)
 * discards the previous language's composition so no remembered text survives.
 */
@Composable
fun LocalizedContent(lang: Lang, content: @Composable () -> Unit) {
    val hostContext = LocalHostContext.current
    val config = remember(lang, hostContext) {
        val locale = if (lang == Lang.KO) Locale.KOREAN else Locale.ENGLISH
        Configuration(hostContext.resources.configuration).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
        }
    }
    val localized = remember(lang, hostContext, config) {
        hostContext.createConfigurationContext(config)
    }
    val strings = remember(localized) { LocalizedStrings(localized.resources) }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides config,
        LocalStrings provides strings
    ) {
        key(lang) { content() }
    }
}

private fun loadSettings(prefs: SharedPreferences, context: Context): AppSettings {
    prefs.getString(KEY_SETTINGS, null)?.let { json ->
        Logic.settingsFromJson(json)?.let { return it }
    }
    val defaultLang = if (Locale.getDefault().language == "ko") Lang.KO else Lang.EN
    return AppSettings(lang = defaultLang)
}

private fun loadEntries(prefs: SharedPreferences): List<LogEntry> =
    Logic.entriesFromJson(prefs.getString(KEY_ENTRIES, null))

// ─────────────────────────────────────────────────────────────────────────────
// HOME
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    lang: Lang,
    goal: Int,
    totals: Totals,
    entries: List<LogEntry>,
    dateKey: String,
    todayKey: String,
    foodCount: Int,
    results: List<FoodItem>,
    query: String,
    busy: Boolean,
    notice: Notice?,
    pendingPhoto: String?,
    undoEntry: LogEntry?,
    onLangChange: (Lang) -> Unit,
    onQueryChange: (String) -> Unit,
    onPickFood: (FoodItem) -> Unit,
    onTakePhoto: () -> Unit,
    onUpload: () -> Unit,
    onLens: () -> Unit,
    onEditGoal: () -> Unit,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onDeleteEntry: (LogEntry) -> Unit,
    onUndo: () -> Unit,
    onAddCustom: () -> Unit,
    onDismissNotice: () -> Unit
) {
    val pal = LocalPalette.current

    Scaffold(
        containerColor = pal.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Column(Modifier.fillMaxWidth()) {
                if (undoEntry != null) UndoBar(onUndo = onUndo)
                BannerAdView()
            }
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            TopBar(lang = lang, onLangChange = onLangChange)

            // Hero
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = pal.ink)) { append(str(R.string.hero_pre) + " ") }
                    withStyle(SpanStyle(color = pal.primary)) { append(str(R.string.hero_accent)) }
                },
                fontFamily = FontFamily.Serif,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(
                text = str(R.string.hero_sub),
                color = pal.muted,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
            )

            GoalCard(goal = goal, totals = totals, onEditGoal = onEditGoal)

            Spacer(Modifier.height(16.dp))

            PhotoCard(
                pendingPhoto = pendingPhoto,
                busy = busy,
                notice = notice,
                onTakePhoto = onTakePhoto,
                onUpload = onUpload,
                onDismissNotice = onDismissNotice
            )

            Spacer(Modifier.height(14.dp))

            // Optional second opinion — exact privacy wording from the brief.
            OutlinedButton(
                onClick = onLens,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, pal.border),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = pal.card, contentColor = pal.ink)
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = pal.ink)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.lens_button), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            Text(
                text = str(R.string.lens_note),
                color = pal.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )

            HorizontalDivider(color = pal.border, modifier = Modifier.padding(vertical = 18.dp))

            // Search
            Text(str(R.string.search_title), fontFamily = FontFamily.Serif, fontSize = 21.sp, color = pal.ink)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(str(R.string.search_placeholder), color = pal.muted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = pal.muted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = pal.muted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = pal.primary,
                    unfocusedBorderColor = pal.border,
                    focusedContainerColor = pal.card,
                    unfocusedContainerColor = pal.card,
                    focusedTextColor = pal.ink,
                    unfocusedTextColor = pal.ink,
                    cursorColor = pal.primary
                )
            )
            Text(
                text = str(R.string.search_meta, foodCount),
                color = pal.muted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp)
            )

            if (query.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                if (results.isEmpty()) {
                    Text(
                        str(R.string.search_empty),
                        color = pal.muted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    results.forEach { item ->
                        FoodRow(item = item, lang = lang, onClick = { onPickFood(item) })
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onAddCustom,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, pal.border),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = pal.card, contentColor = pal.ink)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = pal.ink)
                Spacer(Modifier.width(6.dp))
                Text(str(R.string.add_custom), fontWeight = FontWeight.Medium, fontSize = 14.sp)
            }

            HorizontalDivider(color = pal.border, modifier = Modifier.padding(vertical = 18.dp))

            // Log with date switcher
            LogHeader(
                dateKey = dateKey,
                todayKey = todayKey,
                lang = lang,
                onPrevDay = onPrevDay,
                onNextDay = onNextDay
            )
            Spacer(Modifier.height(4.dp))
            if (entries.isEmpty()) {
                Text(
                    str(R.string.log_empty),
                    color = pal.muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                entries.forEach { entry ->
                    LogRow(entry = entry, onDelete = { onDeleteEntry(entry) })
                }
            }

            Text(
                text = str(R.string.disclaimer),
                color = pal.muted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 26.dp)
            )
        }
    }
}

@Composable
private fun TopBar(lang: Lang, onLangChange: (Lang) -> Unit) {
    val pal = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(str(R.string.app_name), color = pal.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(pal.card)
                .border(1.dp, pal.border, RoundedCornerShape(50))
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LangPill(text = str(R.string.lang_ko), active = lang == Lang.KO) { onLangChange(Lang.KO) }
            LangPill(text = str(R.string.lang_en), active = lang == Lang.EN) { onLangChange(Lang.EN) }
        }
    }
}

@Composable
private fun LangPill(text: String, active: Boolean, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Text(
        text = text,
        color = if (active) pal.onPrimary else pal.muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) pal.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
private fun GoalCard(goal: Int, totals: Totals, onEditGoal: () -> Unit) {
    val pal = LocalPalette.current
    val progress = Logic.progress(totals.mid, goal)
    val rem = Logic.remaining(totals.mid, goal)
    Surface(
        color = pal.card,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, pal.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    str(R.string.goal_title),
                    color = pal.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = str(R.string.goal_edit_hint),
                    color = pal.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onEditGoal)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                Text(
                    Logic.formatNumber(totals.mid),
                    fontFamily = FontFamily.Serif,
                    fontSize = 34.sp,
                    color = pal.ink
                )
                Text(
                    text = " / " + Logic.formatNumber(goal) + " " + str(R.string.kcal_unit),
                    color = pal.muted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 6.dp, start = 2.dp)
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pal.track)
            ) {
                if (progress > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(pal.primary)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                val status = when {
                    rem > 0 -> str(R.string.goal_left, Logic.formatNumber(rem))
                    rem < 0 -> str(R.string.goal_over, Logic.formatNumber(-rem))
                    else -> str(R.string.goal_reached)
                }
                Text(
                    text = status,
                    color = if (rem < 0) pal.primary else pal.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = str(R.string.range_fmt, totals.low, totals.high),
                    color = pal.muted,
                    fontSize = 12.sp
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            ) {
                MacroPill(str(R.string.macro_protein), totals.protein, Modifier.weight(1f))
                MacroPill(str(R.string.macro_carbs), totals.carbs, Modifier.weight(1f))
                MacroPill(str(R.string.macro_fat), totals.fat, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MacroPill(label: String, grams: Double, modifier: Modifier = Modifier) {
    val pal = LocalPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(pal.sand)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, color = pal.muted, fontSize = 11.sp, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(Logic.fmtGrams(grams) + " g", color = pal.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PhotoCard(
    pendingPhoto: String?,
    busy: Boolean,
    notice: Notice?,
    onTakePhoto: () -> Unit,
    onUpload: () -> Unit,
    onDismissNotice: () -> Unit
) {
    val pal = LocalPalette.current
    val thumb = remember(pendingPhoto) { PhotoStore.loadThumb(pendingPhoto, 160) }
    Surface(color = pal.sand, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(76.dp).clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.height(10.dp))
            }
            Text(
                str(R.string.photo_card_title),
                fontFamily = FontFamily.Serif,
                fontSize = 20.sp,
                color = pal.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                str(R.string.photo_card_body),
                color = pal.muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onTakePhoto,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary, disabledContainerColor = pal.primary.copy(alpha = 0.5f)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
                ) {
                    Text(str(R.string.take_photo), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onUpload,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, pal.border),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = pal.card, contentColor = pal.ink),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
                ) {
                    Text(str(R.string.upload), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                }
            }
            if (busy) {
                Text(
                    str(R.string.processing),
                    color = pal.muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp)
                )
            } else if (notice != null) {
                Text(
                    text = notice.arg?.let { str(notice.resId, it) } ?: str(notice.resId),
                    color = pal.primary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun FoodRow(item: FoodItem, lang: Lang, onClick: () -> Unit) {
    val pal = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name(lang), color = pal.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                text = item.serving(lang) + " · " + (if (lang == Lang.KO) item.en else item.ko),
                color = pal.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Logic.formatNumber(item.kcalMid) + " kcal",
                color = pal.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(str(R.string.range_fmt, item.kcalLow, item.kcalHigh), color = pal.muted, fontSize = 11.sp)
        }
    }
    HorizontalDivider(color = pal.border.copy(alpha = 0.6f))
}

@Composable
private fun LogHeader(
    dateKey: String,
    todayKey: String,
    lang: Lang,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit
) {
    val pal = LocalPalette.current
    val yesterdayKey = Logic.shiftKey(todayKey, -1)
    val datePart = Logic.formatMonthDay(dateKey, lang)
    val label = when (dateKey) {
        todayKey -> str(R.string.today) + " · " + datePart
        yesterdayKey -> str(R.string.yesterday) + " · " + datePart
        else -> datePart
    }
    val canGoNext = dateKey < todayKey
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            str(R.string.log_title),
            fontFamily = FontFamily.Serif,
            fontSize = 21.sp,
            color = pal.ink,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onPrevDay, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = str(R.string.prev_day), tint = pal.ink)
        }
        Text(label, color = pal.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        IconButton(onClick = onNextDay, enabled = canGoNext, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = str(R.string.next_day),
                tint = if (canGoNext) pal.ink else pal.muted.copy(alpha = 0.3f)
            )
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, onDelete: () -> Unit) {
    val pal = LocalPalette.current
    val thumb = remember(entry.photoPath) { PhotoStore.loadThumb(entry.photoPath, 96) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(pal.sand),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    Logic.formatNumber(entry.kcalMid),
                    color = pal.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                color = pal.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val parts = ArrayList<String>()
            if (entry.serving.isNotBlank()) parts.add(entry.serving)
            if (Math.abs(entry.mult - 1.0) > 0.001) parts.add(str(R.string.portion_x, Logic.fmtMult(entry.mult)))
            if (parts.isNotEmpty()) {
                Text(
                    parts.joinToString(" · "),
                    color = pal.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = str(R.string.macro_short_p) + " " + Logic.fmtGrams(entry.protein) + " g · " +
                    str(R.string.macro_short_c) + " " + Logic.fmtGrams(entry.carbs) + " g · " +
                    str(R.string.macro_short_f) + " " + Logic.fmtGrams(entry.fat) + " g",
                color = pal.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Logic.formatNumber(entry.kcalMid) + " kcal",
                color = pal.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(str(R.string.range_fmt, entry.kcalLow, entry.kcalHigh), color = pal.muted, fontSize = 11.sp)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = str(R.string.delete_content_desc), tint = pal.muted)
        }
    }
    HorizontalDivider(color = pal.border.copy(alpha = 0.6f))
}

@Composable
private fun UndoBar(onUndo: () -> Unit) {
    val pal = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().background(pal.ink).padding(horizontal = 20.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(str(R.string.deleted), color = pal.bg, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onUndo) {
            Text(str(R.string.undo), color = pal.bg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// PORTION SHEET
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EstimateSheet(
    estimate: Estimate,
    onDismiss: () -> Unit,
    onAdd: (title: String, mult: Double) -> Unit
) {
    val pal = LocalPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultTitle = when (estimate.source) {
        "label" -> str(R.string.source_label)
        "barcode" -> str(R.string.source_barcode)
        else -> ""
    }
    var title by remember(estimate) { mutableStateOf(estimate.title.ifBlank { defaultTitle }) }
    var mult by remember(estimate) { mutableStateOf(1.0) }
    var customText by remember(estimate) { mutableStateOf("") }
    val scaled = Logic.scale(
        estimate.kcalLow, estimate.kcalMid, estimate.kcalHigh,
        estimate.protein, estimate.carbs, estimate.fat, mult
    )
    val thumb = remember(estimate.photoPath) { PhotoStore.loadThumb(estimate.photoPath, 128) }
    val sourceLabel = when (estimate.source) {
        "label" -> str(R.string.source_label)
        "barcode" -> str(R.string.source_barcode)
        "custom" -> str(R.string.source_custom)
        else -> str(R.string.source_db)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = pal.card,
        contentColor = pal.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 22.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        sourceLabel,
                        color = pal.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (estimate.serving.isNotBlank()) {
                        Text(
                            str(R.string.portion_serving) + " · " + estimate.serving,
                            color = pal.muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(60) },
                label = { Text(str(R.string.food_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = sheetFieldColors()
            )

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    Logic.formatNumber(scaled.mid),
                    fontFamily = FontFamily.Serif,
                    fontSize = 38.sp,
                    color = pal.ink
                )
                Text(
                    " kcal",
                    color = pal.muted,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    str(R.string.range_fmt, scaled.low, scaled.high),
                    color = pal.muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                str(R.string.portion_title),
                color = pal.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Logic.PORTION_CHIPS.forEach { c ->
                    val selected = Math.abs(mult - c) < 0.001 && customText.isBlank()
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) pal.primary else pal.sand)
                            .clickable {
                                mult = c
                                customText = ""
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            chipLabel(c),
                            color = if (selected) pal.onPrimary else pal.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = customText,
                onValueChange = { input ->
                    val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }.take(5)
                    customText = filtered
                    val v = filtered.replace(',', '.').toDoubleOrNull()
                    if (v != null && v > 0.0) mult = Logic.clampMult(v)
                },
                label = { Text(str(R.string.portion_custom)) },
                placeholder = { Text("1.25", color = pal.muted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = sheetFieldColors()
            )

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MacroPill(str(R.string.macro_protein), scaled.protein, Modifier.weight(1f))
                MacroPill(str(R.string.macro_carbs), scaled.carbs, Modifier.weight(1f))
                MacroPill(str(R.string.macro_fat), scaled.fat, Modifier.weight(1f))
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onAdd(title.trim().ifBlank { defaultTitle }, mult) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = pal.primary, contentColor = pal.onPrimary)
            ) {
                Text(
                    str(R.string.add_to_log) + " · " + Logic.formatNumber(scaled.mid) + " kcal",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

private fun chipLabel(c: Double): String = when (c) {
    0.5 -> "½×"
    1.0 -> "1×"
    1.5 -> "1.5×"
    2.0 -> "2×"
    else -> "×" + Logic.fmtMult(c)
}

@Composable
private fun sheetFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalPalette.current.primary,
    unfocusedBorderColor = LocalPalette.current.border,
    focusedTextColor = LocalPalette.current.ink,
    unfocusedTextColor = LocalPalette.current.ink,
    focusedLabelColor = LocalPalette.current.primary,
    unfocusedLabelColor = LocalPalette.current.muted,
    cursorColor = LocalPalette.current.primary
)

// ─────────────────────────────────────────────────────────────────────────────
// DIALOGS
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun GoalDialog(goal: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val pal = LocalPalette.current
    var text by remember { mutableStateOf(goal.toString()) }
    val parsed = text.trim().toIntOrNull()
    val valid = parsed != null && parsed in AppSettings.MIN_GOAL..AppSettings.MAX_GOAL
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        titleContentColor = pal.ink,
        textContentColor = pal.ink,
        title = { Text(str(R.string.goal_dialog_title), fontFamily = FontFamily.Serif, fontSize = 20.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { input -> text = input.filter { it.isDigit() }.take(4) },
                    singleLine = true,
                    suffix = { Text(str(R.string.kcal_unit), color = pal.muted) },
                    isError = text.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = sheetFieldColors()
                )
                Spacer(Modifier.height(12.dp))
                Text(str(R.string.goal_quick_label), color = pal.muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    AppSettings.QUICK_GOALS.forEach { g ->
                        val selected = text.trim().toIntOrNull() == g
                        Text(
                            text = Logic.formatNumber(g),
                            color = if (selected) pal.onPrimary else pal.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) pal.primary else pal.sand)
                                .clickable { text = g.toString() }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
                if (!valid) {
                    Spacer(Modifier.height(10.dp))
                    Text(str(R.string.goal_invalid), color = pal.primary, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (valid && parsed != null) onSave(parsed) },
                enabled = valid
            ) {
                Text(
                    str(R.string.save),
                    color = if (valid) pal.primary else pal.muted,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel), color = pal.muted) }
        }
    )
}

@Composable
private fun CustomFoodDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, serving: String, kcal: Int, p: Double, c: Double, f: Double) -> Unit
) {
    val pal = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var serving by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var f by remember { mutableStateOf("") }
    val kcalVal = kcal.trim().toIntOrNull()
    val valid = name.trim().isNotEmpty() && kcalVal != null && kcalVal in 0..5000

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        titleContentColor = pal.ink,
        textContentColor = pal.ink,
        title = { Text(str(R.string.add_custom), fontFamily = FontFamily.Serif, fontSize = 20.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text(str(R.string.food_name)) },
                    placeholder = { Text(str(R.string.food_name_hint), color = pal.muted) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = sheetFieldColors()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = kcal,
                    onValueChange = { input -> kcal = input.filter { it.isDigit() }.take(4) },
                    label = { Text(str(R.string.custom_calories)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = sheetFieldColors()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = serving,
                    onValueChange = { serving = it.take(40) },
                    label = { Text(str(R.string.custom_serving)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = sheetFieldColors()
                )
                Spacer(Modifier.height(12.dp))
                Text(str(R.string.custom_macro_hint), color = pal.muted, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MacroField(str(R.string.macro_short_p), p, Modifier.weight(1f)) { p = it }
                    MacroField(str(R.string.macro_short_c), c, Modifier.weight(1f)) { c = it }
                    MacroField(str(R.string.macro_short_f), f, Modifier.weight(1f)) { f = it }
                }
                if (!valid && (name.isNotEmpty() || kcal.isNotEmpty())) {
                    Spacer(Modifier.height(10.dp))
                    Text(str(R.string.custom_invalid), color = pal.primary, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (valid && kcalVal != null) {
                        onAdd(
                            name.trim(), serving.trim(), kcalVal,
                            p.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            c.replace(',', '.').toDoubleOrNull() ?: 0.0,
                            f.replace(',', '.').toDoubleOrNull() ?: 0.0
                        )
                    }
                }
            ) {
                Text(
                    str(R.string.add_to_log),
                    color = if (valid) pal.primary else pal.muted,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel), color = pal.muted) }
        }
    )
}

@Composable
private fun MacroField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }.take(5)
            onChange(filtered)
        },
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
        colors = sheetFieldColors()
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// AdMob banner (real Calorie Calc banner unit)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun BannerAdView() {
    val host = LocalHostContext.current
    val pal = LocalPalette.current
    Box(
        modifier = Modifier.fillMaxWidth().background(pal.bg).navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(50.dp),
            factory = {
                AdView(host).apply {
                    setAdSize(AdSize.BANNER)
                    adUnitId = ADMOB_BANNER_UNIT_ID
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    loadAd(AdRequest.Builder().build())
                }
            }
        )
    }
}

@Composable
fun PillButton(text: String, filled: Boolean, onClick: () -> Unit) {
    if (filled) {
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB93822), contentColor = Color.White)
        ) { Text(text, fontWeight = FontWeight.SemiBold) }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) { Text(text, fontWeight = FontWeight.SemiBold) }
    }
}

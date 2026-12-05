package com.ggtech.ggps4

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

private val BgObsidian = Color(0xFF08111F)
private val CardCrimson = Color(0xFF0B1628)
private val CardElevated = Color(0xFF142844)
private val AccentCrimson = Color(0xFF38BDF8)
private val AccentCrimsonDark = Color(0xFF0EA5E9)
private val AccentGold = Color(0xFF7DD3FC)
private val BorderGold = Color(0xFF5A3826)
private val TextLight = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFFCBD5E1)
private val TextDim = Color(0xFF94A3B8)

private fun resolveTreeUriToPath(uri: Uri): String? {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(uri)
        val parts = docId.split(":", limit = 2)
        val type = parts[0]
        val rel = if (parts.size > 1) parts[1].trimStart('/') else ""
        val base = if (type.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/$type"
        }
        if (rel.isEmpty()) base else "$base/$rel"
    } catch (_: Exception) {
        null
    }
}

class MainActivity : ComponentActivity() {

    
    lateinit var pkgPickerLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>

    private fun importPkgFromUri(uri: android.net.Uri) {
        Thread {
            try {
                val outDir = java.io.File(android.os.Environment.getExternalStorageDirectory(), "GGPS4/pkg")
                if (!outDir.exists()) outDir.mkdirs()
                val rawName = contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idxName = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idxName >= 0 && c.moveToFirst()) c.getString(idxName) else null
                } ?: "imported_${System.currentTimeMillis()}.pkg"
                val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val dest = java.io.File(outDir, if (safeName.endsWith(".pkg", true)) safeName else "$safeName.pkg")
                contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                runOnUiThread {
                    android.widget.Toast.makeText(this, "PKG imported: ${dest.name}", android.widget.Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    android.widget.Toast.makeText(this, "PKG import failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        pkgPickerLauncher = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { uri: android.net.Uri? ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                importPkgFromUri(uri)
            }
        }
        RuntimeEngine.ensureStoragePermission(this)
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentCrimson,
                    secondary = AccentGold,
                    background = BgObsidian,
                    surface = CardCrimson
                )
            ) {
                Ggps4Screen()
            }
        }
    }
}

@Composable
fun Ggps4Screen() {
    val context = LocalContext.current
    val activity = context as? Activity
    val clipboardManager = LocalClipboardManager.current
    val prefs = remember { context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE) }

    var runtimeInstalled by remember { mutableStateOf(RuntimeEngine.isRuntimeInstalled(context)) }
    var driverMode by remember { mutableStateOf(RuntimeEngine.getDriverMode(context)) }
    var turnipName by remember { mutableStateOf(RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported") }
    var statusText by remember {
        mutableStateOf(
            if (runtimeInstalled) "Runtime Ready" else "Runtime Ready" )
    }

    // Separate Game Folder & Patch Folder states
    var gamesDirPath by remember {
        mutableStateOf(prefs.getString("games_dir", "/storage/emulated/0/games") ?: "/storage/emulated/0/games")
    }
    var patchDirPath by remember {
        mutableStateOf(prefs.getString("patch_dir", "") ?: "")
    }
    var games by remember { mutableStateOf(SfoParser.scanGames(File(gamesDirPath))) }
    var selectedGameIndex by remember { mutableIntStateOf(0) }
    var activeGame by remember { mutableStateOf<Ps4Game?>(null) }
    var currentFrame by remember { mutableStateOf<Bitmap?>(null) }
    val logs = remember { mutableStateListOf<String>() }

    // True Real-Time FPS Tracking (directly from Vortek presented frames)
    val frameCounter = remember { AtomicInteger(0) }
    val pendingFrame = remember { AtomicReference<Bitmap?>(null) }
    var isEditControllerMode by remember { mutableStateOf(false) }
    var realFps by remember { mutableIntStateOf(0) }
    var realFrameMs by remember { mutableStateOf(0f) }

    LaunchedEffect(activeGame) {
        if (activeGame == null) {
            frameCounter.set(0)
            realFps = 0
            realFrameMs = 0f
            return@LaunchedEffect
        }
        frameCounter.set(0)
        var lastTime = SystemClock.elapsedRealtime()
        while (true) {
            delay(500L)
            val now = SystemClock.elapsedRealtime()
            val dt = (now - lastTime).coerceAtLeast(1L)
            val frames = frameCounter.getAndSet(0)
            val fpsVal = ((frames * 1000f) / dt).roundToInt()
            realFps = fpsVal
            realFrameMs = if (frames > 0) dt.toFloat() / frames else 0f
            lastTime = now
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=HOME, 1=PATCHES, 2=SETTINGS, 3=ABOUT
    var selectedRes by remember { mutableStateOf(RuntimeEngine.getSavedResolution(context)) }
    var showGameFolderDialog by remember { mutableStateOf(false) }
    var showPatchFolderDialog by remember { mutableStateOf(false) }
    var showGameSettings by remember { mutableStateOf(false) }
    var showQuickDrawer by remember { mutableStateOf(false) }
    var drawerStatusMsg by remember { mutableStateOf("") }
    var turnipRefreshKey by remember { mutableIntStateOf(0) }

    // Settings, Patches & Controller States
    var targetFps by remember { mutableStateOf(prefs.getString("target_fps", "60 FPS") ?: "60 FPS") }
    var fullscreenStretch by remember { mutableStateOf(prefs.getBoolean("fullscreen_stretch", false)) }
    var onScreenControls by remember { mutableStateOf(prefs.getBoolean("on_screen_controls", true)) }
    var ctrlOpacity by remember { mutableStateOf(prefs.getFloat("ctrl_opacity", 0.78f)) }
    var ctrlScale by remember { mutableStateOf(prefs.getFloat("ctrl_scale", 1.0f)) }
    var ctrlAnalogSticks by remember { mutableStateOf(prefs.getBoolean("ctrl_analog_sticks", true)) }
    var ctrlHaptics by remember { mutableStateOf(prefs.getBoolean("ctrl_haptics", true)) }
    var showHudOverlay by remember { mutableStateOf(prefs.getBoolean("show_hud", true)) }
    var showLogsFullscreen by remember { mutableStateOf(prefs.getBoolean("show_logs_fullscreen", false)) }
    var patch60Fps by remember { mutableStateOf(prefs.getBoolean("patch_60fps", true)) }
    var patchSkipIntro by remember { mutableStateOf(prefs.getBoolean("patch_skip_intro", true)) }

    // Orientation + Immersive Fullscreen
    LaunchedEffect(activeGame != null) {
        val act = activity ?: return@LaunchedEffect
        val win = act.window
        val insets = WindowInsetsControllerCompat(win, win.decorView)
        if (activeGame != null) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            WindowCompat.setDecorFitsSystemWindows(win, false)
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            WindowCompat.setDecorFitsSystemWindows(win, true)
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Native Folder Pickers for Game Folder & Patch Folder
    val gameFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val resolved = resolveTreeUriToPath(uri)
            if (!resolved.isNullOrBlank()) {
                gamesDirPath = resolved
                prefs.edit().putString("games_dir", gamesDirPath).apply()
                games = SfoParser.scanGames(File(gamesDirPath))
                selectedGameIndex = 0
                statusText = "Game folder set (${games.size} found)"
            }
        }
    }

    val patchFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val resolved = resolveTreeUriToPath(uri)
            if (!resolved.isNullOrBlank()) {
                patchDirPath = resolved
                prefs.edit().putString("patch_dir", patchDirPath).apply()
                statusText = "Patch folder set: ${File(patchDirPath).name}"
            }
        }
    }

    val poolTurnipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            Thread {
                try {
                    val rawName = uri.lastPathSegment?.substringAfterLast('/') ?: "TurnipDriver.zip"
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        GameConfigManager.importTurnipZipToPool(context, inp, rawName).getOrThrow()
                    }
                    activity?.runOnUiThread {
                        turnipRefreshKey++
                        turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: turnipName
                        statusText = "Turnip driver imported"
                    }
                } catch (e: Exception) {
                    activity?.runOnUiThread { statusText = "Import failed: ${e.message}" }
                }
            }.start()
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            Thread {
                val stream = context.contentResolver.openInputStream(uri)
                if (stream != null) {
                    val res = RuntimeEngine.installRuntimeFromStream(context, stream) { msg -> statusText = msg }
                    runtimeInstalled = RuntimeEngine.isRuntimeInstalled(context)
                    if (res.isFailure) statusText = "Install Failed: ${res.exceptionOrNull()?.message}"
                }
            }.start()
        }
    }

    val turnipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            statusText = "Installing Turnip driver..."
            Thread {
                val stream = context.contentResolver.openInputStream(uri)
                if (stream != null) {
                    val res = RuntimeEngine.installTurnipFromStream(context, stream) { msg -> statusText = msg }
                    res.onSuccess { name ->
                        turnipName = name
                        RuntimeEngine.setDriverMode(context, "turnip")
                        driverMode = "turnip"
                        statusText = "Turnip Ready: $name"
                    }.onFailure { err ->
                        statusText = "Turnip Error: ${err.message}"
                    }
                }
            }.start()
        }
    }

    val activeDriverLabel = if (driverMode == "turnip" && turnipName != "None Imported") {
        "Turnip ($turnipName)"
    } else {
        "System Vulkan (Vortek)"
    }

    fun launchSelectedGame(game: Ps4Game) {
        logs.clear()
        currentFrame = null
        frameCounter.set(0)
        realFps = 0
        realFrameMs = 0f
        showQuickDrawer = false
        drawerStatusMsg = ""
        activeGame = game
        RuntimeEngine.launchGame(
            context = context,
            game = game,
            patchDirPath = patchDirPath.ifBlank { null },
            onLog = { line ->
                activity?.runOnUiThread {
                    logs.add(line)
                    if (logs.size > 350) logs.removeAt(0)
                }
            },
            onFrameReady = { bmp ->
                frameCounter.incrementAndGet()
                val prev = pendingFrame.getAndSet(bmp)
                if (prev == null) {
                    activity?.runOnUiThread {
                        val latest = pendingFrame.getAndSet(null)
                        if (latest != null) currentFrame = latest
                    }
                }
            },
            onExit = { _ ->
                activity?.runOnUiThread {
                    // Keep logs inspectable until user exits via slide-out menu
                }
            }
        )
    }

    // ==================== GAMEPLAY FULLSCREEN LANDSCAPE VIEW ====================
    if (activeGame != null) {
        BackHandler(enabled = true) {
            showQuickDrawer = !showQuickDrawer
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // 1. Fullscreen Vulkan Display Surface
            val frame = currentFrame
            if (frame != null) {
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = "PS4 Vulkan Display",
                    colorFilter = ColorFilter.colorMatrix(
                        ColorMatrix(
                            floatArrayOf(
                                0f, 0f, 1f, 0f, 0f,
                                0f, 1f, 0f, 0f, 0f,
                                1f, 0f, 0f, 0f, 0f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    ),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = if (fullscreenStretch) ContentScale.FillBounds else ContentScale.Fit
                )
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Booting ${activeGame!!.title} [${activeGame!!.titleId}]...",
                        color = AccentGold,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${selectedRes.width}×${selectedRes.height} • $activeDriverLabel",
                        color = TextDim,
                        fontSize = 11.5.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Swipe from left edge for Menu, Logs & Exit",
                        color = TextMuted.copy(alpha = 0.7f),
                        fontSize = 11.sp
                    )
                }
            }

            // 2. Full BachataS4-Style On-Screen DualShock 4 Controller
            if (onScreenControls && !showLogsFullscreen) {
                BachataOnScreenController(
                    config = ControllerConfig(
                        enabled = onScreenControls,
                        opacity = ctrlOpacity,
                        scale = ctrlScale,
                        showAnalogSticks = ctrlAnalogSticks,
                        hapticsEnabled = ctrlHaptics
                    ),
                    isEditMode = isEditControllerMode,
                    onExitEditMode = { isEditControllerMode = false },
                    onKeyChange = { keycode, pressed ->
                        RuntimeEngine.sendKey(keycode, pressed)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // 3. True Real-Time FPS & Vortek HUD (Top-Left, compact)
            if (showHudOverlay && !showLogsFullscreen) {
                val fpsColor = when {
                    realFps >= 50 -> Color(0xFF4ADE80)
                    realFps >= 25 -> AccentGold
                    else -> Color(0xFFF87171)
                }
                val msStr = if (realFps > 0) String.format(Locale.US, " • %.1fms", realFrameMs) else ""
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (onScreenControls) 42.dp else 8.dp)
                        .background(Color(0xB8120608), RoundedCornerShape(8.dp))
                        .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "VORTEK • ${selectedRes.label}",
                        color = TextMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "$realFps FPS$msStr",
                        color = fpsColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // 4. Optional Live Logs Overlay (Toggled from Left Slide-Out Menu)
            if (showLogsFullscreen) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xEB0C0406))
                        .padding(start = 24.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
                ) {
                    items(logs) { line ->
                        Text(
                            text = line,
                            color = when {
                                line.contains("ERROR") || line.contains("FATAL") || line.contains("Failed") -> Color(0xFFF87171)
                                line.contains("PATCH", true) -> Color(0xFF38BDF8)
                                line.contains("WARN") || line.contains("Dialog") -> AccentGold
                                else -> Color(0xFF4ADE80)
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // 5. Left-Edge Swipe Detector + Subtle Pull Handle Tab
            if (!showQuickDrawer) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(24.dp)
                        .pointerInput(Unit) {
                            var dragSum = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragSum = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    dragSum += dragAmount
                                    if (dragSum > 28f) {
                                        showQuickDrawer = true
                                    }
                                }
                            )
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(18.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                            .background(Color(0x991E0B0E))
                            .border(
                                1.dp,
                                AccentGold.copy(alpha = 0.65f),
                                RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
                            )
                            .clickable { showQuickDrawer = true }
                    ) {
                        Text("›", color = AccentGold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 6. Left-Edge Slide-Out Quick Menu (Controller, Logs, HUD, Settings, Exit)
            AnimatedVisibility(
                visible = showQuickDrawer,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .clickable { showQuickDrawer = false }
                )
            }

            AnimatedVisibility(
                visible = showQuickDrawer,
                enter = slideInHorizontally(initialOffsetX = { -it }),
                exit = slideOutHorizontally(targetOffsetX = { -it }),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(305.dp)
                        .background(Color(0xF515070A))
                        .border(1.dp, BorderGold, RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                        .pointerInput(Unit) {
                            var dragSum = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragSum = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    dragSum += dragAmount
                                    if (dragSum < -40f) showQuickDrawer = false
                                }
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeGame!!.title,
                                color = TextLight,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activeGame!!.titleId} • ${selectedRes.label} • $realFps FPS",
                                color = AccentGold,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(CardElevated)
                                .border(1.dp, BorderGold, CircleShape)
                                .clickable { showQuickDrawer = false }
                        ) {
                            Text("✕", color = TextLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderGold.copy(alpha = 0.5f))
                    )
                    Spacer(Modifier.height(8.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrawerToggleRow(
                            label = "On-Screen Controller",
                            checked = onScreenControls,
                            onCheckedChange = {
                                onScreenControls = it
                                prefs.edit().putBoolean("on_screen_controls", it).apply()
                            }
                        )
                        DrawerToggleRow(
                            label = "Live Logs Overlay",
                            checked = showLogsFullscreen,
                            onCheckedChange = {
                                showLogsFullscreen = it
                                prefs.edit().putBoolean("show_logs_fullscreen", it).apply()
                            }
                        )
                        DrawerToggleRow(
                            label = "Real-Time FPS HUD",
                            checked = showHudOverlay,
                            onCheckedChange = {
                                showHudOverlay = it
                                prefs.edit().putBoolean("show_hud", it).apply()
                            }
                        )
                        DrawerToggleRow(
                            label = "Fullscreen Stretch",
                            checked = fullscreenStretch,
                            onCheckedChange = {
                                fullscreenStretch = it
                                prefs.edit().putBoolean("fullscreen_stretch", it).apply()
                            }
                        )

                        Spacer(Modifier.height(4.dp))
                        Text(
                            "CONTROLLER SETTINGS",
                            color = AccentGold,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentCrimson)
                                .border(1.dp, AccentGold, RoundedCornerShape(10.dp))
                                .clickable {
                                    onScreenControls = true
                                    showLogsFullscreen = false
                                    showQuickDrawer = false
                                    isEditControllerMode = true
                                }
                                .padding(vertical = 9.dp)
                        ) {
                            Text("✎ Customize Layout / Add Combo", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        DrawerToggleRow(
                            label = "Dual Analog Sticks + L3/R3",
                            checked = ctrlAnalogSticks,
                            onCheckedChange = {
                                ctrlAnalogSticks = it
                                prefs.edit().putBoolean("ctrl_analog_sticks", it).apply()
                            }
                        )
                        DrawerToggleRow(
                            label = "Button Haptic Vibration",
                            checked = ctrlHaptics,
                            onCheckedChange = {
                                ctrlHaptics = it
                                prefs.edit().putBoolean("ctrl_haptics", it).apply()
                            }
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CardCrimson, RoundedCornerShape(10.dp))
                                .border(1.dp, BorderGold, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Controller Opacity", color = TextLight, fontSize = 11.5.sp)
                                Text("${(ctrlOpacity * 100).roundToInt()}%", color = AccentGold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = ctrlOpacity,
                                onValueChange = {
                                    ctrlOpacity = it
                                    prefs.edit().putFloat("ctrl_opacity", it).apply()
                                },
                                valueRange = 0.25f..1.0f,
                                colors = SliderDefaults.colors(thumbColor = AccentGold, activeTrackColor = AccentCrimson)
                            )

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Controller Scale", color = TextLight, fontSize = 11.5.sp)
                                Text("${(ctrlScale * 100).roundToInt()}%", color = AccentGold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = ctrlScale,
                                onValueChange = {
                                    ctrlScale = it
                                    prefs.edit().putFloat("ctrl_scale", it).apply()
                                },
                                valueRange = 0.75f..1.25f,
                                colors = SliderDefaults.colors(thumbColor = AccentGold, activeTrackColor = AccentCrimson)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardElevated)
                                    .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                                    .clickable {
                                        clipboardManager.setText(AnnotatedString(logs.joinToString("\n")))
                                        drawerStatusMsg = "Copied ${logs.size} log lines"
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text("Copy Logs", color = AccentGold, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardElevated)
                                    .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                                    .clickable {
                                        ctrlOpacity = 0.78f
                                        ctrlScale = 1.0f
                                        ctrlAnalogSticks = true
                                        ctrlHaptics = true
                                        prefs.edit()
                                            .putFloat("ctrl_opacity", 0.78f)
                                            .putFloat("ctrl_scale", 1.0f)
                                            .putBoolean("ctrl_analog_sticks", true)
                                            .putBoolean("ctrl_haptics", true)
                                            .apply()
                                        drawerStatusMsg = "Controller reset to default"
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text("Reset Pad", color = TextLight, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (drawerStatusMsg.isNotBlank()) {
                            Text(drawerStatusMsg, color = Color(0xFF4ADE80), fontSize = 11.sp)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Button(
                        onClick = {
                            showQuickDrawer = false
                            RuntimeEngine.stopGame()
                            currentFrame = null
                            activeGame = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        Text("■  Stop & Exit Game", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    // ==================== ADVANCED GAME SETTINGS OVERLAY ====================
    if (showGameSettings) {
        BackHandler(enabled = true) {
            showGameSettings = false
            driverMode = RuntimeEngine.getDriverMode(context)
            turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported"
            selectedRes = RuntimeEngine.getSavedResolution(context)
        }
        GameSettingsOverlay(
            context = context,
            game = games.getOrNull(selectedGameIndex),
            onImportTurnipClick = { poolTurnipPicker.launch(arrayOf("application/zip", "*/*")) },
            turnipRefreshKey = turnipRefreshKey,
            onClose = {
                showGameSettings = false
                driverMode = RuntimeEngine.getDriverMode(context)
                turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported"
                selectedRes = RuntimeEngine.getSavedResolution(context)
            }
        )
        return
    }

    // ==================== PORTRAIT MAIN MENU (4-TAB CRIMSON & GOLD UI) ====================
    var showSidebar by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = BgObsidian,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B1628))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF142844))
                            .border(1.dp, Color(0x997DD3FC), RoundedCornerShape(10.dp))
                            .clickable { showSidebar = true }
                    ) {
                        Text("☰", color = Color(0xFFBAE6FD), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text("GGPS4", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = "${selectedRes.label} • $activeDriverLabel",
                            color = Color(0xFF7DD3FC),
                            fontSize = 11.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (runtimeInstalled) Color(0x3338BDF8) else Color(0x33F59E0B))
                        .border(1.dp, if (runtimeInstalled) Color(0x997DD3FC) else Color(0x88F59E0B), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (runtimeInstalled) "● Inbuilt Ready" else "● Setup",
                        color = if (runtimeInstalled) Color(0xFF7DD3FC) else Color(0xFFFBBF24),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B1628))
                    .border(1.dp, BorderGold, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val tabs = listOf(
                    Triple(0, "⌂", "HOME"),
                    Triple(1, "☷", "PATCHES"),
                    Triple(2, "⚙", "SETTINGS"),
                    Triple(3, "ⓘ", "ABOUT")
                )
                tabs.forEach { (idx, icon, label) ->
                    val active = selectedTab == idx
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AccentCrimson else Color.Transparent)
                            .clickable { selectedTab = idx }
                            .padding(vertical = 7.dp)
                    ) {
                        Text(
                            text = icon,
                            color = if (active) Color.White else AccentGold,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = if (active) Color.White else TextMuted,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "GGPS4 EMULATOR",
                        color = TextLight,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Portrait UI • Auto-Landscape on Gameplay",
                        color = AccentGold,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .background(CardElevated, RoundedCornerShape(20.dp))
                        .border(1.dp, BorderGold, RoundedCornerShape(20.dp))
                        .clickable {
                            turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported"
                            games = SfoParser.scanGames(File(gamesDirPath))
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("↻ Refresh", color = AccentGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(CardCrimson, RoundedCornerShape(8.dp))
                        .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                        .clickable {
                            (context as? MainActivity)?.pkgPickerLauncher?.launch(arrayOf("*/*"))
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("+ Import PKG", color = AccentGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardCrimson, RoundedCornerShape(12.dp))
                    .border(1.dp, BorderGold, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(if (runtimeInstalled) Color(0xFF22C55E) else Color(0xFFF59E0B), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "$statusText • $activeDriverLabel",
                        color = TextLight,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!runtimeInstalled) {
                    Text(
                        text = "Import ZIP",
                        color = AccentGold,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { zipPicker.launch("application/zip") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val currentGame = games.getOrNull(selectedGameIndex.coerceIn(0, (games.size - 1).coerceAtLeast(0)))
            val matchedPatch = remember(currentGame, patchDirPath) {
                currentGame?.let { SfoParser.findMatchingPatch(it, patchDirPath.ifBlank { null }) }
            }

            when (selectedTab) {
                // ==================== TAB 0: HOME ====================
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                brush = Brush.verticalGradient(listOf(CardElevated, CardCrimson)),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .border(1.dp, BorderGold, RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = currentGame?.title?.uppercase() ?: "NO PS4 GAME DETECTED",
                            color = TextLight,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (currentGame != null) {
                                "${currentGame.titleId} • VORTEK VULKAN + BOX64"
                            } else {
                                "Select Game Folder containing decrypted PS4 game (eboot.bin)"
                            },
                            color = AccentGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "📁 Game: ${currentGame?.gameDir?.absolutePath ?: gamesDirPath}",
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (matchedPatch != null) {
                                "🧩 Patch Attached: ${matchedPatch.patchDir.name}${if (matchedPatch.appVer.isNotBlank()) " (v${matchedPatch.appVer})" else ""}"
                            } else {
                                "🧩 Patch: None attached (Base Game)"
                            },
                            color = if (matchedPatch != null) Color(0xFF4ADE80) else TextDim,
                            fontSize = 11.sp,
                            fontWeight = if (matchedPatch != null) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (games.size > 1) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                games.forEachIndexed { idx, g ->
                                    val sel = idx == selectedGameIndex
                                    Box(
                                        modifier = Modifier
                                            .background(if (sel) AccentCrimson else BgObsidian, RoundedCornerShape(8.dp))
                                            .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                                            .clickable { selectedGameIndex = idx }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(g.titleId, color = TextLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    brush = Brush.horizontalGradient(
                                        if (currentGame != null) listOf(AccentCrimson, AccentCrimsonDark)
                                        else listOf(Color(0xFF3F2327), Color(0xFF2D171A))
                                    )
                                )
                                .border(1.dp, AccentGold, RoundedCornerShape(14.dp))
                                .clickable(enabled = currentGame != null) {
                                    currentGame?.let { launchSelectedGame(it) }
                                }
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "LAUNCH",
                                    color = Color.White,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.5.sp
                                )
                                Text(
                                    text = if (currentGame != null) "▶ START GAME (${selectedRes.label})" else "SELECT GAME FOLDER FIRST",
                                    color = Color(0xFFFDE68A),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Settings & Driver controls moved to Top-Left ☰ Sidebar

                }

                // ==================== TAB 1: PATCHES ====================
                1 -> {
                    SectionLabel("UPDATE / PATCH FOLDER STATUS")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardCrimson, RoundedCornerShape(14.dp))
                            .border(1.dp, BorderGold, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = if (matchedPatch != null) {
                                "Active Patch: ${matchedPatch.patchDir.name}"
                            } else {
                                "No Patch Folder Attached"
                            },
                            color = if (matchedPatch != null) Color(0xFF4ADE80) else AccentGold,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = matchedPatch?.patchDir?.absolutePath
                                ?: "Tap below to choose a PS4 update/patch folder (any folder name supported).",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { showPatchFolderDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Select Patch Folder", fontSize = 11.5.sp)
                            }
                            if (patchDirPath.isNotBlank()) {
                                Button(
                                    onClick = {
                                        patchDirPath = ""
                                        prefs.edit().remove("patch_dir").apply()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = CardElevated),
                                    modifier = Modifier.weight(0.6f)
                                ) {
                                    Text("Clear", fontSize = 11.5.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    SectionLabel("VIDEO & PERFORMANCE")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardCrimson, RoundedCornerShape(14.dp))
                            .border(1.dp, BorderGold, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text("Frame Rate Target", color = TextLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("30 FPS", "60 FPS", "Unlocked").forEach { fps ->
                                val active = targetFps == fps
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) AccentCrimson else CardElevated)
                                        .border(1.dp, BorderGold, RoundedCornerShape(8.dp))
                                        .clickable {
                                            targetFps = fps
                                            prefs.edit().putString("target_fps", fps).apply()
                                        }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text(fps, color = TextLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))


                    Spacer(modifier = Modifier.height(14.dp))
                    SectionLabel("MODS & CHEATS (CUSA01715)")

                    CrimsonToggleCard(
                        title = "60 FPS Unlock Patch",
                        subtitle = "Removes 30 FPS cap in God of War III Remastered",
                        checked = patch60Fps,
                        onCheckedChange = {
                            patch60Fps = it
                            prefs.edit().putBoolean("patch_60fps", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "Skip Intro Logos",
                        subtitle = "Speeds up boot directly to the main menu",
                        checked = patchSkipIntro,
                        onCheckedChange = {
                            patchSkipIntro = it
                            prefs.edit().putBoolean("patch_skip_intro", it).apply()
                        }
                    )
                }

                // ==================== TAB 2: SETTINGS ====================
                2 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF332312))
                            .border(1.dp, AccentGold, RoundedCornerShape(14.dp))
                            .clickable { showGameSettings = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("⚙  Advanced Game Settings", color = AccentGold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text("Runtime • Drivers (Turnip Pool) • CPU • Null GPU • Auto-Config", color = TextMuted, fontSize = 11.sp)
                            }
                            Text("›", color = AccentGold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    SectionLabel("GAMEPLAY & DISPLAY")
                    CrimsonToggleCard(
                        title = "Fullscreen Stretch",
                        subtitle = "Off: Centered 16:9 aspect ratio • On: Stretch to fill screen",
                        checked = fullscreenStretch,
                        onCheckedChange = {
                            fullscreenStretch = it
                            prefs.edit().putBoolean("fullscreen_stretch", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "On-Screen Controller",
                        subtitle = "Full DualShock 4 virtual gamepad during landscape gameplay",
                        checked = onScreenControls,
                        onCheckedChange = {
                            onScreenControls = it
                            prefs.edit().putBoolean("on_screen_controls", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "Dual Analog Sticks (L3 / R3)",
                        subtitle = "Show Left & Right virtual thumbsticks on screen",
                        checked = ctrlAnalogSticks,
                        onCheckedChange = {
                            ctrlAnalogSticks = it
                            prefs.edit().putBoolean("ctrl_analog_sticks", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "Real-Time FPS HUD",
                        subtitle = "Show live Vortek presented FPS and frame time badge",
                        checked = showHudOverlay,
                        onCheckedChange = {
                            showHudOverlay = it
                            prefs.edit().putBoolean("show_hud", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "Start With Live Logs Open",
                        subtitle = "Can also be toggled anytime from left slide-out gameplay menu",
                        checked = showLogsFullscreen,
                        onCheckedChange = {
                            showLogsFullscreen = it
                            prefs.edit().putBoolean("show_logs_fullscreen", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    SectionLabel("VULKAN DRIVER")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardCrimson, RoundedCornerShape(14.dp))
                            .border(1.dp, BorderGold, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text("Active: $activeDriverLabel", color = AccentGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    RuntimeEngine.setDriverMode(context, "system")
                                    driverMode = "system"
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (driverMode == "system") AccentCrimson else CardElevated
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Default Vulkan", fontSize = 11.5.sp)
                            }
                            Button(
                                onClick = { turnipPicker.launch("application/zip") },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (driverMode == "turnip") AccentCrimson else CardElevated
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Turnip ZIP", fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                // ==================== TAB 3: ABOUT (Crash & Exit Diagnostics) ====================
                3 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardCrimson, RoundedCornerShape(16.dp))
                            .border(1.dp, BorderGold, RoundedCornerShape(16.dp))
                            .padding(16.dp)
                    ) {
                        Text("GGPS4 EMULATOR", color = AccentGold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("PS4 Compatibility Layer for Android ARM64", color = TextLight, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = listOf(
                                "• Rendering Bridge: Built-in Vortek Vulkan + Turnip Gen8",
                                "• CPU Translation: Box64 ARM64 Dynarec",
                                "• PS4 Core: shadPS4 Runtime Engine",
                                "• Controller: BachataS4-Style Full DualShock 4 Overlay",
                                "• Created by: GG TECH GAMING"
                            ).joinToString(System.lineSeparator()),
                            color = TextMuted,
                            fontSize = 12.sp,
                            lineHeight = 19.sp
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    SectionLabel("DIAGNOSTICS & CRASH LOGS")

                    var showFullCrashLog by remember { mutableStateOf(false) }
                    var crashSaveStatus by remember { mutableStateOf("") }
                    var crashReportData by remember { mutableStateOf("Loading crash diagnostics...") }

                    LaunchedEffect(Unit) {
                        val built = withContext(Dispatchers.IO) {
                            val sb = StringBuilder()
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                                val list = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
                                if (list.isEmpty()) {
                                    sb.append("No previous exit recorded yet\n")
                                } else {
                                    list.forEachIndexed { idxExit, info ->
                                        val rName = when (info.reason) {
                                            1 -> "EXIT_SELF"
                                            2 -> "SIGNALED"
                                            3 -> "LOW_MEMORY (OOM)"
                                            4 -> "CRASH_JAVA"
                                            5 -> "CRASH_NATIVE (.so)"
                                            6 -> "ANR"
                                            7 -> "INITIALIZATION_FAILURE"
                                            8 -> "PERMISSION_CHANGE"
                                            10 -> "USER_REQUESTED"
                                            else -> "REASON_${info.reason}"
                                        }
                                        sb.append("=== Exit #${idxExit + 1} ===\n")
                                        sb.append("Reason: $rName (code=${info.reason}) | status=${info.status} | RSS=${info.rss / 1024}MB\n")
                                        sb.append("Description: ${info.description ?: "none"}\n")
                                        val traceStr = try {
                                            info.traceInputStream?.use { ins ->
                                                val bytes = ins.readBytes()
                                                val printable = bytes.map { b ->
                                                    if (b in 32..126 || b.toInt() == 10 || b.toInt() == 13) b.toInt().toChar() else ' '
                                                }.joinToString("")
                                                val tokens = Regex("[A-Za-z0-9_./+:-]{4,}").findAll(printable).map { it.value }
                                                    .filter { t ->
                                                        t.contains(".so") || t.contains("SIG") || t.contains("SEGV") ||
                                                            t.startsWith("vt_") || t.startsWith("vk") || t.startsWith("Vk") ||
                                                            t.startsWith("tu_") || t.startsWith("ir3_") ||
                                                            t.contains("XWindow") || t.contains("handle", true) ||
                                                            t.contains("abort", true) || t.contains("fault", true) ||
                                                            t.contains("ggps4", true) || t.contains("vortek", true) ||
                                                            t.contains("vulkan", true) || t.contains("freedreno", true) ||
                                                            t.contains("adreno", true) || t.contains("Error", true) ||
                                                            t.contains("Exception", true)
                                                    }
                                                    .distinct().take(120).toList()
                                                "TraceBytes=${bytes.size}\n" + tokens.joinToString("\n")
                                            } ?: "No trace stream"
                                        } catch (e: Exception) { "TraceReadError: ${e.message}" }
                                        sb.append(traceStr).append("\n\n")
                                    }
                                }
                            } else {
                                sb.append("Requires Android 11+\n")
                            }
                            try {
                                val rtDir = RuntimeEngine.getRuntimeDir(context)
                                listOf(
                                    File(rtDir, "bin/user/log/shad_log.txt"),
                                    File(rtDir, "user/log/shad_log.txt"),
                                    File(rtDir, ".local/share/shadPS4/log/shad_log.txt")
                                ).firstOrNull { it.exists() }?.let { sl ->
                                    try {
                                        val proc = Runtime.getRuntime().exec(
                                            arrayOf("logcat", "-d", "-v", "brief", "--pid=${android.os.Process.myPid()}", "Bachata.Vortek.GpuTrack:V", "*:S")
                                        )
                                        val gpuLines = proc.inputStream.bufferedReader().use { it.readLines() }.takeLast(80)
                                        proc.destroy()
                                        sb.append("--- Vortek GpuTrack (last 80 lines) ---\n")
                                        if (gpuLines.isEmpty()) {
                                            sb.append("(no GpuTrack logcat entries)\n\n")
                                        } else {
                                            sb.append(gpuLines.joinToString("\n")).append("\n\n")
                                        }
                                    } catch (e: Throwable) {
                                        sb.append("--- Vortek GpuTrack error: ${e.message} ---\n\n")
                                    }
                                    sb.append("--- shad_log.txt (last 60 lines) ---\n")
                                    sb.append(sl.readLines().takeLast(60).joinToString("\n")).append("\n\n")
                                }
                                val gameDir = File(gamesDirPath)
                                val logFiles = gameDir.walkTopDown().maxDepth(3)
                                    .filter { it.isFile && it.length() < 2_000_000L && (it.name.endsWith(".log", true) || it.name.endsWith(".txt", true)) }
                                    .toList()
                                logFiles.take(3).forEach { lf ->
                                    sb.append("--- File: ${lf.absolutePath} (${lf.length()}B) ---\n")
                                    val tail = lf.readText(Charsets.UTF_8).lines().takeLast(60).joinToString("\n")
                                    sb.append(tail).append("\n\n")
                                }
                            } catch (_: Exception) {}
                            sb.toString().trim()
                        }
                        crashReportData = built
                    }

                    val crashSummaryLine = crashReportData.lines().firstOrNull { it.startsWith("Reason:") }
                        ?: crashReportData.lines().firstOrNull().orEmpty()

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF2A1418))
                            .border(1.dp, Color(0xFFE53935), RoundedCornerShape(14.dp))
                            .clickable { showFullCrashLog = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column {
                            Text("LAST EXIT / CRASH DIAGNOSTIC (Tap for Full Log)", color = Color(0xFFFF8A80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(crashSummaryLine, color = Color.White, fontSize = 11.5.sp)
                            if (crashSaveStatus.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(crashSaveStatus, color = Color(0xFF80CBC4), fontSize = 11.sp)
                            }
                        }
                    }

                    if (showFullCrashLog) {
                        AlertDialog(
                            onDismissRequest = { showFullCrashLog = false },
                            containerColor = CardCrimson,
                            title = { Text("Full Crash & Emulator Log", color = AccentGold) },
                            text = {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    Text(crashReportData, color = TextLight, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(crashReportData))
                                        crashSaveStatus = "Copied full log to clipboard"
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson)
                                ) { Text("Copy Log") }
                            },
                            dismissButton = {
                                Row {
                                    TextButton(onClick = {
                                        try {
                                            val outFile = File(
                                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                                "ggps4_crash_log.txt"
                                            )
                                            outFile.writeText(crashReportData, Charsets.UTF_8)
                                            crashSaveStatus = "Saved: ${outFile.absolutePath}"
                                        } catch (e: Exception) {
                                            crashSaveStatus = "Save failed: ${e.message}"
                                        }
                                        showFullCrashLog = false
                                    }) { Text("Save .txt", color = AccentGold) }
                                    TextButton(onClick = { showFullCrashLog = false }) { Text("Close", color = TextMuted) }


                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // ==================== LEFT 3-LINE SIDEBAR DRAWER ====================
    if (showSidebar) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xAA000000))
                .clickable { showSidebar = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(305.dp)
                    .background(Color(0xFF0B1628))
                    .border(1.dp, Color(0x777DD3FC), RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("GGPS4 Controls & Drivers", color = Color(0xFF7DD3FC), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "✕",
                        color = Color(0xFFBAE6FD),
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showSidebar = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Video & Resolution
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF10203A), RoundedCornerShape(14.dp))
                        .border(1.dp, Color(0x667DD3FC), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("⛶  Video & Resolution", color = Color(0xFF7DD3FC), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("${selectedRes.label}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    RuntimeEngine.resolutionOptions.chunked(3).forEachIndexed { rowIdx, rowOpts ->
                        if (rowIdx > 0) Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowOpts.forEach { opt ->
                                val isSel = selectedRes.label == opt.label
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (isSel) Color(0xFF38BDF8) else Color(0xFF142844))
                                        .border(1.dp, if (isSel) Color(0xFFE0F2FE) else Color(0x557DD3FC), RoundedCornerShape(9.dp))
                                        .clickable {
                                            selectedRes = opt
                                            RuntimeEngine.saveResolution(context, opt)
                                        }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text(
                                        text = opt.label,
                                        color = if (isSel) Color(0xFF082F49) else Color(0xFFBAE6FD),
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Driver & Graphics
                CrimsonActionRow(
                    icon = "◈",
                    title = "Vulkan Driver • $activeDriverLabel",
                    subtitle = "Tap to toggle Built-in System Vulkan vs Custom Turnip",
                    onClick = {
                        val nextMode = if (driverMode == "turnip") "system" else "turnip"
                        RuntimeEngine.setDriverMode(context, nextMode)
                        driverMode = nextMode
                    }
                )
                CrimsonActionRow(
                    icon = "⚙",
                    title = "Import Turnip Driver ZIP",
                    subtitle = "Current Turnip: $turnipName",
                    onClick = {
                        showSidebar = false
                        turnipPicker.launch("application/zip")
                    }
                )

                // Folders
                CrimsonActionRow(
                    icon = "📁",
                    title = "Select Game Folder",
                    subtitle = gamesDirPath,
                    onClick = {
                        showSidebar = false
                        showGameFolderDialog = true
                    }
                )
                CrimsonActionRow(
                    icon = "🧩",
                    title = "Select Patch Folder",
                    subtitle = if (patchDirPath.isNotBlank()) patchDirPath else "Auto-detect (-patch / -UPDATE)",
                    onClick = {
                        showSidebar = false
                        showPatchFolderDialog = true
                    }
                )

                // Inbuilt Runtime status
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF10203A))
                        .border(1.dp, Color(0x667DD3FC), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("⚡ Inbuilt Runtime Engine", color = Color(0xFF7DD3FC), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (runtimeInstalled) "shadPS4 + Box64 Built-in & Ready (Auto)" else "Auto-extracting built-in runtime...",
                            color = Color(0xFFBAE6FD),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
    } // End outer Box


    // ==================== SELECT GAME FOLDER DIALOG ====================
    if (showGameFolderDialog) {
        var tempPath by remember { mutableStateOf(gamesDirPath) }
        AlertDialog(
            onDismissRequest = { showGameFolderDialog = false },
            containerColor = CardCrimson,
            title = { Text("Select Game Folder", color = AccentGold, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Choose root folder containing PS4 games (e.g. /storage/emulated/0/games) or a specific game folder.",
                        color = TextMuted,
                        fontSize = 11.5.sp
                    )
                    Button(
                        onClick = {
                            showGameFolderDialog = false
                            gameFolderPicker.launch(null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CardElevated),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("📂 Browse Device Folders", color = AccentGold, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = tempPath,
                        onValueChange = { tempPath = it },
                        singleLine = true,
                        label = { Text("Or enter path manually", color = TextMuted) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        gamesDirPath = tempPath.trim()
                        prefs.edit().putString("games_dir", gamesDirPath).apply()
                        games = SfoParser.scanGames(File(gamesDirPath))
                        selectedGameIndex = 0
                        showGameFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson)
                ) {
                    Text("Apply", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGameFolderDialog = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }

    // ==================== SELECT PATCH FOLDER DIALOG ====================
    if (showPatchFolderDialog) {
        var tempPatch by remember { mutableStateOf(patchDirPath) }
        AlertDialog(
            onDismissRequest = { showPatchFolderDialog = false },
            containerColor = CardCrimson,
            title = { Text("Select Patch Folder", color = AccentGold, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Pick a specific PS4 patch folder (e.g. CUSA01715-patch gow3) or a directory containing patches. Any folder name works.",
                        color = TextMuted,
                        fontSize = 11.5.sp
                    )
                    Button(
                        onClick = {
                            showPatchFolderDialog = false
                            patchFolderPicker.launch(null)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CardElevated),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("📂 Browse Patch Folder", color = AccentGold, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = tempPatch,
                        onValueChange = { tempPatch = it },
                        singleLine = true,
                        label = { Text("Patch folder path (blank = Auto)", color = TextMuted) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        patchDirPath = tempPatch.trim()
                        prefs.edit().putString("patch_dir", patchDirPath).apply()
                        showPatchFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson)
                ) {
                    Text("Apply", color = Color.White)
                }
            },
            dismissButton = {
                Row {
                    if (patchDirPath.isNotBlank()) {
                        TextButton(onClick = {
                            patchDirPath = ""
                            prefs.edit().remove("patch_dir").apply()
                            showPatchFolderDialog = false
                        }) { Text("Clear", color = Color(0xFFF87171)) }
                    }
                    TextButton(onClick = { showPatchFolderDialog = false }) {
                        Text("Cancel", color = TextMuted)
                    }
                }
            }
        )
    }
}

@Composable
private fun DrawerToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardCrimson, RoundedCornerShape(10.dp))
            .border(1.dp, BorderGold, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextLight, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentCrimson,
                uncheckedThumbColor = AccentGold,
                uncheckedTrackColor = BgObsidian
            )
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = AccentGold,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun CrimsonActionRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardCrimson)
            .border(1.dp, BorderGold, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(icon, color = AccentGold, fontSize = 17.sp)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, color = TextLight, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = TextDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("›", color = AccentGold, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CrimsonToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardCrimson, RoundedCornerShape(12.dp))
            .border(1.dp, BorderGold, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = TextLight, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, color = TextDim, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentCrimson,
                uncheckedThumbColor = AccentGold,
                uncheckedTrackColor = BgObsidian
            )
        )
    }
}

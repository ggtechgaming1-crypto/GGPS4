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
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

private val BgObsidian = Color(0xFF120608)
private val CardCrimson = Color(0xFF1E0B0E)
private val CardElevated = Color(0xFF2B1115)
private val AccentCrimson = Color(0xFFD92332)
private val AccentCrimsonDark = Color(0xFF991B1B)
private val AccentGold = Color(0xFFE6B87D)
private val BorderGold = Color(0xFF5A3826)
private val TextLight = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFFCBD5E1)
private val TextDim = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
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
    val prefs = remember { context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE) }

    var runtimeInstalled by remember { mutableStateOf(RuntimeEngine.isRuntimeInstalled(context)) }
    var driverMode by remember { mutableStateOf(RuntimeEngine.getDriverMode(context)) }
    var turnipName by remember { mutableStateOf(RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported") }
    var statusText by remember {
        mutableStateOf(
            if (runtimeInstalled) "Runtime Ready"
            else "Runtime Missing — Import runtime.zip"
        )
    }

    var gamesDirPath by remember { mutableStateOf(prefs.getString("games_dir", "/storage/emulated/0/games") ?: "/storage/emulated/0/games") }
    var games by remember { mutableStateOf(SfoParser.scanGames(File(gamesDirPath))) }
    var selectedGameIndex by remember { mutableIntStateOf(0) }
    var activeGame by remember { mutableStateOf<Ps4Game?>(null) }
    var currentFrame by remember { mutableStateOf<Bitmap?>(null) }
    val logs = remember { mutableStateListOf<String>() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=HOME, 1=PATCHES, 2=SETTINGS, 3=ABOUT
    var selectedRes by remember { mutableStateOf(RuntimeEngine.getSavedResolution(context)) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showGameSettings by remember { mutableStateOf(false) }
    var turnipRefreshKey by remember { mutableIntStateOf(0) }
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

    // Settings & Patches states
    var targetFps by remember { mutableStateOf(prefs.getString("target_fps", "60 FPS") ?: "60 FPS") }
    var swapRB by remember { mutableStateOf(prefs.getBoolean("swap_rb", false)) }
    var fullscreenStretch by remember { mutableStateOf(prefs.getBoolean("fullscreen_stretch", false)) }
    var onScreenControls by remember { mutableStateOf(prefs.getBoolean("on_screen_controls", true)) }
    var showHudOverlay by remember { mutableStateOf(prefs.getBoolean("show_hud", true)) }
    var showLogsFullscreen by remember { mutableStateOf(prefs.getBoolean("show_logs_fullscreen", false)) }
    var controllerStyle by remember { mutableStateOf(prefs.getString("controller_style", "Actions") ?: "Actions") }
    var patch60Fps by remember { mutableStateOf(prefs.getBoolean("patch_60fps", true)) }
    var patchSkipIntro by remember { mutableStateOf(prefs.getBoolean("patch_skip_intro", true)) }

    // Switch orientation dynamically: Portrait in menus, SensorLandscape ONLY during gameplay
    LaunchedEffect(activeGame != null) {
        activity?.requestedOrientation = if (activeGame != null) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            statusText = "Installing runtime.zip..."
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
        activeGame = game
        RuntimeEngine.launchGame(
            context = context,
            game = game,
            onLog = { line ->
                activity?.runOnUiThread {
                    logs.add(line)
                    if (logs.size > 250) logs.removeAt(0)
                }
            },
            onFrameReady = { bmp ->
                activity?.runOnUiThread {
                    currentFrame = bmp
                }
            },
            onExit = { _ ->
                activity?.runOnUiThread {
                    // Keep logs visible until user presses Stop & Exit or inspect
                }
            }
        )
    }

    // ==================== GAMEPLAY LANDSCAPE VIEW ====================
    if (activeGame != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090405))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(8.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(AccentCrimson, CircleShape)
                        )
                        Text(
                            text = "GGPS4 • ${activeGame!!.title} [${activeGame!!.titleId}] • ${selectedRes.label}",
                            color = AccentGold,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (showLogsFullscreen) AccentCrimson else CardElevated)
                                .border(1.dp, if (showLogsFullscreen) AccentGold else BorderGold, RoundedCornerShape(16.dp))
                                .clickable {
                                    showLogsFullscreen = !showLogsFullscreen
                                    prefs.edit().putBoolean("show_logs_fullscreen", showLogsFullscreen).apply()
                                }
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = if (showLogsFullscreen) "Logs: ON" else "Logs: OFF",
                                color = if (showLogsFullscreen) Color.White else AccentGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(
                            onClick = {
                                RuntimeEngine.stopGame()
                                currentFrame = null
                                activeGame = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Stop & Exit", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Main Vulkan Display Viewport + Optional Fullscreen Logs Overlay
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black, RoundedCornerShape(10.dp))
                        .border(1.dp, BorderGold, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val frame = currentFrame
                    if (frame != null) {
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = "PS4 Vulkan Display",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = if (fullscreenStretch) ContentScale.FillBounds else ContentScale.Fit
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Waiting for Vortek Vulkan Swapchain...",
                                color = AccentGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "${selectedRes.width}×${selectedRes.height} • $activeDriverLabel",
                                color = TextDim,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (showHudOverlay && !showLogsFullscreen) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .background(Color(0xAA120608), RoundedCornerShape(6.dp))
                                .border(1.dp, BorderGold, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "VORTEK • ${selectedRes.label} • $targetFps",
                                color = AccentGold,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    if (showLogsFullscreen) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xF50D0406), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            items(logs) { line ->
                                Text(
                                    text = line,
                                    color = when {
                                        line.contains("ERROR") || line.contains("FATAL") || line.contains("Failed") -> Color(0xFFF87171)
                                        line.contains("WARN") || line.contains("Dialog") -> AccentGold
                                        else -> Color(0xFF4ADE80)
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                if (onScreenControls) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("◀", "▲", "▼", "▶").forEach { btn ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(CardElevated, CircleShape)
                                        .border(1.dp, BorderGold, CircleShape)
                                ) {
                                    Text(btn, color = TextLight, fontSize = 13.sp)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("□", "△", "✕", "○").forEach { btn ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(CardElevated, CircleShape)
                                        .border(1.dp, BorderGold, CircleShape)
                                ) {
                                    Text(btn, color = AccentGold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // ==================== PORTRAIT MAIN MENU (4-TAB CRIMSON & GOLD UI) ====================
    Scaffold(
        containerColor = BgObsidian,
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF18080B))
                    .border(1.dp, BorderGold, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Top App Title Bar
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
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                intent.data = Uri.parse("package:${context.packageName}")
                                context.startActivity(intent)
                            } else {
                                turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "None Imported"
                                games = SfoParser.scanGames(File(gamesDirPath))
                                statusText = if (runtimeInstalled) "Runtime Ready" else "Import runtime.zip"
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("↻ Refresh", color = AccentGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compact Runtime & Driver Status Pill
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

            when (selectedTab) {
                // ==================== TAB 0: HOME ====================
                0 -> {
                    val currentGame = games.getOrNull(selectedGameIndex.coerceIn(0, (games.size - 1).coerceAtLeast(0)))

                    // Selected Game Hero Card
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
                                "Place decrypted PS4 game (eboot.bin) in folder below"
                            },
                            color = AccentGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "📁 $gamesDirPath${if (currentGame != null) "/${currentGame.titleId}" else ""}",
                            color = TextMuted,
                            fontSize = 11.sp,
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

                        // Big Crimson LAUNCH Button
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

                    // Video & Resolution Selector Card (360p - 1080p)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardCrimson, RoundedCornerShape(14.dp))
                            .border(1.dp, BorderGold, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "⛶  Video & Resolution",
                                color = AccentGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${selectedRes.label} (${selectedRes.width}×${selectedRes.height})",
                                color = TextLight,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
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
                                            .background(if (isSel) AccentCrimson else CardElevated)
                                            .border(1.dp, if (isSel) AccentGold else BorderGold, RoundedCornerShape(9.dp))
                                            .clickable {
                                                selectedRes = opt
                                                RuntimeEngine.saveResolution(context, opt)
                                            }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = opt.label,
                                            color = if (isSel) Color.White else TextMuted,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Action Cards matching Reference UI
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

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonActionRow(
                        icon = "📁",
                        title = "Select Game Folder",
                        subtitle = gamesDirPath,
                        onClick = { showFolderDialog = true }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonActionRow(
                        icon = "⚙",
                        title = "Import Turnip Driver ZIP",
                        subtitle = "Current Turnip: $turnipName",
                        onClick = { turnipPicker.launch("application/zip") }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonActionRow(
                        icon = "☁",
                        title = "Import Runtime Package (runtime.zip)",
                        subtitle = if (runtimeInstalled) "Installed & Ready (shadPS4 + Box64)" else "Required: Import runtime.zip",
                        onClick = { zipPicker.launch("application/zip") }
                    )
                }

                // ==================== TAB 1: PATCHES ====================
                1 -> {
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

                    CrimsonToggleCard(
                        title = "Swap Red and Blue (R/B)",
                        subtitle = "Enable if game colors appear inverted on your Vulkan driver",
                        checked = swapRB,
                        onCheckedChange = {
                            swapRB = it
                            prefs.edit().putBoolean("swap_rb", it).apply()
                        }
                    )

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
                    val exitDiagText = remember {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                            val list = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
                            if (list.isEmpty()) "No previous exit recorded yet"
                            else list.joinToString("\n") { info ->
                                val rName = when (info.reason) {
                                    2 -> "SIGNALED"
                                    3 -> "LOW_MEMORY (OOM)"
                                    4 -> "CRASH_JAVA"
                                    5 -> "CRASH_NATIVE (.so)"
                                    6 -> "ANR"
                                    10 -> "USER_REQUESTED"
                                    else -> "REASON_${info.reason}"
                                }
                                val traceLines = try {
                info.traceInputStream?.bufferedReader()?.use { br ->
                    br.lineSequence()
                        .filter { it.contains("backtrace:") || it.trim().startsWith("#0") || it.contains("signal 11") || it.contains("Abort message") }
                        .take(7)
                        .joinToString("\n")
                } ?: ""
            } catch (_: Exception) { "" }
            "• $rName | sig=${info.status} | RSS=${info.rss / 1024}MB | ${info.description ?: "no desc"}" +
                if (traceLines.isNotBlank()) "\n$traceLines" else ""
                            }
                        } else "Requires Android 11+"
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF2A1418))
                            .border(1.dp, Color(0xFFE53935), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column {
                            Text("LAST EXIT / CRASH DIAGNOSTIC", color = Color(0xFFFF8A80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(exitDiagText, color = Color.White, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                                        // --- TAPPABLE FULL CRASH LOG START ---
                    var showFullCrashLog by remember { mutableStateOf(false) }
                    var crashSaveStatus by remember { mutableStateOf("") }
                    var crashReportData by remember { mutableStateOf("Loading crash report...") }
                    val clipboardManager = LocalClipboardManager.current
                    LaunchedEffect(Unit) {
                        val built = withContext(Dispatchers.IO) {
                            val sb = StringBuilder()
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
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
                                                val printable = bytes.map { b -> if (b in 32..126 || b.toInt() == 10 || b.toInt() == 13) b.toInt().toChar() else ' ' }.joinToString("")
                                                val tokens = Regex("[A-Za-z0-9_./+:-]{4,}").findAll(printable).map { it.value }
                                                    .filter { t -> t.contains(".so") || t.contains("SIG") || t.contains("SEGV") || t.contains("ggps4", true) || t.contains("vortek", true) || t.contains("vulkan", true) || t.contains("X11", true) || t.contains("Error", true) || t.contains("Exception", true) }
                                                    .distinct().take(80).toList()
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
                                val gameDir = java.io.File(android.os.Environment.getExternalStorageDirectory(), "games")
                                val logFiles = gameDir.walkTopDown().maxDepth(3).filter { it.isFile && it.length() < 2_000_000L && (it.name.endsWith(".log", true) || it.name.endsWith(".txt", true)) }.toList()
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
                    val crashSummaryLine = crashReportData.lines().firstOrNull { it.startsWith("Reason:") } ?: crashReportData.lines().firstOrNull().orEmpty()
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
                            Text(crashSummaryLine, color = Color.White, fontSize = 11.sp)
                            if (crashSaveStatus.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(crashSaveStatus, color = Color(0xFF80CBC4), fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (showFullCrashLog) {
                        AlertDialog(
                            onDismissRequest = { showFullCrashLog = false },
                            title = { Text("Full Crash & Emulator Log") },
                            text = {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    Text(crashReportData, fontSize = 11.sp)
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    clipboardManager.setText(AnnotatedString(crashReportData))
                                    crashSaveStatus = "Copied full log to clipboard"
                                }) { Text("Copy Log") }
                            },
                            dismissButton = {
                                Row {
                                    TextButton(onClick = {
                                        try {
                                            val outFile = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "ggps4_crash_log.txt")
                                            outFile.writeText(crashReportData, Charsets.UTF_8)
                                            crashSaveStatus = "Saved: ${outFile.absolutePath}"
                                        } catch (e: Exception) {
                                            crashSaveStatus = "Save failed: ${e.message}"
                                        }
                                        showFullCrashLog = false
                                    }) { Text("Save .txt") }
                                    TextButton(onClick = { showFullCrashLog = false }) { Text("Close") }
                                }
                            }
                        )
                    }
                    // --- TAPPABLE FULL CRASH LOG END ---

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
                        subtitle = "Virtual PlayStation buttons during landscape gameplay",
                        checked = onScreenControls,
                        onCheckedChange = {
                            onScreenControls = it
                            prefs.edit().putBoolean("on_screen_controls", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "HUD — Vortek / Resolution Overlay",
                        subtitle = "Show active renderer & resolution badge on top-left of screen",
                        checked = showHudOverlay,
                        onCheckedChange = {
                            showHudOverlay = it
                            prefs.edit().putBoolean("show_hud", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    CrimsonToggleCard(
                        title = "Live Runtime Logs (Fullscreen)",
                        subtitle = "On: Logs cover full screen • Off: Hide logs completely",
                        checked = showLogsFullscreen,
                        onCheckedChange = {
                            showLogsFullscreen = it
                            prefs.edit().putBoolean("show_logs_fullscreen", it).apply()
                        }
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    SectionLabel("CONTROLLER STYLE")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("Actions", "Classic").forEach { style ->
                            val active = controllerStyle == style
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) AccentCrimson else CardCrimson)
                                    .border(1.dp, BorderGold, RoundedCornerShape(10.dp))
                                    .clickable {
                                        controllerStyle = style
                                        prefs.edit().putString("controller_style", style).apply()
                                    }
                                    .padding(vertical = 12.dp)
                            ) {
                                Text(style, color = TextLight, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }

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

                // ==================== TAB 3: ABOUT ====================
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
                                "• Created by: GG TECH GAMING"
                            ).joinToString(System.lineSeparator()),
                            color = TextMuted,
                            fontSize = 12.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }
    }

    // Folder Edit Dialog
    if (showGameSettings) {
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

    if (showFolderDialog) {
        var tempPath by remember { mutableStateOf(gamesDirPath) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            containerColor = CardCrimson,
            title = { Text("PS4 Games Directory", color = AccentGold, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = tempPath,
                    onValueChange = { tempPath = it },
                    singleLine = true,
                    label = { Text("Folder containing CUSAxxxxx", color = TextMuted) }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        gamesDirPath = tempPath.trim()
                        prefs.edit().putString("games_dir", gamesDirPath).apply()
                        games = SfoParser.scanGames(File(gamesDirPath))
                        selectedGameIndex = 0
                        showFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCrimson)
                ) {
                    Text("Apply", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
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
                uncheckedTrackColor = CardElevated
            )
        )
    }
}

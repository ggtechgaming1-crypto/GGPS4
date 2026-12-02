package com.ggtech.ggps4

import android.content.Intent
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Ggps4Screen()
            }
        }
    }
}

@Composable
fun Ggps4Screen() {
    val context = LocalContext.current
    var runtimeInstalled by remember { mutableStateOf(RuntimeEngine.isRuntimeInstalled(context)) }
    var turnipName by remember { mutableStateOf(RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "Auto / System Vulkan") }
    var statusText by remember {
        mutableStateOf(
            if (runtimeInstalled) "Runtime Ready | GPU: $turnipName"
            else "Runtime Missing — Import runtime.zip"
        )
    }
    var gamesDirPath by remember { mutableStateOf("/storage/emulated/0/games") }
    var games by remember { mutableStateOf(SfoParser.scanGames(File(gamesDirPath))) }
    var activeGame by remember { mutableStateOf<Ps4Game?>(null) }
    var selectedRes by remember { mutableStateOf(RuntimeEngine.getSavedResolution(context)) }
    var currentFrame by remember { mutableStateOf<Bitmap?>(null) }
    val logs = remember { mutableStateListOf<String>() }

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
            statusText = "Installing Turnip Gen8 driver..."
            Thread {
                val stream = context.contentResolver.openInputStream(uri)
                if (stream != null) {
                    val res = RuntimeEngine.installTurnipFromStream(context, stream) { msg -> statusText = msg }
                    res.onSuccess { name ->
                        turnipName = name
                        statusText = "Turnip Ready: $name"
                    }.onFailure { err ->
                        statusText = "Turnip Error: ${err.message}"
                    }
                }
            }.start()
        }
    }

    if (activeGame != null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0E17)).padding(10.dp)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GGPS4 | ${activeGame!!.title} [${activeGame!!.titleId}] • ${selectedRes.label}",
                        color = Color(0xFF38BDF8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = {
                            RuntimeEngine.stopGame()
                            currentFrame = null
                            activeGame = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) { Text("Stop & Exit", color = Color.White, fontSize = 12.sp) }
                }
                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.68f)
                        .background(Color.Black, RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val frame = currentFrame
                    if (frame != null) {
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = "PS4 Vulkan Display",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Text(
                            "Waiting for Vortek Vulkan Swapchain...",
                            color = Color(0xFF64748B),
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.weight(0.32f).fillMaxWidth()
                        .background(Color(0xFF05070B), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    items(logs) { line ->
                        Text(
                            text = line,
                            color = if (line.contains("ERROR") || line.contains("FATAL")) Color(0xFFF87171) else Color(0xFF4ADE80),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("◀", "▲", "▼", "▶").forEach { btn ->
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).background(Color(0xFF1E293B), CircleShape)) {
                                Text(btn, color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("□", "△", "✕", "○").forEach { btn ->
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).background(Color(0xFF1E293B), CircleShape)) {
                                Text(btn, color = Color(0xFF38BDF8), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A)).padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("GGPS4 Emulator", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(statusText, color = if (runtimeInstalled) Color(0xFF4ADE80) else Color(0xFFFBBF24), fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        intent.data = Uri.parse("package:${context.packageName}")
                        context.startActivity(intent)
                    } else {
                        turnipName = RuntimeEngine.getInstalledTurnipDriver(context)?.name ?: "Auto / System Vulkan"
                        games = SfoParser.scanGames(File(gamesDirPath))
                        statusText = "Runtime Ready | GPU: $turnipName"
                    }
                }) { Text("Refresh", fontSize = 11.sp) }
                OutlinedButton(onClick = { turnipPicker.launch("application/zip") }) {
                    Text("Turnip ZIP", fontSize = 11.sp)
                }
                Button(onClick = { zipPicker.launch("application/zip") }) {
                    Text("runtime.zip", fontSize = 11.sp)
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = gamesDirPath,
            onValueChange = { gamesDirPath = it; games = SfoParser.scanGames(File(it)) },
            label = { Text("PS4 Games Directory (containing eboot.bin)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (games.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No decrypted PS4 games found in $gamesDirPath\nPlace game folder containing eboot.bin & sce_sys/param.sfo", color = Color.Gray, fontSize = 13.sp)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF111827), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "Display Resolution: ${selectedRes.label} (${selectedRes.width}x${selectedRes.height})",
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                RuntimeEngine.resolutionOptions.chunked(3).forEachIndexed { rowIdx, rowOptions ->
                    if (rowIdx > 0) Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowOptions.forEach { opt ->
                            val isSelected = selectedRes.label == opt.label
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .background(
                                        if (isSelected) Color(0xFF0284C7) else Color(0xFF1E293B),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0xFF38BDF8) else Color(0xFF334155),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable {
                                        selectedRes = opt
                                        RuntimeEngine.saveResolution(context, opt)
                                    }
                                    .padding(vertical = 7.dp)
                            ) {
                                Text(
                                    text = opt.label,
                                    color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(games) { game ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            logs.clear()
                            currentFrame = null
                            activeGame = game
                            RuntimeEngine.launchGame(
                                context = context,
                                game = game,
                                onLog = { line -> logs.add(line) },
                                onFrameReady = { bmp -> currentFrame = bmp },
                                onExit = {}
                            )
                        },
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(game.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("${game.titleId} • ${game.gameDir.absolutePath}", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            }
                            Text("PLAY ▶", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

package com.ggtech.ggps4

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
    var statusText by remember { mutableStateOf(if (runtimeInstalled) "Runtime Ready (ARM64 + FEX + Vulkan)" else "Runtime Missing — Import runtime.zip") }
    var gamesDirPath by remember { mutableStateOf("/storage/emulated/0/games") }
    var games by remember { mutableStateOf(SfoParser.scanGames(File(gamesDirPath))) }
    var activeGame by remember { mutableStateOf<Ps4Game?>(null) }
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

    if (activeGame != null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0E17)).padding(12.dp)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "GGPS4 Core | ${activeGame!!.title} [${activeGame!!.titleId}]",
                        color = Color(0xFF38BDF8),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Button(
                        onClick = { RuntimeEngine.stopGame(); activeGame = null },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                    ) { Text("Stop & Exit", color = Color.White, fontSize = 12.sp) }
                }
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth()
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
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("◀", "▲", "▼", "▶").forEach { btn ->
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).background(Color(0xFF1E293B), CircleShape)) {
                                Text(btn, color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("□", "△", "✕", "○").forEach { btn ->
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp).background(Color(0xFF1E293B), CircleShape)) {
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
            Column {
                Text("GGPS4 Emulator", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(statusText, color = if (runtimeInstalled) Color(0xFF4ADE80) else Color(0xFFFBBF24), fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                        intent.data = Uri.parse("package:${context.packageName}")
                        context.startActivity(intent)
                    } else {
                        games = SfoParser.scanGames(File(gamesDirPath))
                    }
                }) { Text("Storage / Refresh", fontSize = 12.sp) }
                Button(onClick = { zipPicker.launch("application/zip") }) {
                    Text("Import runtime.zip", fontSize = 12.sp)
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(games) { game ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            logs.clear()
                            activeGame = game
                            RuntimeEngine.launchGame(context, game, { line -> logs.add(line) }, {})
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

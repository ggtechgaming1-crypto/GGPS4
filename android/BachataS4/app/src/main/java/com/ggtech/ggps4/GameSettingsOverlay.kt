package com.ggtech.ggps4

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val GsBgTop = Color(0xFF1A120A)
private val GsBgBottom = Color(0xFF0E0906)
private val GsCard = Color(0xFF241A10)
private val GsCardActive = Color(0xFF332312)
private val GsGold = Color(0xFFD99B43)
private val GsGoldDim = Color(0xFF6B4C22)
private val GsGreen = Color(0xFF4ADE80)
private val GsText = Color(0xFFF8F5F0)
private val GsMuted = Color(0xFFB5A796)

@Composable
fun GameSettingsOverlay(
    context: Context,
    game: Ps4Game?,
    onImportTurnipClick: () -> Unit,
    turnipRefreshKey: Int,
    onClose: () -> Unit
) {
    val titleId = game?.titleId ?: "global"
    var cfg by remember(titleId) { mutableStateOf(GameConfigManager.loadConfig(context, titleId)) }
    var activeSection by remember { mutableIntStateOf(0) } // 0=Runtime, 1=Drivers, 2=CPU, 3=Display, 4=Patches
    var runtimeFilter by remember { mutableStateOf("All") }
    var vortekVramMb by remember { mutableIntStateOf(RuntimeEngine.getVortekMemoryMb(context)) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var driverMode by remember { mutableStateOf(RuntimeEngine.getDriverMode(context)) }
    var drivers by remember(turnipRefreshKey) { mutableStateOf(GameConfigManager.listTurnipDrivers(context)) }
    var activeTurnipId by remember(turnipRefreshKey) { mutableStateOf(GameConfigManager.getActiveTurnipId(context)) }

    fun updateCfg(newCfg: GameConfig) {
        cfg = newCfg
        GameConfigManager.saveConfig(context, titleId, newCfg)
    }

    val isLandscape = LocalConfiguration.current.screenWidthDp >= 600
    val sections = listOf("Runtime", "Drivers", "CPU", "Display", "Patches")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(GsBgTop, GsBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Clean Responsive Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF2B2219))
                        .border(1.dp, Color(0xFF4A3B2A), RoundedCornerShape(20.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text("← Back", color = GsText, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Game Settings",
                        color = GsText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (game != null) {
                        Text(
                            "${game.title} (${game.titleId})",
                            color = GsMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(GsGold.copy(alpha = 0.2f))
                        .border(1.dp, GsGold, RoundedCornerShape(20.dp))
                        .clickable {
                            val preset = GameConfigManager.applyAutoConfig(context, titleId)
                            cfg = preset
                            statusBanner = "Auto-Config applied for ${game?.titleId ?: "Global"} (Safe Boot)"
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text("⚡ Auto", color = GsGold, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }

            if (statusBanner != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    statusBanner!!,
                    color = GsGreen,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(GsGreen.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            if (!isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sections.forEachIndexed { idx, label ->
                        val selected = activeSection == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) GsCardActive else Color(0xFF1F160E))
                                .border(1.dp, if (selected) GsGold else Color(0xFF3A2B1D), RoundedCornerShape(12.dp))
                                .clickable { activeSection = idx }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                label,
                                color = if (selected) GsGold else GsMuted,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (isLandscape) {
                    Column(
                        modifier = Modifier
                            .width(136.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sections.forEachIndexed { idx, label ->
                            val selected = activeSection == idx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) GsCardActive else Color.Transparent)
                                    .clickable { activeSection = idx }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (selected) GsGold else Color.Transparent)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    label,
                                    color = if (selected) GsText else GsMuted,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(Color(0xFF36281A))
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (activeSection) {
                        0 -> {
                            // Manual VRAM / Device Memory Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GsCard)
                                    .border(1.dp, GsGoldDim, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Manual VRAM / Device Memory", color = GsText, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        Text("Default 6144 MB (6 GB) • Adjust manually if game hits OOM", color = GsMuted, fontSize = 11.sp)
                                    }
                                    Text("${vortekVramMb} MB", color = GsGold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(2048, 4096, 6144, 8192, 10240, 12288).forEach { mb ->
                                        val sel = vortekVramMb == mb
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) GsGold.copy(alpha = 0.35f) else Color(0xFF2B2016))
                                                .border(1.dp, if (sel) GsGold else Color(0xFF453626), RoundedCornerShape(8.dp))
                                                .clickable {
                                                    vortekVramMb = mb
                                                    RuntimeEngine.setVortekMemoryMb(context, mb)
                                                    statusBanner = "VRAM limit set to $mb MB (${mb / 1024} GB)"
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text("${mb / 1024} GB", color = if (sel) GsGold else GsText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF2B2016))
                                            .border(1.dp, GsGoldDim, RoundedCornerShape(8.dp))
                                            .clickable {
                                                val next = (vortekVramMb - 512).coerceAtLeast(1024)
                                                vortekVramMb = next
                                                RuntimeEngine.setVortekMemoryMb(context, next)
                                                statusBanner = "VRAM limit set to $next MB"
                                            }
                                            .padding(vertical = 6.dp)
                                    ) {
                                        Text("− 512 MB", color = GsText, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF2B2016))
                                            .border(1.dp, GsGoldDim, RoundedCornerShape(8.dp))
                                            .clickable {
                                                val next = (vortekVramMb + 512).coerceAtMost(16384)
                                                vortekVramMb = next
                                                RuntimeEngine.setVortekMemoryMb(context, next)
                                                statusBanner = "VRAM limit set to $next MB"
                                            }
                                            .padding(vertical = 6.dp)
                                    ) {
                                        Text("+ 512 MB", color = GsGold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            // Runtime Filter Pills
                            val filters = listOf("All", "Audio", "Debug", "GPU", "General")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                filters.forEach { f ->
                                    val sel = runtimeFilter == f
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(if (sel) GsGold.copy(alpha = 0.35f) else Color(0xFF2A2016))
                                            .border(1.dp, if (sel) GsGold else Color(0xFF453626), RoundedCornerShape(20.dp))
                                            .clickable { runtimeFilter = f }
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Text(f, color = if (sel) GsGold else GsMuted, fontSize = 12.sp)
                                    }
                                }
                            }

                            if (runtimeFilter == "All" || runtimeFilter == "Audio") {
                                SettingChoiceCard(
                                    title = "Audio Backend",
                                    keyName = "Audio.audio_backend",
                                    description = "Controls shadPS4 audio backend.",
                                    options = listOf("SDL", "OpenAL"),
                                    selected = cfg.audioBackend,
                                    onSelect = { updateCfg(cfg.copy(audioBackend = it)) }
                                )
                            }
                            if (runtimeFilter == "All" || runtimeFilter == "General") {
                                SettingBoolCard(
                                    title = "DevKit Mode",
                                    keyName = "General.isDevKit",
                                    description = "Emulate PS4 DevKit memory/features.",
                                    checked = cfg.isDevKit,
                                    onToggle = { updateCfg(cfg.copy(isDevKit = it)) }
                                )
                            }
                            if (runtimeFilter == "All" || runtimeFilter == "GPU") {
                                SettingBoolCard(
                                    title = "Copy GPU Buffers",
                                    keyName = "GPU.copyGPUBuffers",
                                    description = "Enable GPU buffer readback/copy path.",
                                    checked = cfg.copyGPUBuffers,
                                    onToggle = { updateCfg(cfg.copy(copyGPUBuffers = it)) }
                                )
                                SettingBoolCard(
                                    title = "GPU Readbacks",
                                    keyName = "GPU.readbacks",
                                    description = "Read back GPU memory to CPU (slower, fixes some renders).",
                                    checked = cfg.readbacks,
                                    onToggle = { updateCfg(cfg.copy(readbacks = it)) }
                                )
                                SettingBoolCard(
                                    title = "Null GPU",
                                    keyName = "GPU.nullGpu",
                                    description = "Disable GPU rendering for boot debugging.",
                                    checked = cfg.nullGpu,
                                    onToggle = { updateCfg(cfg.copy(nullGpu = it)) }
                                )
                            }
                            if (runtimeFilter == "All" || runtimeFilter == "Debug") {
                                SettingChoiceCard(
                                    title = "Log Type",
                                    keyName = "Debug.logType",
                                    description = "Sync flushes crash logs immediately.",
                                    options = listOf("sync", "async"),
                                    selected = cfg.logType,
                                    onSelect = { updateCfg(cfg.copy(logType = it)) }
                                )
                            }
                        }

                        1 -> {
                            Text("GRAPHICS DRIVERS", color = GsMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)

                            // Runtime Mode Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(GsCard)
                                    .border(1.dp, Color(0xFF423222), RoundedCornerShape(14.dp))
                                    .padding(14.dp)
                            ) {
                                Text("Runtime", color = GsText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("GLIBC", "NATIVE BIONIC").forEach { mode ->
                                        val sel = cfg.runtimeMode == mode
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(if (sel) GsGold.copy(alpha = 0.25f) else Color(0xFF2D231A))
                                                .border(1.dp, if (sel) GsGold else Color(0xFF4A3A2A), RoundedCornerShape(20.dp))
                                                .clickable { updateCfg(cfg.copy(runtimeMode = mode)) }
                                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text(mode, color = if (sel) GsText else GsMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            // Import Vulkan Driver Card
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(GsCard)
                                    .border(1.dp, Color(0xFF423222), RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Import Vulkan driver", color = GsText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Choose a Turnip driver ZIP. Select it below to activate.",
                                        color = GsMuted,
                                        fontSize = 12.sp
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(GsGold.copy(alpha = 0.2f))
                                        .border(1.dp, GsGold, RoundedCornerShape(20.dp))
                                        .clickable { onImportTurnipClick() }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text("CHOOSE ZIP", color = GsText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // System Vulkan Card
                            val isSysActive = driverMode == "system"
                            DriverListCard(
                                name = "System Vulkan Driver",
                                active = isSysActive,
                                onSelect = {
                                    RuntimeEngine.setDriverMode(context, "system")
                                    driverMode = "system"
                                }
                            )

                            // Imported Turnip Drivers
                            drivers.forEach { drv ->
                                val isActive = driverMode == "turnip" && (activeTurnipId == drv.id || (activeTurnipId.isEmpty() && drivers.firstOrNull()?.id == drv.id))
                                DriverListCard(
                                    name = drv.displayName,
                                    active = isActive,
                                    onSelect = {
                                        GameConfigManager.setActiveTurnipDriver(context, drv)
                                        driverMode = "turnip"
                                        activeTurnipId = drv.id
                                    }
                                )
                            }
                        }

                        2 -> {
                            Text("CPU / BOX64 DYNAREC", color = GsMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            SettingChoiceCard(
                                title = "Dynarec BigBlock",
                                keyName = "BOX64_DYNAREC_BIGBLOCK",
                                description = "0 = Safe (recommended for GOW3), 1 = Fast.",
                                options = listOf("0", "1", "2"),
                                selected = cfg.box64BigBlock.toString(),
                                onSelect = { updateCfg(cfg.copy(box64BigBlock = it.toInt())) }
                            )
                            SettingChoiceCard(
                                title = "Dynarec StrongMem",
                                keyName = "BOX64_DYNAREC_STRONGMEM",
                                description = "Higher values improve multithread stability.",
                                options = listOf("0", "1", "2", "3"),
                                selected = cfg.box64StrongMem.toString(),
                                onSelect = { updateCfg(cfg.copy(box64StrongMem = it.toInt())) }
                            )
                            SettingChoiceCard(
                                title = "Dynarec SafeFlags",
                                keyName = "BOX64_DYNAREC_SAFEFLAGS",
                                description = "2 = Maximum compatibility.",
                                options = listOf("0", "1", "2"),
                                selected = cfg.box64SafeFlags.toString(),
                                onSelect = { updateCfg(cfg.copy(box64SafeFlags = it.toInt())) }
                            )
                        }

                        3 -> {
                            Text("DISPLAY", color = GsMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            SettingChoiceCard(
                                title = "Resolution",
                                keyName = "GPU.screenWidth / screenHeight",
                                description = "Internal render resolution.",
                                options = RuntimeEngine.resolutionOptions.map { it.label },
                                selected = cfg.resLabel,
                                onSelect = { updateCfg(cfg.copy(resLabel = it)) }
                            )
                            SettingChoiceCard(
                                title = "VBlank Divider",
                                keyName = "GPU.vblankDivider",
                                description = "1 = 60Hz, 2 = 30Hz.",
                                options = listOf("1", "2", "4"),
                                selected = cfg.vblankDivider.toString(),
                                onSelect = { updateCfg(cfg.copy(vblankDivider = it.toInt())) }
                            )
                        }

                        4 -> {
                            Text("GAME PATCHES", color = GsMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            SettingBoolCard(
                                title = "60 FPS Unlock",
                                keyName = "Patch.60fps",
                                description = "Unlock framerate cap where supported.",
                                checked = cfg.patch60Fps,
                                onToggle = { updateCfg(cfg.copy(patch60Fps = it)) }
                            )
                            SettingBoolCard(
                                title = "Disable Motion Blur",
                                keyName = "Patch.noMotionBlur",
                                description = "Improves clarity and performance on mobile GPU.",
                                checked = cfg.patchNoMotionBlur,
                                onToggle = { updateCfg(cfg.copy(patchNoMotionBlur = it)) }
                            )
                            SettingBoolCard(
                                title = "Skip Intro Logos",
                                keyName = "Patch.skipIntro",
                                description = "Skip startup video sequence when available.",
                                checked = cfg.patchSkipIntro,
                                onToggle = { updateCfg(cfg.copy(patchSkipIntro = it)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun DriverListCard(name: String, active: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) GsCardActive else GsCard)
            .border(1.dp, if (active) GsGold else Color(0xFF423222), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            name,
            color = GsText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(10.dp))
        if (active) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(GsGreen.copy(alpha = 0.14f))
                    .border(1.dp, GsGreen.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text("✓ ACTIVE", color = GsGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(GsGold.copy(alpha = 0.18f))
                    .border(1.dp, GsGoldDim, RoundedCornerShape(20.dp))
                    .clickable { onSelect() }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text("SELECT", color = GsText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SettingChoiceCard(
    title: String,
    keyName: String,
    description: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GsCard)
            .border(1.dp, Color(0xFF423222), RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Text(title, color = GsText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(keyName, color = GsGold.copy(alpha = 0.85f), fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text(description, color = GsMuted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { opt ->
                val sel = opt == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (sel) GsGold.copy(alpha = 0.35f) else Color(0xFF2D231A))
                        .border(1.dp, if (sel) GsGold else Color(0xFF4A3A2A), RoundedCornerShape(20.dp))
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(opt, color = if (sel) GsText else GsMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SettingBoolCard(
    title: String,
    keyName: String,
    description: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    SettingChoiceCard(
        title = title,
        keyName = keyName,
        description = description,
        options = listOf("OFF", "ON"),
        selected = if (checked) "ON" else "OFF",
        onSelect = { onToggle(it == "ON") }
    )
}

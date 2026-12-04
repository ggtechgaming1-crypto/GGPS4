package com.ggtech.ggps4

import org.bachatas4.xserver.xserver.XKeycode

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.system.Os
import com.winlator.xenvironment.components.VortekRendererComponent
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

object RuntimeEngine {

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var vortekServer: VortekRendererComponent? = null

    @Volatile
    private var embeddedX11: EmbeddedX11Server? = null

    fun getRuntimeDir(context: Context): File =
        File(context.filesDir, "runtime").apply { mkdirs() }

    fun isRuntimeInstalled(context: Context): Boolean {
        val root = getRuntimeDir(context)
        return File(root, "host/box64").exists() && File(root, "bin/shadps4").exists()
    }

            data class ResolutionOption(val label: String, val width: Int, val height: Int)

    val resolutionOptions = listOf(
        ResolutionOption("360p", 640, 360),
        ResolutionOption("480p", 854, 480),
        ResolutionOption("540p", 960, 540),
        ResolutionOption("720p", 1280, 720),
        ResolutionOption("900p", 1600, 900),
        ResolutionOption("1080p", 1920, 1080)
    )

    fun getSavedResolution(context: Context): ResolutionOption {
        val saved = context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
            .getString("res_label", "720p") ?: "720p"
        return resolutionOptions.find { it.label == saved } ?: resolutionOptions[3]
    }

    fun saveResolution(context: Context, option: ResolutionOption) {
        context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
            .edit().putString("res_label", option.label).apply()
    }

    private fun applyResolutionToShadPs4Config(runtimeRoot: File, width: Int, height: Int) {
        val targets = listOf(
            File(runtimeRoot, ".config/shadPS4/config.toml"),
            File(runtimeRoot, ".local/share/shadPS4/config.toml"),
            File(runtimeRoot, "user/config.toml")
        )
        for (cfg in targets) {
            try {
                if (!cfg.exists()) continue
                val lines = cfg.readLines()
                if (lines.size < 25) {
                    cfg.delete()
                    continue
                }
                var txt = cfg.readText()
                txt = Regex("""(?m)^screenWidth\s*=\s*\d+""").replace(txt, "screenWidth = $width")
                txt = Regex("""(?m)^screenHeight\s*=\s*\d+""").replace(txt, "screenHeight = $height")
                txt = Regex("""(?m)^copyGPUBuffers\s*=\s*(true|false)""").replace(txt, "copyGPUBuffers = false")
                txt = Regex("""(?m)^vkValidationCore\s*=\s*(true|false)""").replace(txt, "vkValidationCore = false")
                cfg.writeText(txt)
            } catch (_: Exception) {}
        }
    }

    fun getVortekMemoryMb(context: Context): Int {
        val prefs = context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
        return prefs.getInt("vortek_vram_mb", 6144).coerceIn(1024, 16384)
    }

    fun setVortekMemoryMb(context: Context, mb: Int) {
        val prefs = context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
        prefs.edit().putInt("vortek_vram_mb", mb.coerceIn(1024, 16384)).apply()
    }

    fun getDriverMode(context: Context): String {
        return context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
            .getString("driver_mode", "system") ?: "system"
    }

    fun setDriverMode(context: Context, mode: String) {
        context.getSharedPreferences("ggps4_prefs", Context.MODE_PRIVATE)
            .edit().putString("driver_mode", mode).apply()
    }

    fun getInstalledTurnipDriver(context: Context): File? {
        GameConfigManager.getActiveTurnipFile(context)?.let { return it }
        val turnipDir = File(getRuntimeDir(context), "turnip")
        val so = turnipDir.listFiles()?.firstOrNull { it.name.endsWith(".so") && it.length() > 1024 }
        if (so != null) return so

        val searchDirs = listOf(
            File("/storage/emulated/0/Download/Telegram"),
            File("/storage/emulated/0/Download")
        )
        for (dir in searchDirs) {
            if (!dir.exists() || !dir.canRead()) continue
            val zipFile = dir.listFiles()
                ?.filter {
                    it.isFile && it.name.endsWith(".zip", ignoreCase = true) &&
                        it.length() in 500_000L..60_000_000L &&
                        (it.name.contains("turnip", true) ||
                            it.name.contains("gen8", true) ||
                            it.name.contains("adreno", true) ||
                            it.name.contains("freedreno", true))
                }
                ?.maxByOrNull { it.lastModified() }
            if (zipFile != null) {
                try {
                    FileInputStream(zipFile).use { fis ->
                        installTurnipFromStream(context, fis) {}
                    }
                    return turnipDir.listFiles()?.firstOrNull { it.name.endsWith(".so") }
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    fun installTurnipFromStream(
        context: Context,
        input: InputStream,
        onProgress: (String) -> Unit
    ): Result<String> = runCatching {
        val turnipDir = File(getRuntimeDir(context), "turnip").apply {
            deleteRecursively()
            mkdirs()
        }
        var extractedName: String? = null
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".so")) {
                    val baseName = File(entry.name).name
                    val outFile = File(turnipDir, baseName)
                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                    outFile.setExecutable(true, false)
                    extractedName = baseName
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val finalName = extractedName ?: throw IllegalStateException("No .so Vulkan driver found in Turnip ZIP")
        onProgress("Turnip driver ready: $finalName")
        finalName
    }

    fun installRuntimeFromStream(
        context: Context,
        input: InputStream,
        onProgress: (String) -> Unit
    ): Result<Unit> = runCatching {
        val targetDir = getRuntimeDir(context)
        val savedTurnip = File(targetDir, "turnip").listFiles()?.firstOrNull { it.name.endsWith(".so") }
        val turnipBackup = savedTurnip?.readBytes()
        val turnipName = savedTurnip?.name

        onProgress("Cleaning old runtime files...")
        targetDir.deleteRecursively()
        targetDir.mkdirs()

        if (turnipBackup != null && turnipName != null) {
            val restored = File(targetDir, "turnip/$turnipName").apply { parentFile?.mkdirs() }
            restored.writeBytes(turnipBackup)
            restored.setExecutable(true, false)
        }

        val symlinks = mutableListOf<Pair<File, String>>()
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null) {
                val outFile = File(targetDir, entry.name)
                if (!outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                    throw SecurityException("Invalid zip path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    if (entry.name.endsWith(".symlink")) {
                        val linkTarget = zis.readBytes().toString(Charsets.UTF_8).trim()
                        val realLink = File(outFile.parentFile, outFile.name.removeSuffix(".symlink"))
                        symlinks.add(realLink to linkTarget)
                    } else {
                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        outFile.setExecutable(true, false)
                    }
                }
                count++
                if (count % 150 == 0) onProgress("Extracting runtime files ($count)...")
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        for ((linkFile, target) in symlinks) {
            try {
                if (linkFile.exists()) linkFile.delete()
                Os.symlink(target, linkFile.absolutePath)
            } catch (_: Exception) {
            }
        }
        ensureRuntimeLinks(context, targetDir)
        patchHostSeccompSyscalls(targetDir)
        onProgress("Runtime ready.")
    }

    fun importRuntimeZip(
        context: Context,
        zipUri: Uri,
        onProgress: (String) -> Unit
    ) {
        val input = context.contentResolver.openInputStream(zipUri)
            ?: throw IllegalStateException("Cannot open selected runtime.zip")
        installRuntimeFromStream(context, input, onProgress).getOrThrow()
    }

    private fun patchHostSeccompSyscalls(runtimeRoot: File): String {
        val targets = listOf(
            File(runtimeRoot, "host/libc.so.6"),
            File(runtimeRoot, "host/ld-linux-aarch64.so.1"),
            File(runtimeRoot, "host/box64")
        )
        val blockedMovs = setOf(
            0xd2800b88.toInt(),
            0xd28024a8.toInt(),
            0xd2803528.toInt(),
            0xd2803648.toInt(),
            0xd2803668.toInt(),
            0xd28036a8.toInt(),
            0xd28036e8.toInt()
        )
        val svc0 = 0xd4000001.toInt()
        val movX0NegEnosys = 0x928004a0.toInt()
        val report = mutableListOf<String>()

        for (file in targets) {
            if (!file.exists() || !file.isFile) continue
            try {
                val bytes = file.readBytes()
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val wordCount = bytes.size / 4
                var patched = 0

                for (i in 0 until wordCount) {
                    val insn = buf.getInt(i * 4)
                    if (insn in blockedMovs) {
                        val maxWord = minOf(wordCount - 1, i + 8)
                        for (j in (i + 1)..maxWord) {
                            if (buf.getInt(j * 4) == svc0) {
                                buf.putInt(j * 4, movX0NegEnosys)
                                patched++
                                break
                            }
                        }
                    }
                }
                if (patched > 0) {
                    file.writeBytes(bytes)
                    file.setExecutable(true, false)
                    report.add("${file.name}=$patched")
                }
            } catch (e: Exception) {
                report.add("${file.name}=ERR(${e.message})")
            }
        }
        return if (report.isEmpty()) "0" else report.joinToString(", ")
    }

    private fun installBundledShadPs4(context: Context, runtimeRoot: File): String {
        val binDir = File(runtimeRoot, "bin").apply { mkdirs() }
        val dstBin = File(binDir, "shadps4")
        val stampFile = File(binDir, "shadps4.sha256")
        return try {
            val expectedSha = context.assets.open("shadps4/shadps4.sha256").bufferedReader().use { it.readText().trim() }
            val currentSha = if (stampFile.exists()) stampFile.readText().trim() else ""
            if (dstBin.exists() && expectedSha.isNotEmpty() && currentSha == expectedSha) {
                dstBin.setExecutable(true, false)
                "Updated shadPS4 (FIOS2 LLE+HLE ready)"
            } else {
                val tmpBin = File(binDir, "shadps4.tmp")
                context.assets.open("shadps4/shadps4.zbin").use { raw ->
                    java.util.zip.GZIPInputStream(raw).use { gz ->
                        FileOutputStream(tmpBin).use { out ->
                            gz.copyTo(out, 65536)
                        }
                    }
                }
                tmpBin.setExecutable(true, false)
                if (dstBin.exists()) dstBin.delete()
                tmpBin.renameTo(dstBin)
                dstBin.setExecutable(true, false)
                stampFile.writeText(expectedSha)
                "Upgraded shadPS4 core (${dstBin.length() / (1024 * 1024)} MB, FIOS2 LLE+HLE)"
            }
        } catch (e: Exception) {
            "Bundled shadPS4 skipped (${e.message})"
        }
    }

    private fun installBundledVortekClient(context: Context, runtimeRoot: File): File {
        val hostLibDir = File(runtimeRoot, "host/lib").apply { mkdirs() }
        val vortekSo = File(hostLibDir, "libvulkan_vortek.so")
        try {
            context.assets.open("vortek/libvulkan_vortek.so").use { input ->
                FileOutputStream(vortekSo).use { output -> input.copyTo(output) }
            }
            vortekSo.setExecutable(true, false)
        } catch (_: Exception) {
        }

        val icdFile = File(runtimeRoot, "host/vulkan/icd.d/vortek.json").apply {
            parentFile?.mkdirs()
        }
        icdFile.writeText(
            """
            {
              "file_format_version": "1.0.0",
              "ICD": {
                "library_path": "${vortekSo.absolutePath}",
                "api_version": "1.3.0"
              }
            }
            """.trimIndent()
        )
        return icdFile
    }

    private fun ensureRuntimeLinks(context: Context, runtimeRoot: File) {
        val hostDir = File(runtimeRoot, "host")
        val libX64Dir = File(runtimeRoot, "lib/x86_64-linux-gnu")
        val lib64Dir = File(runtimeRoot, "lib64").apply { mkdirs() }

        val hostLinks = mapOf(
            "libX11.so.6" to "libX11.so.6.4.0",
            "libX11.so" to "libX11.so.6",
            "libXau.so.6" to "libXau.so.6.0.0",
            "libXdmcp.so.6" to "libXdmcp.so.6.0.0",
            "libXext.so.6" to "libXext.so.6.4.0",
            "libXfixes.so.3" to "libXfixes.so.3.1.0",
            "libXi.so.6" to "libXi.so.6.1.0",
            "libXrandr.so.2" to "libXrandr.so.2.2.0",
            "libXrender.so.1" to "libXrender.so.1.3.0",
            "libXcursor.so.1" to "libXcursor.so.1.0.2",
            "libXss.so.1" to "libXss.so.1.0.0",
            "libX11-xcb.so.1" to "libX11-xcb.so.1.0.0"
        )
        for ((linkName, targetName) in hostLinks) {
            val link = File(hostDir, linkName)
            val target = File(hostDir, targetName)
            if (!link.exists() && target.exists()) {
                try { Os.symlink(targetName, link.absolutePath) } catch (_: Exception) {}
            }
        }

        val ld64 = File(lib64Dir, "ld-linux-x86-64.so.2")
        if (!ld64.exists() && File(libX64Dir, "ld-linux-x86-64.so.2").exists()) {
            try { Os.symlink("../lib/x86_64-linux-gnu/ld-linux-x86-64.so.2", ld64.absolutePath) } catch (_: Exception) {}
        }
        val vkSo = File(libX64Dir, "libvulkan.so.1")
        if (!vkSo.exists() && File(libX64Dir, "libvulkan.so.1.4.350").exists()) {
            try { Os.symlink("libvulkan.so.1.4.350", vkSo.absolutePath) } catch (_: Exception) {}
        }
        val binDir = File(runtimeRoot, "bin").apply { mkdirs() }
        val zenityShim = File(binDir, "zenity")
        zenityShim.writeText("#!/system/bin/sh\necho \"[shadPS4-Dialog] $@\" >&2\nexit 0\n")
        zenityShim.setExecutable(true, false)
        installBundledVortekClient(context, runtimeRoot)
    }

    fun sendKey(keycode: XKeycode, pressed: Boolean) {
        val srv = embeddedX11 ?: return
        if (pressed) srv.injectKeyPress(keycode) else srv.injectKeyRelease(keycode)
    }

    fun launchGame(
        context: Context,
        game: Ps4Game,
        patchDirPath: String? = null,
        onLog: (String) -> Unit,
        onFrameReady: (Bitmap) -> Unit = {},
        onExit: (Int) -> Unit
    ) {
        stopGame()
        val runtimeRoot = getRuntimeDir(context)
        ensureRuntimeLinks(context, runtimeRoot)
        val patchSummary = patchHostSeccompSyscalls(runtimeRoot)
        val vortekIcd = installBundledVortekClient(context, runtimeRoot)
        val shadCoreStatus = installBundledShadPs4(context, runtimeRoot)
        val installedTurnip = getInstalledTurnipDriver(context)
        val turnipDriver = if (getDriverMode(context) == "turnip") installedTurnip else null

        val box64Bin = File(runtimeRoot, "host/box64")
        val shadps4Bin = File(runtimeRoot, "bin/shadps4")
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val hostLoader = File(nativeLibDir, "libbachata_host_loader.so")
        val seccompShim = File(nativeLibDir, "libggps4_seccomp.so")

        if (!box64Bin.exists() || !shadps4Bin.exists()) {
            onLog("[ERROR] Missing host/box64 or bin/shadps4. Import runtime.zip first.")
            onExit(-1)
            return
        }
        if (!hostLoader.exists()) {
            onLog("[ERROR] Missing libbachata_host_loader.so in nativeLibraryDir.")
            onExit(-2)
            return
        }

        box64Bin.setExecutable(true, false)
        shadps4Bin.setExecutable(true, false)

        val res = getSavedResolution(context)
        applyResolutionToShadPs4Config(runtimeRoot, res.width, res.height)
        onLog("[GGPS4] Target Resolution: ${res.label} (${res.width}x${res.height})")
        val x11Server = EmbeddedX11Server(res.width, res.height, onLog)
        val x11Display = x11Server.start()
        embeddedX11 = x11Server
        val socketFile = File(context.filesDir, "vortek.sock")
        try { android.system.Os.setenv("TU_DEBUG", "noubwc,noconform", true) } catch (_: Throwable) {}
        val renderer = VortekRendererComponent(
            socketFile = socketFile,
            nativeLibDir = nativeLibDir.absolutePath,
            turnipDriverPath = turnipDriver?.absolutePath,
            surfaceWidth = res.width,
            surfaceHeight = res.height,
            maxDeviceMemoryMb = getVortekMemoryMb(context),
            onLog = onLog,
            onFrameReady = onFrameReady
        )
        vortekServer = renderer
        renderer.start()

        val hostLibDir = File(runtimeRoot, "host").absolutePath
        val x64LibDirs = listOf(
            File(runtimeRoot, "lib/x86_64-linux-gnu").absolutePath,
            File(runtimeRoot, "lib64").absolutePath
        ).joinToString(":")

        val cmd = mutableListOf(
            hostLoader.absolutePath,
            "--library-path",
            hostLibDir
        )
        if (seccompShim.exists()) {
            cmd.add("--preload")
            cmd.add(seccompShim.absolutePath)
        }
        cmd.add(box64Bin.absolutePath)
        cmd.add(shadps4Bin.absolutePath)
        cmd.add(game.ebootFile.absolutePath)

        Thread {
            try {
                onLog("[GGPS4] Seccomp: $patchSummary | Turnip: ${turnipDriver?.name ?: "System Vulkan"}")
                onLog("[GGPS4] Core: $shadCoreStatus")
                val resolvedPatch = SfoParser.findMatchingPatch(game, patchDirPath)
                onLog("[GGPS4-PATCH] Game Folder: ${game.gameDir.absolutePath} (TITLE_ID=${game.titleId}, VER=${game.appVer.ifBlank { "base" }})")
                onLog("[GGPS4-PATCH] Configured Patch Folder: ${patchDirPath?.ifBlank { "Auto" } ?: "Auto"}")
                if (resolvedPatch != null) {
                    onLog("[GGPS4-PATCH] Active Patch Matched: ${resolvedPatch.patchDir.absolutePath} (VER=${resolvedPatch.appVer.ifBlank { "unknown" }}, eboot=${if (resolvedPatch.hasEboot) "YES" else "NO"}, sce_sys=${if (resolvedPatch.hasSceSys) "YES" else "NO"})")
                } else {
                    onLog("[GGPS4-PATCH] No matching patch found for ${game.titleId} — launching base game")
                }

                val gameRootDir = game.ebootFile.parentFile
                val gameSceModDir = if (gameRootDir != null) File(gameRootDir, "sce_module") else null
                val sysModTargets = listOf(
                    File(runtimeRoot, ".local/share/shadPS4/sys_modules"),
                    File(runtimeRoot, "user/sys_modules"),
                    File(runtimeRoot, "bin/user/sys_modules")
                )
                val stagedMods = mutableListOf<String>()
                if (gameSceModDir != null && gameSceModDir.isDirectory) {
                    val prxFiles = gameSceModDir.listFiles { f -> f.isFile && f.name.endsWith(".prx", ignoreCase = true) } ?: emptyArray()
                    for (prx in prxFiles) {
                        for (dstDir in sysModTargets) {
                            try {
                                dstDir.mkdirs()
                                val dstFile = File(dstDir, prx.name)
                                if (!dstFile.exists() || dstFile.length() != prx.length()) {
                                    prx.copyTo(dstFile, overwrite = true)
                                }
                            } catch (_: Exception) {}
                        }
                        stagedMods.add(prx.name)
                    }
                }
                onLog("[GGPS4] Staged LLE sys_modules: " + if (stagedMods.isEmpty()) "none" else stagedMods.joinToString(", "))
                onLog("[GGPS4] Booting ${game.title} (${game.titleId}) via Box64 + Vortek...")
                val pb = ProcessBuilder(cmd)
                    .directory(runtimeRoot)
                    .redirectErrorStream(true)
                val env = pb.environment()
                File(runtimeRoot, ".local/share/shadPS4").mkdirs()
                File(runtimeRoot, ".config/shadPS4").mkdirs()
                File(runtimeRoot, ".cache/shadPS4").mkdirs()
                env["HOME"] = runtimeRoot.absolutePath
                env["XDG_DATA_HOME"] = File(runtimeRoot, ".local/share").absolutePath
                env["XDG_CONFIG_HOME"] = File(runtimeRoot, ".config").absolutePath
                env["XDG_CACHE_HOME"] = File(runtimeRoot, ".cache").absolutePath
                env["GLIBC_TUNABLES"] = "glibc.pthread.rseq=0"
                env["GGPS4_RUNTIME_ROOT"] = runtimeRoot.absolutePath
                env["XDG_RUNTIME_DIR"] = File(runtimeRoot, "tmp").apply { mkdirs() }.absolutePath
                env["SSL_CERT_FILE"] = File(runtimeRoot, "etc/ssl/certs/ca-certificates.crt").absolutePath
                env["BOX64_LD_LIBRARY_PATH"] = x64LibDirs
                val runtimeBinPath = File(runtimeRoot, "bin").absolutePath
                env["BOX64_PATH"] = runtimeBinPath
                env["PATH"] = "$runtimeBinPath:${System.getenv("PATH") ?: "/system/bin"}"
                env["BOX64_LOG"] = "0"
                env["BOX64_NOBANNER"] = "1"
                env["BOX64_DYNAREC"] = "1"
                val gameCfg = GameConfigManager.loadConfig(context, game.titleId)
                GameConfigManager.applyConfigToShadPs4(context, runtimeRoot, game.titleId)
                env["BOX64_DYNAREC_SAFEFLAGS"] = gameCfg.box64SafeFlags.toString()
                env["BOX64_DYNAREC_STRONGMEM"] = gameCfg.box64StrongMem.toString()
                env["BOX64_DYNAREC_BIGBLOCK"] = gameCfg.box64BigBlock.toString()
                env["BOX64_DYNAREC_CALLRET"] = "1"
    env["BOX64_DYNAREC_FASTNAN"] = "1"
    env["BOX64_DYNAREC_FASTROUND"] = "1"
                env["BOX64_DYNAREC_FORWARD"] = gameCfg.box64Forward.toString()
                env["BOX64_VULKAN"] = "1"
                env["DISPLAY"] = x11Display
                env["SDL_VIDEODRIVER"] = "x11"
                env["SDL_VIDEO_X11_XINPUT2"] = "0"
                env["XDG_SESSION_TYPE"] = "x11"
                env["BACHATA_VORTEK_SOCKET"] = socketFile.absolutePath
                env["BACHATA_VORTEK_LOG_LEVEL"] = "1"
                env["BACHATA_VORTEK_HANDSHAKE"] = "1"
                if (resolvedPatch != null) {
                    env["GGPS4_PATCH_DIR"] = resolvedPatch.patchDir.absolutePath
                    val patchSceMod = File(resolvedPatch.patchDir, "sce_module")
                    if (patchSceMod.isDirectory) {
                        val patchPrxs = patchSceMod.listFiles { f -> f.isFile && f.name.endsWith(".prx", ignoreCase = true) } ?: emptyArray()
                        for (prx in patchPrxs) {
                            for (dstDir in sysModTargets) {
                                try {
                                    dstDir.mkdirs()
                                    prx.copyTo(File(dstDir, prx.name), overwrite = true)
                                } catch (_: Exception) {}
                            }
                        }
                        if (patchPrxs.isNotEmpty()) {
                            onLog("[GGPS4-PATCH] Overlaid ${patchPrxs.size} patch sce_module PRX files")
                        }
                    }
                }
                if (vortekIcd.exists()) {
                    env["VK_ICD_FILENAMES"] = vortekIcd.absolutePath
                    env["VK_DRIVER_FILES"] = vortekIcd.absolutePath
                    env["TU_DEBUG"] = "noubwc,noconform"
        env["MESA_SHADER_CACHE_DISABLE"] = "false"
        env["MESA_SHADER_CACHE_MAX_SIZE"] = "2G"
                }

                pb.redirectErrorStream(true)
                val proc = pb.start()
                activeProcess = proc
                val lastLines = ArrayDeque<String>(210)
                proc.inputStream.bufferedReader().use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        if (lastLines.size >= 200) lastLines.removeFirst()
                        lastLines.addLast(line)
                        onLog(line)
                        line = reader.readLine()
                    }
                }
                val code = proc.waitFor()
                val logCandidates = listOf(
                    File(runtimeRoot, "bin/user/log/shad_log.txt"),
                    File(runtimeRoot, "user/log/shad_log.txt"),
                    File(runtimeRoot, ".local/share/shadPS4/log/shad_log.txt")
                )
                val shadLog = logCandidates.firstOrNull { it.exists() }
                if (shadLog != null) {
                    shadLog.readLines().takeLast(120).forEach { onLog("[shadPS4] $it") }
                }
                lastLines.forEach { onLog("[STDERR] $it") }
                if (code != 0) {
                    try {
                        val report = buildString {
                            appendLine("=== GGPS4 CRASH REPORT (Exit Code: $code) ===")
                            appendLine("Timestamp: ${java.util.Date()}")
                            if (shadLog != null) {
                                appendLine("\n--- shad_log.txt (last 120 lines) ---")
                                shadLog.readLines().takeLast(120).forEach { appendLine(it) }
                            }
                            appendLine("\n--- STDERR (last 200 lines) ---")
                            lastLines.forEach { appendLine(it) }
                        }
                        val outFile = File("/sdcard/Download/GGPS4_crash_report.txt")
                        if (outFile.parentFile?.canWrite() == true) {
                            outFile.writeText(report)
                            onLog("[GGPS4] Crash report saved: ${outFile.absolutePath}")
                        } else {
                            val fallback = File(runtimeRoot, "GGPS4_crash_report.txt")
                            fallback.writeText(report)
                            onLog("[GGPS4] Crash report saved: ${fallback.absolutePath}")
                        }
                    } catch (_: Throwable) {
                    }
                }
                onLog("[GGPS4] Process exited with code $code")
                onExit(code)
            } catch (e: Exception) {
                onLog("[FATAL] ${e.message}")
                onExit(-3)
            }
        }.start()
    }

    fun stopGame() {
        activeProcess?.destroyForcibly()
        activeProcess = null
        vortekServer?.stop()
        try { embeddedX11?.stop() } catch (_: Exception) {}
        embeddedX11 = null
        vortekServer = null
    }
}

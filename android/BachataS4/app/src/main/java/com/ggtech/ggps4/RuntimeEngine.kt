package com.ggtech.ggps4

import android.content.Context
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object RuntimeEngine {
    private var activeProcess: Process? = null

    fun getRuntimeDir(context: Context): File = File(context.filesDir, "ggps4-runtime")

    fun isRuntimeInstalled(context: Context): Boolean {
        val root = getRuntimeDir(context)
        return File(root, "host/shadps4-arm64-fex").exists()
    }

    fun installRuntimeFromStream(
        context: Context,
        zipStream: java.io.InputStream,
        onProgress: (String) -> Unit
    ): Result<Unit> = runCatching {
        val targetDir = getRuntimeDir(context)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        val symlinks = mutableListOf<Pair<File, String>>()
        ZipInputStream(zipStream.buffered()).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null) {
                val outFile = File(targetDir, entry.name)
                if (!outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                    throw SecurityException("Invalid zip entry: ${entry.name}")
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
        onProgress("Runtime ready.")
    }

    fun launchGame(
        context: Context,
        game: Ps4Game,
        onLog: (String) -> Unit,
        onExit: (Int) -> Unit
    ) {
        stopGame()
        val runtimeRoot = getRuntimeDir(context)
        val shadps4Bin = File(runtimeRoot, "host/shadps4-arm64-fex")
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val hostLoader = File(nativeLibDir, "libbachata_host_loader.so")

        if (!shadps4Bin.exists()) {
            onLog("[ERROR] Missing host/shadps4-arm64-fex. Import runtime.zip first.")
            onExit(-1)
            return
        }
        if (!hostLoader.exists()) {
            onLog("[ERROR] Missing libbachata_host_loader.so in nativeLibraryDir.")
            onExit(-2)
            return
        }

        val libPaths = listOf(
            File(runtimeRoot, "host/lib").absolutePath,
            File(runtimeRoot, "usr/lib/aarch64-linux-gnu").absolutePath,
            File(runtimeRoot, "lib/aarch64-linux-gnu").absolutePath
        ).joinToString(":")

        val cmd = listOf(
            hostLoader.absolutePath,
            "--library-path",
            libPaths,
            shadps4Bin.absolutePath,
            game.ebootFile.absolutePath
        )

        Thread {
            try {
                onLog("[GGPS4] Booting ${game.title} (${game.titleId})...")
                onLog("[EXEC] ${cmd.joinToString(" ")}")
                val pb = ProcessBuilder(cmd)
                    .directory(runtimeRoot)
                    .redirectErrorStream(true)
                val env = pb.environment()
                env["HOME"] = runtimeRoot.absolutePath
                env["GGPS4_RUNTIME_ROOT"] = runtimeRoot.absolutePath
                env["XDG_RUNTIME_DIR"] = File(runtimeRoot, "tmp").apply { mkdirs() }.absolutePath
                env["VK_ICD_FILENAMES"] = File(runtimeRoot, "host/share/vulkan/icd.d/vortek_icd.json").absolutePath

                val proc = pb.start()
                activeProcess = proc
                proc.inputStream.bufferedReader().forEachLine { line ->
                    onLog(line)
                }
                val code = proc.waitFor()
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
    }
}

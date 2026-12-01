package com.ggtech.ggps4

import android.content.Context
import android.net.Uri
import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

object RuntimeEngine {

    @Volatile
    private var activeProcess: Process? = null

    fun getRuntimeDir(context: Context): File =
        File(context.filesDir, "runtime").apply { mkdirs() }

    fun isRuntimeInstalled(context: Context): Boolean {
        val root = getRuntimeDir(context)
        return File(root, "host/box64").exists() && File(root, "bin/shadps4").exists()
    }

    fun installRuntimeFromStream(
        context: Context,
        input: InputStream,
        onProgress: (String) -> Unit
    ): Result<Unit> = runCatching {
        val targetDir = getRuntimeDir(context)
        onProgress("Cleaning old runtime files...")
        targetDir.deleteRecursively()
        targetDir.mkdirs()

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
        ensureRuntimeLinks(targetDir)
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

    /**
     * Patches blocked ARM64 Linux syscalls (clone3 = 435, faccessat2 = 439, rseq = 293)
     * in host glibc & box64 to return -ENOSYS (-38) instead of triggering Android Seccomp SIGSYS (159).
     */
    private fun patchHostSeccompSyscalls(runtimeRoot: File): Int {
        val targets = listOf(
            File(runtimeRoot, "host/libc.so.6"),
            File(runtimeRoot, "host/box64"),
            File(runtimeRoot, "host/ld-linux-aarch64.so.1")
        )
        // ARM64 instructions (little-endian):
        // mov x8, #435 (clone3)     -> 0xd2803668
        // mov x8, #439 (faccessat2) -> 0xd28036e8
        // mov x8, #293 (rseq)       -> 0xd28024a8
        // svc #0                    -> 0xd4000001
        // mov x0, #-38 (-ENOSYS)    -> 0x928004a0
        val blockedMovs = setOf(0xd2803668.toInt(), 0xd28036e8.toInt(), 0xd28024a8.toInt())
        val svc0 = 0xd4000001.toInt()
        val movX0NegEnosys = 0x928004a0.toInt()
        var totalPatched = 0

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
                        val maxLookahead = minOf(wordCount - 1, i + 10)
                        for (j in (i + 1)..maxLookahead) {
                            val nextInsn = buf.getInt(j * 4)
                            if (nextInsn == svc0) {
                                buf.putInt(j * 4, movX0NegEnosys)
                                patched++
                                break
                            }
                            // Stop if x8 is overwritten by another movz/movn
                            if ((nextInsn and 0x7f80001f) == 0x52800008) break
                        }
                    }
                }
                if (patched > 0) {
                    file.writeBytes(bytes)
                    file.setExecutable(true, false)
                    totalPatched += patched
                }
            } catch (_: Exception) {
            }
        }
        return totalPatched
    }

    private fun ensureRuntimeLinks(runtimeRoot: File) {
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
    }

    fun launchGame(
        context: Context,
        game: Ps4Game,
        onLog: (String) -> Unit,
        onExit: (Int) -> Unit
    ) {
        stopGame()
        val runtimeRoot = getRuntimeDir(context)
        ensureRuntimeLinks(runtimeRoot)
        val patchedCount = patchHostSeccompSyscalls(runtimeRoot)

        val box64Bin = File(runtimeRoot, "host/box64")
        val shadps4Bin = File(runtimeRoot, "bin/shadps4")
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
        val hostLoader = File(nativeLibDir, "libbachata_host_loader.so")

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

        val hostLibDir = File(runtimeRoot, "host").absolutePath
        val x64LibDirs = listOf(
            File(runtimeRoot, "lib/x86_64-linux-gnu").absolutePath,
            File(runtimeRoot, "lib64").absolutePath
        ).joinToString(":")

        val cmd = listOf(
            hostLoader.absolutePath,
            "--library-path",
            hostLibDir,
            box64Bin.absolutePath,
            shadps4Bin.absolutePath,
            game.ebootFile.absolutePath
        )

        Thread {
            try {
                if (patchedCount > 0) {
                    onLog("[GGPS4] Patched $patchedCount Android seccomp syscall sites in host runtime.")
                }
                onLog("[GGPS4] Booting ${game.title} (${game.titleId}) via Box64...")
                onLog("[EXEC] ${cmd.joinToString(" ")}")
                val pb = ProcessBuilder(cmd)
                    .directory(runtimeRoot)
                    .redirectErrorStream(true)
                val env = pb.environment()
                env["HOME"] = runtimeRoot.absolutePath
                env["GGPS4_RUNTIME_ROOT"] = runtimeRoot.absolutePath
                env["XDG_RUNTIME_DIR"] = File(runtimeRoot, "tmp").apply { mkdirs() }.absolutePath
                env["SSL_CERT_FILE"] = File(runtimeRoot, "etc/ssl/certs/ca-certificates.crt").absolutePath
                env["BOX64_LD_LIBRARY_PATH"] = x64LibDirs
                env["BOX64_PATH"] = File(runtimeRoot, "bin").absolutePath
                env["BOX64_LOG"] = "1"
                env["BOX64_NOBANNER"] = "0"
                env["BOX64_DYNAREC"] = "1"
                env["BOX64_DYNAREC_SAFEFLAGS"] = "1"
                env["BOX64_DYNAREC_STRONGMEM"] = "1"
                env["BOX64_VULKAN"] = "1"
                val vortekIcd = File(runtimeRoot, "host/share/vulkan/icd.d/vortek_icd.json")
                if (vortekIcd.exists()) {
                    env["VK_ICD_FILENAMES"] = vortekIcd.absolutePath
                }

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

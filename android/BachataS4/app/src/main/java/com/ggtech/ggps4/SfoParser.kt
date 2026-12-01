package com.ggtech.ggps4

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class Ps4Game(
    val titleId: String,
    val title: String,
    val gameDir: File,
    val ebootFile: File
)

object SfoParser {
    fun scanGames(rootDir: File): List<Ps4Game> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        val games = mutableListOf<Ps4Game>()
        val candidates = mutableListOf<File>()
        if (File(rootDir, "eboot.bin").exists()) candidates.add(rootDir)
        rootDir.listFiles()?.filter { it.isDirectory }?.forEach { sub ->
            if (File(sub, "eboot.bin").exists()) candidates.add(sub)
        }

        for (dir in candidates) {
            val eboot = File(dir, "eboot.bin")
            val sfo = File(dir, "sce_sys/param.sfo").takeIf { it.exists() }
                ?: File(dir, "param.sfo").takeIf { it.exists() }
            val parsed = if (sfo != null) parseSfo(sfo) else emptyMap()
            val titleId = parsed["TITLE_ID"] ?: dir.name
            val title = parsed["TITLE"] ?: dir.name
            games.add(Ps4Game(titleId, title, dir, eboot))
        }
        return games
    }

    private fun parseSfo(sfoFile: File): Map<String, String> {
        val result = mutableMapOf<String, String>()
        try {
            RandomAccessFile(sfoFile, "r").use { raf ->
                val header = ByteArray(20)
                if (raf.read(header) != 20) return result
                val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val magic = buf.int
                if (magic != 0x46535000) return result
                buf.int // version
                val keyTableOffset = buf.int
                val dataTableOffset = buf.int
                val entriesCount = buf.int

                for (i in 0 until entriesCount) {
                    raf.seek(20L + i * 16L)
                    val entryBytes = ByteArray(16)
                    raf.readFully(entryBytes)
                    val eBuf = ByteBuffer.wrap(entryBytes).order(ByteOrder.LITTLE_ENDIAN)
                    val keyOffset = eBuf.short.toInt() and 0xFFFF
                    val dataFmt = eBuf.short.toInt() and 0xFFFF
                    val dataLen = eBuf.int
                    eBuf.int // dataMaxLen
                    val dataOffset = eBuf.int

                    if (dataFmt == 0x0204 && dataLen > 0) {
                        val key = readNullTerminated(raf, keyTableOffset.toLong() + keyOffset)
                        val valBytes = ByteArray(dataLen)
                        raf.seek(dataTableOffset.toLong() + dataOffset)
                        raf.readFully(valBytes)
                        val value = String(valBytes, Charsets.UTF_8).trimEnd('\u0000')
                        result[key] = value
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun readNullTerminated(raf: RandomAccessFile, offset: Long): String {
        raf.seek(offset)
        val out = ArrayList<Byte>()
        while (true) {
            val b = raf.read()
            if (b <= 0) break
            out.add(b.toByte())
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}

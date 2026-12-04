package com.ggtech.ggps4

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class BachataAudioServer(private val socketFile: File) {
    private val running = AtomicBoolean(false)
    private var serverChannel: ServerSocketChannel? = null
    private val clients = CopyOnWriteArrayList<SocketChannel>()

    fun start(onLog: (String) -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 34) {
            onLog("[GGPS4-AUDIO] Requires Android 14+ for UNIX domain socket")
            return
        }
        stop()
        try {
            if (socketFile.exists()) socketFile.delete()
            val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
            server.bind(UnixDomainSocketAddress.of(socketFile.toPath()))
            serverChannel = server
            running.set(true)
            Thread({
                while (running.get()) {
                    try {
                        val client = server.accept() ?: break
                        clients.add(client)
                        Thread({ handleClient(client) }, "GGPS4-AudioClient").start()
                    } catch (_: Exception) {
                        break
                    }
                }
            }, "GGPS4-AudioServer").start()
            onLog("[GGPS4-AUDIO] Listening on ${socketFile.absolutePath}")
        } catch (e: Exception) {
            onLog("[GGPS4-AUDIO] Failed to start: ${e.message}")
        }
    }

    private fun readFully(ch: SocketChannel, buf: ByteBuffer): Boolean {
        buf.clear()
        while (buf.hasRemaining()) {
            val n = ch.read(buf)
            if (n <= 0) return false
        }
        buf.flip()
        return true
    }

    private fun handleClient(ch: SocketChannel) {
        var track: AudioTrack? = null
        val hdr = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
        try {
            while (running.get()) {
                if (!readFully(ch, hdr)) break
                val code = hdr.get().toInt() and 0xFF
                val size = hdr.int
                if (size < 0 || size > 4 * 1024 * 1024) break
                val payload = if (size > 0) {
                    val p = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
                    if (!readFully(ch, p)) break
                    p
                } else null

                when (code) {
                    4 -> { // Prepare
                        if (payload != null && payload.remaining() >= 10) {
                            val channels = payload.get().toInt() and 0xFF
                            payload.get() // sample type (always S16 stereo from ConvertPcmToStereo)
                            val sampleRate = payload.int.coerceIn(8000, 192000)
                            val reqBuf = payload.int
                            val chMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                            val minBuf = AudioTrack.getMinBufferSize(sampleRate, chMask, AudioFormat.ENCODING_PCM_16BIT)
                            val bufBytes = maxOf(minBuf, reqBuf * 4, 4096)
                            try { track?.stop(); track?.release() } catch (_: Exception) {}
                            track = AudioTrack.Builder()
                                .setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_GAME)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                        .build()
                                )
                                .setAudioFormat(
                                    AudioFormat.Builder()
                                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                        .setSampleRate(sampleRate)
                                        .setChannelMask(chMask)
                                        .build()
                                )
                                .setBufferSizeInBytes(bufBytes)
                                .setTransferMode(AudioTrack.MODE_STREAM)
                                .build()
                            track.play()
                        }
                    }
                    5 -> { // Write PCM
                        if (payload != null && track != null) {
                            val arr = payload.array()
                            track.write(arr, 0, arr.size)
                        }
                    }
                    0 -> break // Close
                }
            }
        } catch (_: Exception) {
        } finally {
            try { track?.stop(); track?.release() } catch (_: Exception) {}
            try { ch.close() } catch (_: Exception) {}
            clients.remove(ch)
        }
    }

    fun stop() {
        running.set(false)
        try { serverChannel?.close() } catch (_: Exception) {}
        serverChannel = null
        clients.forEach { try { it.close() } catch (_: Exception) {} }
        clients.clear()
        try { if (socketFile.exists()) socketFile.delete() } catch (_: Exception) {}
    }
}

package com.ggtech.ggps4

import org.bachatas4.xserver.xconnector.UnixSocketConfig
import org.bachatas4.xserver.xconnector.XConnectorEpoll
import org.bachatas4.xserver.xserver.ScreenInfo
import org.bachatas4.xserver.xserver.XClientConnectionHandler
import org.bachatas4.xserver.xserver.XClientRequestHandler
import org.bachatas4.xserver.xserver.XServer

class EmbeddedX11Server(
    private val width: Int,
    private val height: Int,
    private val onLog: (String) -> Unit
) {
    @Volatile
    private var connector: XConnectorEpoll? = null

    @Volatile
    private var xServer: XServer? = null

    fun start(): String {
        stop()
        val displayCandidates = listOf(7, 8, 9, 10)
        var lastError: Throwable? = null

        for (displayNum in displayCandidates) {
            try {
                val server = XServer(ScreenInfo(width, height))
                val socketConfig = UnixSocketConfig.createAbstract("/tmp/.X11-unix/X$displayNum")
                val conn = XConnectorEpoll(
                    socketConfig,
                    XClientConnectionHandler(server),
                    XClientRequestHandler()
                )
                conn.setCanReceiveAncillaryMessages(true)
                conn.setInitialInputBufferCapacity(262144)
                conn.setInitialOutputBufferCapacity(262144)
                conn.setMultithreadedClients(false)
                conn.start()
                xServer = server
                connector = conn
                val displayStr = ":$displayNum"
                onLog("[GGPS4] Inbuilt X11 Server started on DISPLAY=$displayStr (${width}x${height})")
                return displayStr
            } catch (t: Throwable) {
                lastError = t
            }
        }

        onLog("[WARN] Inbuilt X11 start failed (${lastError?.message}), falling back to 127.0.0.1:0")
        return "127.0.0.1:0"
    }

    fun stop() {
        try {
            connector?.destroy()
        } catch (_: Throwable) {
        } finally {
            connector = null
            xServer = null
        }
    }
}

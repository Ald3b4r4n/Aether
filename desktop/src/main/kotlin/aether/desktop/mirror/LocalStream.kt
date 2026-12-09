package aether.desktop.mirror

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Servidor HTTP mínimo em 127.0.0.1 que entrega o MPEG-TS do espelhamento ao VLC.
 * Só aceita conexões da própria máquina. Se o VLC atrasar, descarta dados antigos para não
 * acumular atraso; [onClientConnected] avisa para recomeçar num quadro-chave.
 */
class LocalStream(private val onClientConnected: () -> Unit) : AutoCloseable {
    private val server = ServerSocket(0, 2, InetAddress.getLoopbackAddress())
    private val queue = LinkedBlockingQueue<ByteArray>(MAX_CHUNKS)
    private val closed = AtomicBoolean(false)
    @Volatile private var client: Socket? = null

    val url: String get() = "http://127.0.0.1:${server.localPort}/espelho.ts"

    init {
        Thread(::acceptLoop, "aether-local-stream").apply { isDaemon = true }.start()
    }

    fun write(data: ByteArray) {
        if (closed.get() || client == null) return
        if (!queue.offer(data)) {
            // VLC não está dando conta: joga fora o atraso e recomeça no próximo quadro-chave.
            queue.clear()
            onClientConnected()
        }
    }

    private fun acceptLoop() {
        while (!closed.get()) {
            val s = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            client?.let { runCatching { it.close() } }
            client = s
            Thread({ serve(s) }, "aether-local-stream-client").apply { isDaemon = true }.start()
        }
    }

    private fun serve(s: Socket) {
        try {
            s.tcpNoDelay = true
            // Lê o pedido do VLC até a linha em branco.
            val input = s.getInputStream()
            var matched = 0
            while (matched < 4) {
                val b = input.read()
                if (b < 0) return
                matched = if ((b == '\r'.code && (matched == 0 || matched == 2)) || (b == '\n'.code && (matched == 1 || matched == 3))) matched + 1 else 0
            }
            val out = s.getOutputStream()
            out.write("HTTP/1.0 200 OK\r\nContent-Type: video/mp2t\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            queue.clear()
            onClientConnected()
            while (!closed.get() && client === s) {
                val chunk = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                out.write(chunk)
            }
        } catch (_: IOException) {
            // VLC fechou a conexão
        } finally {
            if (client === s) client = null
            runCatching { s.close() }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { server.close() }
        client?.let { runCatching { it.close() } }
        queue.clear()
    }

    private companion object {
        const val MAX_CHUNKS = 600
    }
}

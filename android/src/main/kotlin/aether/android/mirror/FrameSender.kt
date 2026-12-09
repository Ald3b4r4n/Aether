package aether.android.mirror

import aether.core.Frame
import aether.core.FrameType
import aether.core.FrameWriter
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Fila de envio: os codificadores nunca esperam a rede. Se a rede não der conta, joga fora o
 * atraso acumulado e pede um quadro-chave novo, para a imagem no PC voltar rápido ao "ao vivo".
 */
class FrameSender(
    private val writer: FrameWriter,
    private val requestKeyFrame: () -> Unit,
    private val onError: (IOException) -> Unit,
) {
    private val queue = ArrayBlockingQueue<Frame>(CAPACITY)
    @Volatile private var running = true
    @Volatile private var waitingKey = false
    private val thread = Thread(::loop, "aether-sender").apply { isDaemon = true }

    fun start() = thread.start()

    fun send(frame: Frame) {
        if (!running) return
        if (waitingKey && frame.type == FrameType.VIDEO) {
            if (!frame.isKey) return
            waitingKey = false
        }
        if (!queue.offer(frame)) {
            // Rede congestionada: descarta o que estava na fila e recomeça num quadro-chave.
            queue.clear()
            if (frame.type == FrameType.VIDEO_CONFIG || (frame.type == FrameType.VIDEO && frame.isKey)) {
                queue.offer(frame)
            } else {
                waitingKey = true
                requestKeyFrame()
            }
        }
    }

    fun stop() {
        running = false
        thread.interrupt()
    }

    private fun loop() {
        try {
            while (running) {
                val f = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                writer.write(f, flush = queue.isEmpty())
            }
        } catch (_: InterruptedException) {
            // parado
        } catch (e: IOException) {
            if (running) onError(e)
        }
    }

    private companion object {
        const val CAPACITY = 180
    }
}

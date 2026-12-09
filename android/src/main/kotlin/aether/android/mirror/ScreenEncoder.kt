package aether.android.mirror

import aether.core.Frame
import aether.core.FrameFlags
import aether.core.FrameType
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Bundle
import android.view.Surface

/**
 * Captura a tela pelo MediaProjection e codifica em H.264 por hardware. Ao girar o celular,
 * recria o codificador com as novas dimensões e reaproveita a mesma VirtualDisplay (o Android 14+
 * só permite criar uma por autorização).
 */
class ScreenEncoder(
    private val projection: MediaProjection,
    private val dpi: Int,
    private val out: (Frame) -> Unit,
) {
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var display: VirtualDisplay? = null
    private var drain: Thread? = null
    @Volatile private var running = false

    var width = 0
        private set
    var height = 0
        private set

    /** Começa a capturar em até [maxW]x[maxH] (proporção da tela de [screenW]x[screenH]). */
    @Synchronized
    fun start(screenW: Int, screenH: Int) {
        val (w, h, c) = createCodec(screenW, screenH)
        width = w
        height = h
        val s = c.createInputSurface()
        c.start()
        codec = c
        surface = s
        running = true
        val d = display
        if (d == null) {
            display = projection.createVirtualDisplay("Aether", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, s, null, null)
        } else {
            d.resize(w, h, dpi)
            d.surface = s
        }
        drain = Thread({ drainLoop(c) }, "aether-video").apply { isDaemon = true; start() }
    }

    /** O celular girou: recomeça com as dimensões novas. */
    @Synchronized
    fun restart(screenW: Int, screenH: Int) {
        stopCodec()
        start(screenW, screenH)
    }

    fun requestKeyFrame() {
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    }

    @Synchronized
    fun stop() {
        stopCodec()
        runCatching { display?.release() }
        display = null
    }

    private fun stopCodec() {
        running = false
        display?.surface = null
        drain?.join(1000)
        drain = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { surface?.release() }
        codec = null
        surface = null
    }

    private fun drainLoop(c: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (running) {
            val idx = try {
                c.dequeueOutputBuffer(info, 100_000)
            } catch (_: IllegalStateException) {
                break
            }
            if (idx < 0) continue
            try {
                val buf = c.getOutputBuffer(idx)
                if (buf != null && info.size > 0) {
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val bytes = ByteArray(info.size).also { buf.get(it) }
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        out(Frame(FrameType.VIDEO_CONFIG, 0, 0, bytes))
                    } else {
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        out(Frame(FrameType.VIDEO, info.presentationTimeUs, if (key) FrameFlags.KEY else 0, bytes))
                    }
                }
            } finally {
                runCatching { c.releaseOutputBuffer(idx, false) }
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }

    /** Escolhe o maior tamanho que o codificador aceita (até 1920x1080 na proporção da tela). */
    private fun createCodec(screenW: Int, screenH: Int): Triple<Int, Int, MediaCodec> {
        var lastError: Exception? = null
        for ((maxLong, maxShort) in listOf(1920 to 1080, 1600 to 900, 1280 to 720, 960 to 540)) {
            val (w, h) = fit(screenW, screenH, maxLong, maxShort)
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val caps = runCatching { c.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities }.getOrNull()
            if (caps != null && !caps.isSizeSupported(w, h)) {
                c.release()
                continue
            }
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate(w, h))
                setInteger(MediaFormat.KEY_FRAME_RATE, 60)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                // Tela parada não gera quadros: repete o último para o PC não achar que caiu.
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                setInteger(MediaFormat.KEY_PRIORITY, 0)
            }
            try {
                c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return Triple(w, h, c)
            } catch (e: Exception) {
                lastError = e
                c.release()
            }
        }
        throw IllegalStateException("O codificador de vídeo do celular não aceitou nenhum tamanho", lastError)
    }

    companion object {
        /** Reduz mantendo a proporção; lados múltiplos de 16 (exigência de vários codificadores). */
        fun fit(w: Int, h: Int, maxLong: Int, maxShort: Int): Pair<Int, Int> {
            val long = maxOf(w, h).toDouble()
            val short = minOf(w, h).toDouble()
            val scale = minOf(1.0, maxLong / long, maxShort / short)
            fun r(v: Double) = maxOf(16, (v * scale).toInt() / 16 * 16)
            return r(w.toDouble()) to r(h.toDouble())
        }

        private fun bitrate(w: Int, h: Int): Int = (w.toLong() * h * 4).coerceIn(2_000_000, 10_000_000).toInt()
    }
}

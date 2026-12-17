package aether.android.mirror

import aether.core.Frame
import aether.core.FrameType
import android.Manifest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import androidx.annotation.RequiresPermission

/**
 * Captura o áudio que os apps tocam (AudioPlaybackCapture, Android 10+) e codifica em AAC.
 * Apps que proíbem a captura (como os de streaming com DRM) ficam em silêncio: é o Android que
 * decide, e o Aether respeita.
 */
class AudioCapture(private val projection: MediaProjection, private val out: (Frame) -> Unit) {
    private var record: AudioRecord? = null
    private var codec: MediaCodec? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    /** Último instante (ms) em que o áudio capturado não era silêncio total. */
    @Volatile var lastSoundAtMs = System.currentTimeMillis()
        private set

    /** Devolve false se o aparelho não permitir capturar o áudio. */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start(): Boolean {
        return try {
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(min, CHUNK) * 4)
                .setAudioPlaybackCaptureConfig(config)
                .build()
            if (r.state != AudioRecord.STATE_INITIALIZED) {
                r.release()
                return false
            }
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNELS).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 2)
            }
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            r.startRecording()
            record = r
            codec = c
            running = true
            thread = Thread({ loop(r, c) }, "aether-audio").apply { isDaemon = true; start() }
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    fun stop() {
        running = false
        thread?.join(1000)
        thread = null
        runCatching { record?.stop() }
        runCatching { record?.release() }
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        record = null
        codec = null
    }

    private fun loop(r: AudioRecord, c: MediaCodec) {
        val pcm = ByteArray(CHUNK)
        val info = MediaCodec.BufferInfo()
        var anchorUs = -1L
        var frames = 0L
        while (running) {
            val n = r.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
            if (n <= 0) continue
            if (hasSound(pcm, n)) lastSoundAtMs = System.currentTimeMillis()
            // Relógio do áudio no mesmo tempo do vídeo (System.nanoTime), corrigido se escorregar.
            val nowUs = System.nanoTime() / 1000
            val expected = anchorUs + frames * 1_000_000L / SAMPLE_RATE
            if (anchorUs < 0 || kotlin.math.abs(nowUs - expected - durationUs(n)) > 100_000) {
                anchorUs = nowUs - durationUs(n)
                frames = 0
            }
            val ptsUs = anchorUs + frames * 1_000_000L / SAMPLE_RATE
            frames += n / BYTES_PER_FRAME

            val inIdx = runCatching { c.dequeueInputBuffer(10_000) }.getOrDefault(-1)
            if (inIdx >= 0) {
                val buf = c.getInputBuffer(inIdx) ?: continue
                buf.clear()
                val len = minOf(n, buf.remaining())
                buf.put(pcm, 0, len)
                c.queueInputBuffer(inIdx, 0, len, ptsUs, 0)
            }
            while (true) {
                val outIdx = runCatching { c.dequeueOutputBuffer(info, 0) }.getOrDefault(-1)
                if (outIdx < 0) break
                val buf = c.getOutputBuffer(outIdx)
                if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    out(Frame(FrameType.AUDIO, info.presentationTimeUs, 0, ByteArray(info.size).also { buf.get(it) }))
                }
                c.releaseOutputBuffer(outIdx, false)
            }
        }
    }

    private fun hasSound(pcm: ByteArray, n: Int): Boolean {
        var i = 0
        while (i + 1 < n) {
            val v = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            if (v > 8 || v < -8) return true
            i += 2
        }
        return false
    }

    private fun durationUs(bytes: Int) = bytes.toLong() / BYTES_PER_FRAME * 1_000_000L / SAMPLE_RATE

    companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 2
        private const val BYTES_PER_FRAME = 4
        private const val CHUNK = 1024 * BYTES_PER_FRAME
    }
}

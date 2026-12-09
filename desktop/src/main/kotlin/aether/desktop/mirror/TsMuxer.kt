package aether.desktop.mirror

import java.io.ByteArrayOutputStream

/**
 * Empacota o vídeo H.264 (Annex B) e o áudio AAC que chegam do celular em MPEG-TS, formato que o
 * VLC toca ao vivo com pouca espera. PIDs fixos: PAT 0, PMT 0x1000, vídeo 0x100, áudio 0x101.
 */
class TsMuxer(
    private val hasAudio: Boolean,
    private val sampleRate: Int = 48_000,
    private val channels: Int = 2,
    private val sink: (ByteArray) -> Unit,
) {
    private val cc = IntArray(0x2000)
    private var videoConfig: ByteArray? = null
    private var startUs = Long.MIN_VALUE
    private var framesSinceTables = 0
    @Volatile private var waitingKey = true

    fun setVideoConfig(annexB: ByteArray) {
        videoConfig = annexB
    }

    /** Recomeça no próximo quadro-chave (ex.: o VLC acabou de conectar). */
    fun restartAtNextKeyFrame() {
        waitingKey = true
    }

    fun writeVideo(annexB: ByteArray, ptsUs: Long, key: Boolean) {
        if (waitingKey) {
            if (!key) return
            waitingKey = false
        }
        if (startUs == Long.MIN_VALUE) startUs = ptsUs
        val out = ByteArrayOutputStream(annexB.size + 2048)
        if (key || framesSinceTables >= TABLES_EVERY) {
            writeTables(out)
            framesSinceTables = 0
        }
        framesSinceTables++

        val es = ByteArrayOutputStream(annexB.size + 64)
        es.write(AUD)
        if (key) videoConfig?.let { cfg -> if (!startsWithSps(annexB)) es.write(cfg) }
        es.write(annexB)

        val pts = pts90k(ptsUs)
        val pes = pes(STREAM_VIDEO, pts, es.toByteArray(), bounded = false)
        writePackets(out, PID_VIDEO, pes, pcr = pts - PTS_OFFSET, randomAccess = key)
        sink(out.toByteArray())
    }

    fun writeAudio(aac: ByteArray, ptsUs: Long) {
        if (!hasAudio || waitingKey || startUs == Long.MIN_VALUE || ptsUs < startUs) return
        val frame = adts(aac)
        val pes = pes(STREAM_AUDIO, pts90k(ptsUs), frame, bounded = true)
        val out = ByteArrayOutputStream(pes.size + 188)
        writePackets(out, PID_AUDIO, pes, pcr = null, randomAccess = false)
        sink(out.toByteArray())
    }

    private fun pts90k(us: Long): Long = ((us - startUs) * 9 / 100 + PTS_OFFSET) and 0x1FFFFFFFFL

    private fun writeTables(out: ByteArrayOutputStream) {
        // PAT: programa 1 -> PMT
        val pat = section(
            0x00,
            byteArrayOf(0x00, 0x01, 0xC1.toByte(), 0x00, 0x00, 0x00, 0x01, (0xE0 or (PID_PMT shr 8)).toByte(), (PID_PMT and 0xFF).toByte()),
        )
        writePsi(out, 0, pat)
        // PMT: H.264 (0x1B) e AAC ADTS (0x0F)
        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(0x00, 0x01, 0xC1.toByte(), 0x00, 0x00))
        body.write(byteArrayOf((0xE0 or (PID_VIDEO shr 8)).toByte(), (PID_VIDEO and 0xFF).toByte(), 0xF0.toByte(), 0x00))
        body.write(byteArrayOf(0x1B, (0xE0 or (PID_VIDEO shr 8)).toByte(), (PID_VIDEO and 0xFF).toByte(), 0xF0.toByte(), 0x00))
        if (hasAudio) body.write(byteArrayOf(0x0F, (0xE0 or (PID_AUDIO shr 8)).toByte(), (PID_AUDIO and 0xFF).toByte(), 0xF0.toByte(), 0x00))
        writePsi(out, PID_PMT, section(0x02, body.toByteArray()))
    }

    /** Seção PSI completa: table_id, tamanho, corpo e CRC32. */
    private fun section(tableId: Int, body: ByteArray): ByteArray {
        val len = body.size + 4
        val s = ByteArray(3 + len)
        s[0] = tableId.toByte()
        s[1] = (0xB0 or (len shr 8)).toByte()
        s[2] = (len and 0xFF).toByte()
        body.copyInto(s, 3)
        val crc = crc32(s, 0, 3 + body.size)
        s[s.size - 4] = (crc ushr 24).toByte()
        s[s.size - 3] = (crc ushr 16).toByte()
        s[s.size - 2] = (crc ushr 8).toByte()
        s[s.size - 1] = crc.toByte()
        return s
    }

    private fun writePsi(out: ByteArrayOutputStream, pid: Int, section: ByteArray) {
        val pkt = ByteArray(PACKET) { 0xFF.toByte() }
        pkt[0] = SYNC
        pkt[1] = (0x40 or (pid shr 8)).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        pkt[3] = (0x10 or nextCc(pid)).toByte()
        pkt[4] = 0 // pointer_field
        section.copyInto(pkt, 5)
        out.write(pkt)
    }

    private fun pes(streamId: Int, pts: Long, payload: ByteArray, bounded: Boolean): ByteArray {
        val h = ByteArray(14)
        h[0] = 0; h[1] = 0; h[2] = 1
        h[3] = streamId.toByte()
        val len = if (bounded) payload.size + 8 else 0
        val pesLen = if (len > 0xFFFF) 0 else len
        h[4] = (pesLen shr 8).toByte()
        h[5] = pesLen.toByte()
        h[6] = 0x80.toByte() // '10' + sem scrambling
        h[7] = 0x80.toByte() // só PTS
        h[8] = 5
        h[9] = (0x21 or ((pts shr 29) and 0x0E).toInt()).toByte()
        h[10] = (pts shr 22).toByte()
        h[11] = (((pts shr 14) and 0xFE) or 1).toInt().toByte()
        h[12] = (pts shr 7).toByte()
        h[13] = (((pts shl 1) and 0xFE) or 1).toInt().toByte()
        return h + payload
    }

    private fun writePackets(out: ByteArrayOutputStream, pid: Int, pes: ByteArray, pcr: Long?, randomAccess: Boolean) {
        var pos = 0
        var first = true
        while (pos < pes.size) {
            val remaining = pes.size - pos
            val hasPcr = first && pcr != null
            var afLen = if (first && (hasPcr || randomAccess)) 1 + (if (hasPcr) 6 else 0) else -1
            var space = 184 - (if (afLen >= 0) 1 + afLen else 0)
            if (remaining < space) {
                val extra = space - remaining
                afLen = if (afLen < 0) extra - 1 else afLen + extra
                space = remaining
            }
            val pkt = ByteArray(PACKET)
            pkt[0] = SYNC
            pkt[1] = ((if (first) 0x40 else 0) or (pid shr 8)).toByte()
            pkt[2] = (pid and 0xFF).toByte()
            pkt[3] = ((if (afLen >= 0) 0x30 else 0x10) or nextCc(pid)).toByte()
            var i = 4
            if (afLen >= 0) {
                pkt[i++] = afLen.toByte()
                if (afLen > 0) {
                    var flags = 0
                    if (hasPcr) flags = flags or 0x10
                    if (first && randomAccess) flags = flags or 0x40
                    pkt[i++] = flags.toByte()
                    if (hasPcr) {
                        val base = pcr.coerceAtLeast(0) and 0x1FFFFFFFFL
                        pkt[i++] = (base shr 25).toByte()
                        pkt[i++] = (base shr 17).toByte()
                        pkt[i++] = (base shr 9).toByte()
                        pkt[i++] = (base shr 1).toByte()
                        pkt[i++] = (((base and 1) shl 7) or 0x7E).toInt().toByte() // 6 bits reservados + extensão 0
                        pkt[i++] = 0
                    }
                    while (i < 5 + afLen) pkt[i++] = 0xFF.toByte()
                }
            }
            pes.copyInto(pkt, i, pos, pos + space)
            check(i + space == PACKET) { "Pacote TS com tamanho errado" }
            out.write(pkt)
            pos += space
            first = false
        }
    }

    private fun adts(aac: ByteArray): ByteArray {
        val freq = SAMPLE_RATES.indexOf(sampleRate).let { if (it < 0) 3 else it }
        val ch = channels.coerceIn(1, 7)
        val len = aac.size + 7
        val h = byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(), // MPEG-4, camada 0, sem CRC
            ((1 shl 6) or (freq shl 2) or (ch shr 2)).toByte(), // perfil AAC LC
            (((ch and 3) shl 6) or (len shr 11)).toByte(),
            ((len shr 3) and 0xFF).toByte(),
            (((len and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte(),
        )
        return h + aac
    }

    private fun nextCc(pid: Int): Int {
        val v = cc[pid]
        cc[pid] = (v + 1) and 0x0F
        return v
    }

    private fun startsWithSps(annexB: ByteArray): Boolean {
        val off = when {
            annexB.size > 4 && annexB[0].toInt() == 0 && annexB[1].toInt() == 0 && annexB[2].toInt() == 0 && annexB[3].toInt() == 1 -> 4
            annexB.size > 3 && annexB[0].toInt() == 0 && annexB[1].toInt() == 0 && annexB[2].toInt() == 1 -> 3
            else -> return false
        }
        return (annexB[off].toInt() and 0x1F) == 7
    }

    companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
        const val PID_PMT = 0x1000
        const val PID_VIDEO = 0x100
        const val PID_AUDIO = 0x101
        private const val STREAM_VIDEO = 0xE0
        private const val STREAM_AUDIO = 0xC0
        private const val TABLES_EVERY = 30

        /** Folga de 200 ms entre o relógio (PCR) e a exibição (PTS). */
        const val PTS_OFFSET = 18_000L

        private val AUD = byteArrayOf(0, 0, 0, 1, 0x09, 0xF0.toByte())
        private val SAMPLE_RATES = listOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        private val CRC_TABLE = IntArray(256) { n ->
            var c = n shl 24
            repeat(8) { c = if (c and 0x80000000.toInt() != 0) (c shl 1) xor 0x04C11DB7 else c shl 1 }
            c
        }

        /** CRC32 do MPEG-2 (sem reflexão, valor inicial 0xFFFFFFFF). */
        fun crc32(data: ByteArray, off: Int, len: Int): Int {
            var crc = -1
            for (k in off until off + len) crc = (crc shl 8) xor CRC_TABLE[((crc ushr 24) xor (data[k].toInt() and 0xFF)) and 0xFF]
            return crc
        }
    }
}

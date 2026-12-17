package aether.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Protocolo do Aether sobre TCP (porta [Aether.TCP_PORT]).
 *
 * A conexão começa com o cabeçalho `AETH` + versão (1 byte). Depois vêm quadros:
 * tipo (1 byte), flags (1 byte), pts em microssegundos (8 bytes), tamanho (4 bytes) e o conteúdo.
 * O primeiro quadro é sempre [FrameType.HELLO].
 */
enum class FrameType(val code: Int) {
    HELLO(1),
    VIDEO_CONFIG(2),
    VIDEO(3),
    AUDIO_CONFIG(4),
    AUDIO(5),
    PLAY_URL(6),
    BYE(7),
    PING(8),

    /** Celular -> PC: código de pareamento digitado. */
    PAIR(9),

    /** PC -> celular: estado da sessão de controle remoto. */
    STATUS(10),

    /** Celular -> PC: comando do controle remoto ([RemoteCommand]). */
    REMOTE(11),
    ;

    companion object {
        fun of(code: Int): FrameType? = entries.firstOrNull { it.code == code }
    }
}

object FrameFlags {
    /** Quadro-chave de vídeo (IDR). */
    const val KEY = 1
}

class Frame(val type: FrameType, val ptsUs: Long = 0, val flags: Int = 0, val payload: ByteArray = EMPTY) {
    val isKey: Boolean get() = flags and FrameFlags.KEY != 0

    companion object {
        val EMPTY = ByteArray(0)
    }
}

class ProtocolException(message: String) : IOException(message)

object Protocol {
    val MAGIC = byteArrayOf('A'.code.toByte(), 'E'.code.toByte(), 'T'.code.toByte(), 'H'.code.toByte())
    const val MAX_PAYLOAD = 8 * 1024 * 1024
}

class FrameWriter(out: OutputStream) {
    private val d = DataOutputStream(BufferedOutputStream(out, 1 shl 16))

    @Synchronized
    fun writeHeader() {
        d.write(Protocol.MAGIC)
        d.writeByte(Aether.PROTOCOL_VERSION)
        d.flush()
    }

    @Synchronized
    fun write(frame: Frame, flush: Boolean = true) {
        require(frame.payload.size <= Protocol.MAX_PAYLOAD) { "Quadro grande demais: ${frame.payload.size} bytes" }
        d.writeByte(frame.type.code)
        d.writeByte(frame.flags)
        d.writeLong(frame.ptsUs)
        d.writeInt(frame.payload.size)
        d.write(frame.payload)
        if (flush) d.flush()
    }

    @Synchronized
    fun flush() = d.flush()
}

class FrameReader(input: InputStream) {
    private val d = DataInputStream(BufferedInputStream(input, 1 shl 16))

    /** Lê e confere o cabeçalho; devolve a versão do protocolo do outro lado. */
    fun readHeader(): Int {
        val magic = ByteArray(4)
        d.readFully(magic)
        if (!magic.contentEquals(Protocol.MAGIC)) throw ProtocolException("Conexão não é do Aether")
        return d.readUnsignedByte()
    }

    /** Próximo quadro, ou null se a conexão terminou entre quadros. Tipos desconhecidos são pulados. */
    fun read(): Frame? {
        while (true) {
            val code = d.read()
            if (code < 0) return null
            try {
                val flags = d.readUnsignedByte()
                val pts = d.readLong()
                val len = d.readInt()
                if (len < 0 || len > Protocol.MAX_PAYLOAD) throw ProtocolException("Tamanho de quadro inválido: $len")
                val payload = if (len == 0) Frame.EMPTY else ByteArray(len).also { d.readFully(it) }
                val type = FrameType.of(code) ?: continue
                return Frame(type, pts, flags, payload)
            } catch (e: EOFException) {
                throw ProtocolException("Conexão interrompida no meio de um quadro")
            }
        }
    }
}

/** Texto `chave=valor` por linha (UTF-8): formato dos quadros de controle, fácil de estender. */
object KeyValues {
    fun encode(map: Map<String, String>): ByteArray =
        map.entries.joinToString("\n") { (k, v) -> "$k=${v.replace("\\", "\\\\").replace("\n", "\\n")}" }.toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): Map<String, String> =
        String(bytes, Charsets.UTF_8).lineSequence().filter { '=' in it }.associate { line ->
            line.substringBefore('=') to unescape(line.substringAfter('='))
        }

    private fun unescape(s: String): String {
        val b = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c == '\\' && i < s.length) {
                when (val n = s[i++]) {
                    'n' -> b.append('\n')
                    else -> b.append(n)
                }
            } else {
                b.append(c)
            }
        }
        return b.toString()
    }
}

enum class SessionMode { MIRROR, CONTROL, REMOTE }

/** Primeiro quadro de toda conexão: quem é o celular e o que ele quer fazer. */
data class Hello(
    val mode: SessionMode,
    val deviceName: String,
    val appVersion: String,
    val width: Int = 0,
    val height: Int = 0,
    val hasAudio: Boolean = false,
    val sampleRate: Int = 48_000,
    val channels: Int = 2,
    /** Identidade estável do celular (pareamento do controle remoto). */
    val deviceId: String = "",
) {
    fun toFrame() = Frame(
        FrameType.HELLO,
        payload = KeyValues.encode(
            mapOf(
                "mode" to mode.name.lowercase(),
                "name" to deviceName,
                "version" to appVersion,
                "width" to width.toString(),
                "height" to height.toString(),
                "audio" to if (hasAudio) "1" else "0",
                "sampleRate" to sampleRate.toString(),
                "channels" to channels.toString(),
                "id" to deviceId,
            ),
        ),
    )

    companion object {
        fun from(frame: Frame): Hello {
            if (frame.type != FrameType.HELLO) throw ProtocolException("Esperava HELLO, veio ${frame.type}")
            val m = KeyValues.decode(frame.payload)
            val mode = when (m["mode"]) {
                "mirror" -> SessionMode.MIRROR
                "control" -> SessionMode.CONTROL
                "remote" -> SessionMode.REMOTE
                else -> throw ProtocolException("Modo desconhecido: ${m["mode"]}")
            }
            return Hello(
                mode = mode,
                deviceName = m["name"].orEmpty().ifBlank { "Celular" }.take(80),
                appVersion = m["version"].orEmpty(),
                width = m["width"]?.toIntOrNull() ?: 0,
                height = m["height"]?.toIntOrNull() ?: 0,
                hasAudio = m["audio"] == "1",
                sampleRate = m["sampleRate"]?.toIntOrNull() ?: 48_000,
                channels = m["channels"]?.toIntOrNull() ?: 2,
                deviceId = m["id"].orEmpty().take(64),
            )
        }
    }
}

/** Pedido para o PC abrir um link de vídeo/áudio (modo [SessionMode.CONTROL]). */
data class PlayUrl(val url: String, val title: String? = null) {
    fun toFrame() = Frame(FrameType.PLAY_URL, payload = KeyValues.encode(buildMap {
        put("url", url)
        title?.let { put("title", it) }
    }))

    companion object {
        fun from(frame: Frame): PlayUrl {
            val m = KeyValues.decode(frame.payload)
            val url = m["url"]?.trim().orEmpty()
            if (!isPlayable(url)) throw ProtocolException("Link inválido")
            return PlayUrl(url, m["title"]?.take(200))
        }

        /** Só links http(s), rtsp e rtmp: nada de arquivos locais do PC nem esquemas estranhos. */
        fun isPlayable(url: String): Boolean {
            val scheme = url.substringBefore("://", "").lowercase()
            return scheme in setOf("http", "https", "rtsp", "rtmp") && url.length <= 4096 && url.none { it.isISOControl() }
        }
    }
}

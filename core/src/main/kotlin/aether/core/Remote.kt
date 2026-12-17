package aether.core

/**
 * Controle remoto do PC pelo celular (modo [SessionMode.REMOTE]).
 *
 * Fluxo: o celular manda HELLO com o próprio id. Se ainda não for autorizado, o PC mostra um
 * código na tela e responde [RemoteStatus.State.PAIRING]; o celular envia o código em
 * [FrameType.PAIR]. Autorizado, o PC responde [RemoteStatus.State.READY] e passa a executar os
 * [RemoteCommand] recebidos.
 */
sealed interface RemoteCommand {
    /** Tecla nomeada (ver [RemoteKey]). */
    data class Key(val key: RemoteKey) : RemoteCommand

    /** Move o mouse em pixels relativos. */
    data class Move(val dx: Int, val dy: Int) : RemoteCommand

    data class Click(val button: MouseButton = MouseButton.LEFT, val double: Boolean = false) : RemoteCommand

    /** Rolagem: positivo desce. */
    data class Scroll(val amount: Int) : RemoteCommand

    /** Texto digitado no celular (busca, login…). */
    data class Text(val text: String) : RemoteCommand

    /** Abre um serviço de streaming do [StreamingServices] em tela cheia. */
    data class Launch(val serviceId: String) : RemoteCommand

    fun toFrame(): Frame = Frame(FrameType.REMOTE, payload = KeyValues.encode(encode()))

    private fun encode(): Map<String, String> = when (this) {
        is Key -> mapOf("t" to "key", "k" to key.name.lowercase())
        is Move -> mapOf("t" to "move", "x" to dx.toString(), "y" to dy.toString())
        is Click -> mapOf("t" to "click", "b" to button.name.lowercase(), "d" to if (double) "1" else "0")
        is Scroll -> mapOf("t" to "scroll", "a" to amount.toString())
        is Text -> mapOf("t" to "text", "v" to text)
        is Launch -> mapOf("t" to "launch", "s" to serviceId)
    }

    companion object {
        /** Lê um comando; devolve null para comandos desconhecidos ou inválidos (versões futuras). */
        fun from(frame: Frame): RemoteCommand? {
            if (frame.type != FrameType.REMOTE) return null
            val m = KeyValues.decode(frame.payload)
            return when (m["t"]) {
                "key" -> RemoteKey.entries.firstOrNull { it.name.equals(m["k"], ignoreCase = true) }?.let(::Key)
                "move" -> Move(
                    (m["x"]?.toIntOrNull() ?: 0).coerceIn(-MAX_MOVE, MAX_MOVE),
                    (m["y"]?.toIntOrNull() ?: 0).coerceIn(-MAX_MOVE, MAX_MOVE),
                )
                "click" -> Click(MouseButton.entries.firstOrNull { it.name.equals(m["b"], true) } ?: MouseButton.LEFT, m["d"] == "1")
                "scroll" -> Scroll((m["a"]?.toIntOrNull() ?: 0).coerceIn(-50, 50))
                "text" -> m["v"]?.take(MAX_TEXT)?.takeIf { it.isNotEmpty() }?.let(::Text)
                "launch" -> m["s"]?.takeIf { StreamingServices.byId(it) != null }?.let(::Launch)
                else -> null
            }
        }

        const val MAX_MOVE = 2000
        const val MAX_TEXT = 500
    }
}

enum class MouseButton { LEFT, RIGHT, MIDDLE }

/** Teclas que o controle envia. Os players web (Netflix, Prime Video…) respondem a elas. */
enum class RemoteKey {
    UP, DOWN, LEFT, RIGHT, ENTER, BACK, ESCAPE, SPACE, BACKSPACE, TAB,
    FULLSCREEN, CLOSE_WINDOW,
    PLAY_PAUSE, NEXT_TRACK, PREV_TRACK,
    VOLUME_UP, VOLUME_DOWN, MUTE,

    /** Avança/volta 10 s nos players web (setas direita/esquerda). */
    SEEK_FORWARD, SEEK_BACK,
}

/** Resposta do PC na sessão de controle remoto. */
data class RemoteStatus(val state: State, val receiverName: String = "", val message: String? = null) {
    enum class State { PAIRING, READY, DENIED }

    fun toFrame() = Frame(FrameType.STATUS, payload = KeyValues.encode(buildMap {
        put("state", state.name.lowercase())
        put("name", receiverName)
        message?.let { put("msg", it) }
    }))

    companion object {
        fun from(frame: Frame): RemoteStatus? {
            if (frame.type != FrameType.STATUS) return null
            val m = KeyValues.decode(frame.payload)
            val st = State.entries.firstOrNull { it.name.equals(m["state"], true) } ?: return null
            return RemoteStatus(st, m["name"].orEmpty(), m["msg"])
        }
    }
}

/** Código digitado no celular para autorizar o controle. */
object PairCode {
    fun frame(code: String) = Frame(FrameType.PAIR, payload = KeyValues.encode(mapOf("code" to code)))
    fun from(frame: Frame): String? = if (frame.type == FrameType.PAIR) KeyValues.decode(frame.payload)["code"]?.trim() else null
}

/** Serviços abertos pelo modo TV: sempre o site oficial, com a conta do próprio usuário. */
data class StreamingService(val id: String, val name: String, val url: String, val color: Long)

object StreamingServices {
    val ALL = listOf(
        StreamingService("netflix", "Netflix", "https://www.netflix.com/browse", 0xFFE50914),
        StreamingService("prime", "Prime Video", "https://www.primevideo.com/", 0xFF00A8E1),
        StreamingService("hbomax", "HBO Max", "https://play.hbomax.com/", 0xFF5B2DD1),
        StreamingService("crunchyroll", "Crunchyroll", "https://www.crunchyroll.com/", 0xFFF47521),
        StreamingService("youtube", "YouTube", "https://www.youtube.com/", 0xFFFF0000),
    )

    fun byId(id: String): StreamingService? = ALL.firstOrNull { it.id == id }
}

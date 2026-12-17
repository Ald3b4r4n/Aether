package aether.desktop.remote

import aether.core.FrameReader
import aether.core.FrameType
import aether.core.FrameWriter
import aether.core.Hello
import aether.core.PairCode
import aether.core.RemoteCommand
import aether.core.RemoteStatus
import aether.core.StreamingServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors

/** Pedido de pareamento em andamento: o código aparece na tela do PC. */
data class PairRequest(val deviceName: String, val code: String)

/** Celulares autorizados a controlar o PC (id -> nome). */
interface TrustedRemotes {
    fun isTrusted(id: String): Boolean
    fun trust(id: String, name: String)
}

/**
 * Sessão de controle remoto: pareamento por código de 4 dígitos mostrado no PC e, depois,
 * execução dos comandos. Controlar teclado e mouse é poder total sobre o PC, então só celulares
 * autorizados aqui passam do pareamento.
 */
class RemoteHost(
    private val trusted: TrustedRemotes,
    private val receiverName: () -> String,
    private val launch: (aether.core.StreamingService) -> Unit,
    private val log: (String) -> Unit,
) {
    private val _pairing = MutableStateFlow<PairRequest?>(null)
    val pairing: StateFlow<PairRequest?> = _pairing.asStateFlow()

    private val _connected = MutableStateFlow<List<String>>(emptyList())
    val connected: StateFlow<List<String>> = _connected.asStateFlow()

    private val input by lazy { runCatching { RemoteInput() }.getOrNull() }
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "aether-remote-input").apply { isDaemon = true } }
    private val random = SecureRandom()
    @Volatile private var pairingSocket: Socket? = null

    /** Cancela o pedido na tela (botão Recusar): avisa o celular e derruba a conexão. */
    fun rejectPairing() {
        _pairing.value = null
        pairingSocket?.let { s ->
            runCatching { FrameWriter(s.getOutputStream()).write(RemoteStatus(RemoteStatus.State.DENIED, receiverName(), "Recusado no PC").toFrame()) }
            runCatching { s.close() }
        }
    }

    fun handle(socket: Socket, reader: FrameReader, hello: Hello, from: String) {
        socket.soTimeout = 60_000
        val writer = FrameWriter(socket.getOutputStream())
        if (hello.deviceId.isBlank()) {
            writer.write(RemoteStatus(RemoteStatus.State.DENIED, receiverName(), "Atualize o app do celular").toFrame())
            return
        }
        if (!trusted.isTrusted(hello.deviceId)) {
            socket.soTimeout = 120_000
            pairingSocket?.let { runCatching { it.close() } } // um pedido por vez: o novo substitui
            pairingSocket = socket
            val ok = try {
                pair(writer, reader, hello)
            } finally {
                if (pairingSocket === socket) pairingSocket = null
            }
            if (!ok) return
            socket.soTimeout = 60_000
        }

        writer.write(RemoteStatus(RemoteStatus.State.READY, receiverName()).toFrame())
        log("${hello.deviceName} conectou o controle remoto ($from)")
        _connected.value = _connected.value + hello.deviceName
        try {
            while (true) {
                val f = reader.read() ?: break
                when (f.type) {
                    FrameType.REMOTE -> RemoteCommand.from(f)?.let(::run)
                    FrameType.BYE -> break
                    else -> Unit
                }
            }
        } finally {
            _connected.value = _connected.value - hello.deviceName
            log("${hello.deviceName} desconectou o controle remoto")
        }
    }

    private fun pair(writer: FrameWriter, reader: FrameReader, hello: Hello): Boolean {
        val code = "%04d".format(random.nextInt(10_000))
        val request = PairRequest(hello.deviceName, code)
        _pairing.value = request
        log("${hello.deviceName} pediu para controlar o PC. Código: $code")
        writer.write(RemoteStatus(RemoteStatus.State.PAIRING, receiverName()).toFrame())
        try {
            var attempts = 0
            while (attempts < 3) {
                val f = reader.read() ?: return false
                if (_pairing.value !== request) {
                    writer.write(RemoteStatus(RemoteStatus.State.DENIED, receiverName(), "Recusado no PC").toFrame())
                    return false
                }
                val typed = PairCode.from(f) ?: continue
                attempts++
                if (typed == code) {
                    trusted.trust(hello.deviceId, hello.deviceName)
                    log("${hello.deviceName} autorizado a controlar o PC")
                    return true
                }
                val left = 3 - attempts
                writer.write(
                    RemoteStatus(
                        if (left > 0) RemoteStatus.State.PAIRING else RemoteStatus.State.DENIED,
                        receiverName(),
                        if (left > 0) "Código errado. Restam $left tentativas." else "Código errado. Peça um novo código.",
                    ).toFrame(),
                )
            }
            return false
        } finally {
            if (_pairing.value === request) _pairing.value = null
        }
    }

    private fun run(c: RemoteCommand) {
        executor.execute {
            runCatching {
                if (c is RemoteCommand.Launch) {
                    StreamingServices.byId(c.serviceId)?.let { s ->
                        log("Abrindo ${s.name}")
                        launch(s)
                    }
                } else {
                    input?.execute(c)
                }
            }.onFailure { log("Controle remoto: ${it.message}") }
        }
    }
}

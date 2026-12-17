package aether.android.remote

import aether.core.Frame
import aether.core.FrameReader
import aether.core.FrameType
import aether.core.FrameWriter
import aether.core.Hello
import aether.core.PairCode
import aether.core.ReceiverInfo
import aether.core.RemoteCommand
import aether.core.RemoteStatus
import aether.core.SessionMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

sealed interface RemoteState {
    data object Disconnected : RemoteState
    data class Connecting(val receiver: String) : RemoteState

    /** O PC mostra um código; a pessoa digita aqui. */
    data class Pairing(val receiver: String, val message: String? = null) : RemoteState
    data class Ready(val receiver: String) : RemoteState
    data class Failed(val message: String) : RemoteState
}

/**
 * Conexão do controle remoto com o PC. Uma thread lê as respostas do PC e outra envia os
 * comandos em ordem; movimentos do touchpad seguidos são somados para não encher a rede.
 */
class RemoteSession(private val deviceName: String, private val deviceId: String, private val appVersion: String) {
    private val _state = MutableStateFlow<RemoteState>(RemoteState.Disconnected)
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    @Volatile private var socket: Socket? = null
    @Volatile private var target: ReceiverInfo? = null
    private val queue = LinkedBlockingQueue<Frame>(256)
    private val moveLock = Any()
    private var pendingDx = 0
    private var pendingDy = 0

    val connectedTo: ReceiverInfo? get() = target.takeIf { _state.value is RemoteState.Ready || _state.value is RemoteState.Pairing }

    fun connect(receiver: ReceiverInfo) {
        disconnect()
        target = receiver
        _state.value = RemoteState.Connecting(receiver.name)
        Thread({ run(receiver) }, "aether-remote").apply { isDaemon = true }.start()
    }

    fun disconnect() {
        val s = socket ?: return
        socket = null
        queue.clear()
        runCatching { queue.offer(Frame(FrameType.BYE)) }
        Thread { runCatching { Thread.sleep(150); s.close() } }.start()
        _state.value = RemoteState.Disconnected
    }

    fun pair(code: String) = enqueue(PairCode.frame(code.trim()))

    fun send(command: RemoteCommand) {
        if (_state.value !is RemoteState.Ready) return
        enqueue(command.toFrame())
    }

    /** Movimento do touchpad: acumula e envia junto no próximo ciclo da fila. */
    fun move(dx: Float, dy: Float) {
        if (_state.value !is RemoteState.Ready) return
        synchronized(moveLock) {
            val first = pendingDx == 0 && pendingDy == 0
            pendingDx += dx.toInt()
            pendingDy += dy.toInt()
            if (first) enqueue(MOVE_MARKER)
        }
    }

    private fun enqueue(f: Frame) {
        if (!queue.offer(f)) {
            queue.clear()
            queue.offer(f)
        }
    }

    private fun run(receiver: ReceiverInfo) {
        val s = Socket()
        try {
            s.connect(InetSocketAddress(receiver.host, receiver.port), 4000)
            s.tcpNoDelay = true
            socket = s
            val writer = FrameWriter(s.getOutputStream())
            writer.writeHeader()
            writer.write(Hello(SessionMode.REMOTE, deviceName, appVersion, deviceId = deviceId).toFrame())
            Thread({ writeLoop(s, writer) }, "aether-remote-send").apply { isDaemon = true }.start()
            val reader = FrameReader(s.getInputStream())
            while (true) {
                val f = reader.read() ?: break
                val st = RemoteStatus.from(f) ?: continue
                _state.value = when (st.state) {
                    RemoteStatus.State.PAIRING -> RemoteState.Pairing(receiver.name, st.message)
                    RemoteStatus.State.READY -> RemoteState.Ready(receiver.name)
                    RemoteStatus.State.DENIED -> RemoteState.Failed(st.message ?: "O PC recusou o controle")
                }
                if (st.state == RemoteStatus.State.DENIED) break
            }
            if (socket === s && _state.value !is RemoteState.Failed) _state.value = RemoteState.Failed("O PC encerrou a conexão")
        } catch (e: IOException) {
            if (socket === s || socket == null && _state.value is RemoteState.Connecting) {
                _state.value = RemoteState.Failed(
                    if (_state.value is RemoteState.Connecting) "Não conectou em ${receiver.name}. O Aether 0.2 ou mais novo está aberto no PC?" else "Conexão perdida",
                )
            }
        } finally {
            if (socket === s) socket = null
            runCatching { s.close() }
        }
    }

    private fun writeLoop(s: Socket, writer: FrameWriter) {
        try {
            while (!s.isClosed) {
                val f = queue.poll(PING_EVERY_S, TimeUnit.SECONDS) ?: Frame(FrameType.PING)
                if (f === MOVE_MARKER) {
                    val (dx, dy) = synchronized(moveLock) { (pendingDx to pendingDy).also { pendingDx = 0; pendingDy = 0 } }
                    if (dx != 0 || dy != 0) writer.write(RemoteCommand.Move(dx, dy).toFrame())
                } else {
                    writer.write(f)
                    if (f.type == FrameType.BYE) break
                }
            }
        } catch (_: IOException) {
            runCatching { s.close() }
        }
    }

    private companion object {
        const val PING_EVERY_S = 20L
        val MOVE_MARKER = Frame(FrameType.PING)
    }
}

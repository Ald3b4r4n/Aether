package aether.desktop.mirror

import aether.core.Aether
import aether.core.Frame
import aether.core.FrameReader
import aether.core.FrameType
import aether.core.Hello
import aether.core.PlayUrl
import aether.core.RemoteCommand
import aether.core.RemoteKey
import aether.core.SessionMode
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/** Quem usa o servidor: o app do PC (abre o player, mostra o status). */
interface MirrorListener {
    /** Espelhamento começou: tocar [streamUrl] (MPEG-TS local) na tela. */
    fun mirrorStarted(hello: Hello, from: String, streamUrl: String)
    fun mirrorEnded(hello: Hello, reason: String?)
    fun playUrlRequested(request: PlayUrl, from: String, deviceName: String)

    /** Botões de volume do celular durante o espelhamento: volume do Aether no PC. */
    fun mirrorVolume(key: RemoteKey)
    fun log(text: String)
}

/**
 * Recebe as conexões do celular na porta [Aether.TCP_PORT]: espelhamento (vídeo H.264 + áudio
 * AAC, convertidos em MPEG-TS para o VLC) e comandos curtos como "tocar este link".
 * Só um espelhamento por vez: um novo substitui o anterior.
 */
class MirrorServer(
    private val listener: MirrorListener,
    /** Sessão de controle remoto (pareamento + teclado/mouse); cuida da conexão até o fim. */
    private val remote: (Socket, FrameReader, Hello, String) -> Unit,
) {
    private var server: ServerSocket? = null
    @Volatile private var active: Socket? = null

    fun start() {
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(Aether.TCP_PORT), 8)
        server = s
        Thread({
            while (!s.isClosed) {
                val c = try {
                    s.accept()
                } catch (_: IOException) {
                    break
                }
                Thread({ handle(c) }, "aether-mirror-conn").apply { isDaemon = true }.start()
            }
        }, "aether-mirror-accept").apply { isDaemon = true }.start()
    }

    fun stop() {
        runCatching { server?.close() }
        stopMirror()
    }

    /** Encerra o espelhamento atual (botão Parar no PC). */
    fun stopMirror() {
        active?.let { runCatching { it.close() } }
        active = null
    }

    private fun handle(socket: Socket) {
        val from = socket.inetAddress.hostAddress
        socket.use { s ->
            try {
                s.tcpNoDelay = true
                s.soTimeout = 15_000
                val reader = FrameReader(s.getInputStream())
                reader.readHeader()
                val hello = Hello.from(reader.read() ?: return)
                when (hello.mode) {
                    SessionMode.CONTROL -> control(reader, hello, from)
                    SessionMode.MIRROR -> mirror(s, reader, hello, from)
                    SessionMode.REMOTE -> remote(s, reader, hello, from)
                }
            } catch (_: SocketTimeoutException) {
                listener.log("Conexão de $from parou de responder")
            } catch (e: IOException) {
                if (active === s) listener.log("Conexão de $from encerrada: ${e.message}")
            } catch (e: Exception) {
                listener.log("Conexão de $from recusada: ${e.message}")
            }
        }
    }

    private fun control(reader: FrameReader, hello: Hello, from: String) {
        while (true) {
            val f = reader.read() ?: return
            when (f.type) {
                FrameType.PLAY_URL -> listener.playUrlRequested(PlayUrl.from(f), from, hello.deviceName)
                FrameType.BYE -> return
                else -> Unit
            }
        }
    }

    private fun mirror(s: Socket, reader: FrameReader, hello: Hello, from: String) {
        // Um espelhamento novo substitui o anterior.
        active?.let { old -> if (old !== s) runCatching { old.close() } }
        active = s
        val muxerRef = java.util.concurrent.atomic.AtomicReference<TsMuxer?>()
        val stream = LocalStream { muxerRef.get()?.restartAtNextKeyFrame() }
        val muxer = TsMuxer(hello.hasAudio, hello.sampleRate, hello.channels, stream::write).also { muxerRef.set(it) }
        var reason: String? = null
        try {
            listener.log("${hello.deviceName} começou a espelhar (${hello.width}×${hello.height}${if (hello.hasAudio) ", com áudio" else ", sem áudio"})")
            listener.mirrorStarted(hello, from, stream.url)
            loop@ while (true) {
                val f: Frame = reader.read() ?: break
                when (f.type) {
                    FrameType.VIDEO_CONFIG -> muxer.setVideoConfig(f.payload)
                    FrameType.VIDEO -> muxer.writeVideo(f.payload, f.ptsUs, f.isKey)
                    FrameType.AUDIO -> muxer.writeAudio(f.payload, f.ptsUs)
                    FrameType.REMOTE -> (RemoteCommand.from(f) as? RemoteCommand.Key)?.let { listener.mirrorVolume(it.key) }
                    FrameType.BYE -> { reason = "o celular parou o espelhamento"; break@loop }
                    else -> Unit
                }
            }
        } catch (e: IOException) {
            reason = if (active === s) "conexão perdida" else "encerrado no PC"
        } finally {
            stream.close()
            val wasActive = active === s
            if (wasActive) active = null
            if (wasActive) listener.mirrorEnded(hello, reason)
            listener.log("${hello.deviceName} parou de espelhar" + (reason?.let { " ($it)" } ?: ""))
        }
    }
}

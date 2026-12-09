package aether.android.mirror

import aether.core.Frame
import aether.core.FrameType
import aether.core.FrameWriter
import aether.core.Hello
import aether.core.PlayUrl
import aether.core.SessionMode
import java.net.InetSocketAddress
import java.net.Socket

/** Comandos curtos para o PC (conexão rápida em modo CONTROL). Bloqueante: use fora da main thread. */
object ReceiverClient {
    fun playUrl(host: String, port: Int, deviceName: String, appVersion: String, url: String, title: String?) {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), 4000)
            s.soTimeout = 4000
            val w = FrameWriter(s.getOutputStream())
            w.writeHeader()
            w.write(Hello(SessionMode.CONTROL, deviceName, appVersion).toFrame())
            w.write(PlayUrl(url, title).toFrame())
            w.write(Frame(FrameType.BYE))
        }
    }

    /** Primeiro link http(s) dentro de um texto compartilhado ("Olha este vídeo: https://…"). */
    fun extractUrl(text: String?): String? =
        text?.let { Regex("""(https?|rtsp|rtmp)://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(it)?.value?.trimEnd('.', ',', ')', ']') }
}

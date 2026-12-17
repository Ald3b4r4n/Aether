package aether.desktop

import aether.core.FrameReader
import aether.core.FrameWriter
import aether.core.Hello
import aether.core.PairCode
import aether.core.RemoteCommand
import aether.core.RemoteStatus
import aether.core.SessionMode
import aether.core.StreamingService
import aether.desktop.remote.RemoteHost
import aether.desktop.remote.TrustedRemotes
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RemoteHostTest {
    private class MemoryTrust : TrustedRemotes {
        val ids = mutableMapOf<String, String>()
        override fun isTrusted(id: String) = id in ids
        override fun trust(id: String, name: String) { ids[id] = name }
    }

    @Test
    fun pareiaComCodigoEExecutaComandos() {
        val trust = MemoryTrust()
        val launched = LinkedBlockingQueue<StreamingService>()
        val host = RemoteHost(trust, { "PC de teste" }, { launched.add(it) }, {})
        ServerSocket(0).use { server ->
            Thread {
                val s = server.accept()
                s.use {
                    val r = FrameReader(it.getInputStream())
                    r.readHeader()
                    host.handle(it, r, Hello.from(r.read()!!), "127.0.0.1")
                }
            }.apply { isDaemon = true }.start()

            Socket("127.0.0.1", server.localPort).use { c ->
                c.soTimeout = 5000
                val w = FrameWriter(c.getOutputStream())
                val r = FrameReader(c.getInputStream())
                w.writeHeader()
                w.write(Hello(SessionMode.REMOTE, "Celular", "0.2.0", deviceId = "cel-1").toFrame())
                assertEquals(RemoteStatus.State.PAIRING, RemoteStatus.from(r.read()!!)!!.state)

                var code: String? = null
                repeat(50) { if (code == null) { code = host.pairing.value?.code; Thread.sleep(20) } }
                val right = code!!
                val wrong = if (right == "0000") "1111" else "0000"

                w.write(PairCode.frame(wrong))
                val retry = RemoteStatus.from(r.read()!!)!!
                assertEquals(RemoteStatus.State.PAIRING, retry.state)
                assertTrue(retry.message!!.contains("errado"))

                w.write(PairCode.frame(right))
                assertEquals(RemoteStatus.State.READY, RemoteStatus.from(r.read()!!)!!.state)
                assertEquals("Celular", trust.ids["cel-1"])

                w.write(RemoteCommand.Launch("youtube").toFrame())
                assertEquals("youtube", launched.poll(3, TimeUnit.SECONDS)?.id)
            }
        }
    }

    @Test
    fun celularAutorizadoNaoPedeCodigoDeNovo() {
        val trust = MemoryTrust().apply { ids["cel-2"] = "Celular" }
        val host = RemoteHost(trust, { "PC" }, {}, {})
        ServerSocket(0).use { server ->
            Thread {
                server.accept().use {
                    val r = FrameReader(it.getInputStream())
                    r.readHeader()
                    host.handle(it, r, Hello.from(r.read()!!), "127.0.0.1")
                }
            }.apply { isDaemon = true }.start()
            Socket("127.0.0.1", server.localPort).use { c ->
                c.soTimeout = 5000
                val w = FrameWriter(c.getOutputStream())
                w.writeHeader()
                w.write(Hello(SessionMode.REMOTE, "Celular", "0.2.0", deviceId = "cel-2").toFrame())
                assertEquals(RemoteStatus.State.READY, RemoteStatus.from(FrameReader(c.getInputStream()).read()!!)!!.state)
            }
        }
    }
}

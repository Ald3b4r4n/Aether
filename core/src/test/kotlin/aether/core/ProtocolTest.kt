package aether.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolTest {
    @Test
    fun framesRoundTrip() {
        val out = ByteArrayOutputStream()
        val w = FrameWriter(out)
        w.writeHeader()
        val hello = Hello(SessionMode.MIRROR, "Pixel\nda Ana", "0.1.0", 1920, 1080, hasAudio = true)
        w.write(hello.toFrame())
        w.write(Frame(FrameType.VIDEO, 123_456, FrameFlags.KEY, byteArrayOf(0, 0, 0, 1, 0x65)))
        w.write(Frame(FrameType.BYE))

        val r = FrameReader(ByteArrayInputStream(out.toByteArray()))
        assertEquals(Aether.PROTOCOL_VERSION, r.readHeader())
        assertEquals(hello, Hello.from(r.read()!!))
        val v = r.read()!!
        assertEquals(FrameType.VIDEO, v.type)
        assertEquals(123_456, v.ptsUs)
        assertTrue(v.isKey)
        assertEquals(5, v.payload.size)
        assertEquals(FrameType.BYE, r.read()!!.type)
        assertNull(r.read())
    }

    @Test
    fun rejectsForeignConnections() {
        val r = FrameReader(ByteArrayInputStream("GET / HTTP/1.1\r\n".toByteArray()))
        assertFailsWith<ProtocolException> { r.readHeader() }
    }

    @Test
    fun truncatedFrameFails() {
        val out = ByteArrayOutputStream()
        FrameWriter(out).write(Frame(FrameType.VIDEO, 0, 0, ByteArray(100)))
        val bytes = out.toByteArray().copyOf(50)
        assertFailsWith<ProtocolException> { FrameReader(ByteArrayInputStream(bytes)).read() }
    }

    @Test
    fun playUrlOnlyAcceptsNetworkLinks() {
        val f = PlayUrl("https://exemplo.com/video.mp4", "Vídeo").toFrame()
        assertEquals("https://exemplo.com/video.mp4", PlayUrl.from(f).url)
        assertFalse(PlayUrl.isPlayable("file:///C:/Windows/win.ini"))
        assertFalse(PlayUrl.isPlayable("javascript:alert(1)"))
        assertFailsWith<ProtocolException> { PlayUrl.from(PlayUrl("C:\\x.mp4").toFrame()) }
    }

    @Test
    fun discoveryReplyParses() {
        val data = DiscoveryMessages.reply("abc", "Aether - SALA", 47800, "0.1.0")
        val info = DiscoveryMessages.parseReply(data, data.size, InetAddress.getByName("192.168.0.20"))
        assertNotNull(info)
        assertEquals("Aether - SALA", info.name)
        assertEquals("192.168.0.20", info.host)
        assertEquals(47800, info.port)
        assertNull(DiscoveryMessages.parseReply("lixo".toByteArray(), 4, InetAddress.getLoopbackAddress()))
    }

    @Test
    fun subnetMatching() {
        val a = InetAddress.getByName("192.168.1.10") as Inet4Address
        val b = InetAddress.getByName("192.168.1.200") as Inet4Address
        val c = InetAddress.getByName("192.168.2.5") as Inet4Address
        assertTrue(LocalAddresses.sameSubnet(a, b, 24))
        assertFalse(LocalAddresses.sameSubnet(a, c, 24))
        assertTrue(LocalAddresses.sameSubnet(a, c, 16))
    }
}

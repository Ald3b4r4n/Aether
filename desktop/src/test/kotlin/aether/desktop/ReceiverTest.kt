package aether.desktop

import aether.desktop.dlna.DlnaRenderer
import aether.desktop.dlna.RendererBackend
import aether.desktop.dlna.Upnp
import aether.desktop.dlna.UpnpTime
import aether.desktop.mirror.TsMuxer
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TsMuxerTest {
    @Test
    fun patMatchesReferenceCrc() {
        // PAT de referência (programa 1 -> PMT 0x1000), CRC conhecido 0x2AB104B2.
        val pat = byteArrayOf(0x00, 0xB0.toByte(), 0x0D, 0x00, 0x01, 0xC1.toByte(), 0x00, 0x00, 0x00, 0x01, 0xF0.toByte(), 0x00)
        assertEquals(0x2AB104B2, TsMuxer.crc32(pat, 0, pat.size))
    }

    @Test
    fun outputIsAlignedTransportStream() {
        val out = ByteArrayOutputStream()
        val mux = TsMuxer(hasAudio = true) { out.write(it) }
        mux.setVideoConfig(byteArrayOf(0, 0, 0, 1, 0x67, 0x42, 0, 0x1F, 0, 0, 0, 1, 0x68, 0xCE.toByte()))
        mux.writeAudio(ByteArray(300), 0) // antes do primeiro quadro-chave: descartado
        mux.writeVideo(byteArrayOf(0, 0, 0, 1, 0x41) + ByteArray(500), 0, key = false) // espera quadro-chave
        assertEquals(0, out.size())
        for (k in 0 until 30) {
            mux.writeVideo(byteArrayOf(0, 0, 0, 1, if (k == 0) 0x65 else 0x41) + ByteArray(1000 + k * 37), k * 33_333L, key = k == 0)
            mux.writeAudio(ByteArray(200 + k), k * 21_333L)
        }
        val ts = out.toByteArray()
        assertTrue(ts.isNotEmpty())
        assertEquals(0, ts.size % TsMuxer.PACKET)
        val cc = HashMap<Int, Int>()
        for (i in ts.indices step TsMuxer.PACKET) {
            assertEquals(TsMuxer.SYNC, ts[i])
            val pid = ((ts[i + 1].toInt() and 0x1F) shl 8) or (ts[i + 2].toInt() and 0xFF)
            val c = ts[i + 3].toInt() and 0x0F
            cc[pid]?.let { assertEquals((it + 1) and 0x0F, c, "contador de continuidade do PID $pid") }
            cc[pid] = c
        }
        assertTrue(TsMuxer.PID_VIDEO in cc && TsMuxer.PID_AUDIO in cc && 0 in cc && TsMuxer.PID_PMT in cc)
    }
}

class UpnpTest {
    @Test
    fun timeFormat() {
        assertEquals("0:00:00", UpnpTime.format(0))
        assertEquals("1:02:03", UpnpTime.format(3_723_400))
        assertEquals(3_723_500, UpnpTime.parse("1:02:03.5"))
        assertEquals(65_000, UpnpTime.parse("00:01:05"))
        assertNull(UpnpTime.parse("1:99:00"))
        assertNull(UpnpTime.parse("abc"))
    }

    @Test
    fun parsesSoapAndDidlTitle() {
        val didl = "&lt;DIDL-Lite&gt;&lt;item&gt;&lt;dc:title&gt;Férias &amp;amp; praia&lt;/dc:title&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;"
        val body = """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>
            <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID>
            <CurrentURI>http://192.168.0.5/v.mp4</CurrentURI><CurrentURIMetaData>$didl</CurrentURIMetaData></u:SetAVTransportURI>
            </s:Body></s:Envelope>"""
        val call = Upnp.parseSoap(body.toByteArray())
        assertEquals("SetAVTransportURI", call.action)
        assertEquals("http://192.168.0.5/v.mp4", call.args["CurrentURI"])
        assertEquals("Férias & praia", Upnp.titleFromDidl(call.args["CurrentURIMetaData"]!!))
    }

    @Test
    fun rejectsXmlEntities() {
        val evil = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///C:/Windows/win.ini">]><x>&e;</x>"""
        val r = runCatching { Upnp.parseSoap(evil.toByteArray()) }
        assertTrue(r.exceptionOrNull() is Upnp.SoapFault)
    }

    @Test
    fun rendererAnswersControlPoint() {
        val backend = object : RendererBackend {
            var uri: String? = null
            var playing = false
            var vol = 40
            override fun setUri(uri: String, title: String?, controller: String) { this.uri = uri }
            override fun play() { playing = true }
            override fun pause() { playing = false }
            override fun stop() { playing = false }
            override fun seek(ms: Long) {}
            override fun positionMs() = 61_000L
            override fun durationMs() = 3_600_000L
            override fun transportState() = if (playing) "PLAYING" else if (uri == null) "NO_MEDIA_PRESENT" else "STOPPED"
            override fun volume() = vol
            override fun setVolume(v: Int) { vol = v }
            override fun muted() = false
            override fun setMuted(m: Boolean) {}
        }
        val r = DlnaRenderer("uuid:teste", { "Aether (Teste)" }, "0.1.0", backend, null) {}
        r.start()
        try {
            val http = HttpClient.newHttpClient()
            val base = "http://127.0.0.1:${r.port}"
            val desc = http.send(HttpRequest.newBuilder(URI("$base/description.xml")).build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(200, desc.statusCode())
            assertTrue("Aether (Teste)" in desc.body() && Upnp.DEVICE_TYPE in desc.body())

            fun soap(service: Upnp.Service, action: String, args: String): HttpResponse<String> {
                val body = """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:$action xmlns:u="${service.type}">$args</u:$action></s:Body></s:Envelope>"""
                return http.send(
                    HttpRequest.newBuilder(URI(base + service.controlUrl))
                        .header("Content-Type", "text/xml; charset=\"utf-8\"")
                        .header("SOAPACTION", "\"${service.type}#$action\"")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
            }
            assertEquals(200, soap(Upnp.AV_TRANSPORT, "SetAVTransportURI", "<InstanceID>0</InstanceID><CurrentURI>http://x/v.mp4</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>").statusCode())
            assertEquals("http://x/v.mp4", backend.uri)
            assertEquals(200, soap(Upnp.AV_TRANSPORT, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>").statusCode())
            val info = soap(Upnp.AV_TRANSPORT, "GetTransportInfo", "<InstanceID>0</InstanceID>").body()
            assertTrue("<CurrentTransportState>PLAYING</CurrentTransportState>" in info)
            val pos = soap(Upnp.AV_TRANSPORT, "GetPositionInfo", "<InstanceID>0</InstanceID>").body()
            assertTrue("<RelTime>0:01:01</RelTime>" in pos && "<TrackDuration>1:00:00</TrackDuration>" in pos)
            soap(Upnp.RENDERING_CONTROL, "SetVolume", "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>75</DesiredVolume>")
            assertEquals(75, backend.vol)
            val bad = soap(Upnp.AV_TRANSPORT, "SetAVTransportURI", "<InstanceID>0</InstanceID><CurrentURI>file:///C:/x</CurrentURI>")
            assertEquals(500, bad.statusCode())
            assertTrue("<errorCode>716</errorCode>" in bad.body())
            val scpd = http.send(HttpRequest.newBuilder(URI(base + Upnp.AV_TRANSPORT.scpdUrl)).build(), HttpResponse.BodyHandlers.ofString())
            assertTrue("<name>SetAVTransportURI</name>" in scpd.body())
        } finally {
            r.stop()
        }
    }
}

package aether.desktop.dlna

import aether.core.Aether
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** O que o receptor DLNA controla (no app, o player do VLC). */
interface RendererBackend {
    /** Nova mídia escolhida pelo app de controle; ainda não começa a tocar. */
    fun setUri(uri: String, title: String?, controller: String)
    fun play()
    fun pause()
    fun stop()
    fun seek(ms: Long)
    fun positionMs(): Long
    fun durationMs(): Long

    /** STOPPED, PLAYING, PAUSED_PLAYBACK, TRANSITIONING ou NO_MEDIA_PRESENT. */
    fun transportState(): String
    fun volume(): Int
    fun setVolume(v: Int)
    fun muted(): Boolean
    fun setMuted(m: Boolean)
}

/**
 * Digital Media Renderer (UPnP AV / DLNA): servidor HTTP com a descrição do aparelho, controle
 * SOAP dos serviços AVTransport, RenderingControl e ConnectionManager e eventos (GENA).
 */
class DlnaRenderer(
    private val udn: String,
    private val friendlyName: () -> String,
    private val version: String,
    private val backend: RendererBackend,
    private val icon: ByteArray?,
    private val log: (String) -> Unit,
) {
    private var server: HttpServer? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "aether-dlna").apply { isDaemon = true } }
    private val ticker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "aether-dlna-events").apply { isDaemon = true } }
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).version(HttpClient.Version.HTTP_1_1).executor(pool).build()

    private var currentUri = ""
    private var currentMeta = ""
    private var nextUri = ""
    private var nextMeta = ""

    val port: Int get() = server?.address?.port ?: Aether.DLNA_HTTP_PORT

    fun start() {
        val s = try {
            HttpServer.create(InetSocketAddress(Aether.DLNA_HTTP_PORT), 32)
        } catch (_: BindException) {
            HttpServer.create(InetSocketAddress(0), 32)
        }
        s.executor = pool
        s.createContext("/") { ex ->
            try {
                handle(ex)
            } catch (e: Exception) {
                runCatching { send(ex, 500, "text/plain", (e.message ?: "erro").toByteArray()) }
            } finally {
                ex.close()
            }
        }
        s.start()
        server = s
        ticker.scheduleWithFixedDelay(::pushChanges, 1, 1, TimeUnit.SECONDS)
    }

    fun stop() {
        server?.stop(0)
        server = null
        ticker.shutdownNow()
        pool.shutdownNow()
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        val method = ex.requestMethod.uppercase()
        when {
            path == "/description.xml" -> send(ex, 200, XML, Upnp.deviceDescription(udn, friendlyName(), version, PORTFOLIO, Aether.REPO_URL).toByteArray())
            path == "/icon.png" && icon != null -> send(ex, 200, "image/png", icon)
            else -> {
                val service = Upnp.SERVICES.firstOrNull { path.startsWith("/${it.path}/") } ?: return send(ex, 404, "text/plain", "não encontrado".toByteArray())
                when {
                    path == service.scpdUrl -> send(ex, 200, XML, Upnp.scpd(service).toByteArray())
                    path == service.controlUrl && method == "POST" -> control(ex, service)
                    path == service.eventUrl && method == "SUBSCRIBE" -> subscribe(ex, service)
                    path == service.eventUrl && method == "UNSUBSCRIBE" -> unsubscribe(ex)
                    else -> send(ex, 405, "text/plain", ByteArray(0))
                }
            }
        }
    }

    // ------------------------------------------------------------------ controle (SOAP)

    private fun control(ex: HttpExchange, service: Upnp.Service) {
        val body = ex.requestBody.use { it.readNBytes(MAX_BODY) }
        val reply = try {
            val call = Upnp.parseSoap(body)
            val out = when (service) {
                Upnp.AV_TRANSPORT -> avTransport(call, ex.remoteAddress.address.hostAddress)
                Upnp.RENDERING_CONTROL -> renderingControl(call)
                else -> connectionManager(call)
            }
            Upnp.soapResponse(service.type, call.action, out)
        } catch (f: Upnp.SoapFault) {
            return send(ex, 500, XML, Upnp.soapFault(f.code, f.description).toByteArray())
        }
        send(ex, 200, XML, reply.toByteArray())
        pool.execute(::pushChanges)
    }

    private fun avTransport(call: Upnp.SoapCall, remote: String): List<Pair<String, String>> {
        val a = call.args
        return when (call.action) {
            "SetAVTransportURI" -> {
                val uri = a["CurrentURI"].orEmpty().trim()
                if (!uri.startsWith("http://", true) && !uri.startsWith("https://", true) && !uri.startsWith("rtsp://", true)) {
                    throw Upnp.SoapFault(716, "Resource not found")
                }
                currentUri = uri
                currentMeta = a["CurrentURIMetaData"].orEmpty()
                val title = Upnp.titleFromDidl(currentMeta)
                log("DLNA: $remote enviou ${title ?: uri}")
                backend.setUri(uri, title, remote)
                emptyList()
            }
            "SetNextAVTransportURI" -> {
                nextUri = a["NextURI"].orEmpty()
                nextMeta = a["NextURIMetaData"].orEmpty()
                emptyList()
            }
            "GetMediaInfo" -> listOf(
                "NrTracks" to if (currentUri.isEmpty()) "0" else "1",
                "MediaDuration" to UpnpTime.format(backend.durationMs()),
                "CurrentURI" to currentUri,
                "CurrentURIMetaData" to currentMeta,
                "NextURI" to nextUri,
                "NextURIMetaData" to nextMeta,
                "PlayMedium" to if (currentUri.isEmpty()) "NONE" else "NETWORK",
                "RecordMedium" to "NOT_IMPLEMENTED",
                "WriteStatus" to "NOT_IMPLEMENTED",
            )
            "GetTransportInfo" -> listOf(
                "CurrentTransportState" to backend.transportState(),
                "CurrentTransportStatus" to "OK",
                "CurrentSpeed" to "1",
            )
            "GetPositionInfo" -> {
                val dur = UpnpTime.format(backend.durationMs())
                val pos = UpnpTime.format(backend.positionMs())
                listOf(
                    "Track" to if (currentUri.isEmpty()) "0" else "1",
                    "TrackDuration" to dur,
                    "TrackMetaData" to currentMeta,
                    "TrackURI" to currentUri,
                    "RelTime" to pos,
                    "AbsTime" to pos,
                    "RelCount" to "2147483647",
                    "AbsCount" to "2147483647",
                )
            }
            "GetDeviceCapabilities" -> listOf("PlayMedia" to "NETWORK", "RecMedia" to "NOT_IMPLEMENTED", "RecQualityModes" to "NOT_IMPLEMENTED")
            "GetTransportSettings" -> listOf("PlayMode" to "NORMAL", "RecQualityMode" to "NOT_IMPLEMENTED")
            "GetCurrentTransportActions" -> listOf("Actions" to currentActions())
            "Play" -> {
                if (currentUri.isEmpty()) throw Upnp.SoapFault(701, "Transition not available")
                backend.play(); emptyList()
            }
            "Pause" -> { backend.pause(); emptyList() }
            "Stop" -> { backend.stop(); emptyList() }
            "Seek" -> {
                val unit = a["Unit"].orEmpty()
                if (unit != "REL_TIME" && unit != "ABS_TIME") throw Upnp.SoapFault(710, "Seek mode not supported")
                val ms = UpnpTime.parse(a["Target"].orEmpty()) ?: throw Upnp.SoapFault(711, "Illegal seek target")
                backend.seek(ms); emptyList()
            }
            "Next", "Previous" -> emptyList()
            else -> throw Upnp.SoapFault(401, "Invalid Action")
        }
    }

    private fun renderingControl(call: Upnp.SoapCall): List<Pair<String, String>> = when (call.action) {
        "ListPresets" -> listOf("CurrentPresetNameList" to "FactoryDefaults")
        "SelectPreset" -> emptyList()
        "GetVolume" -> listOf("CurrentVolume" to backend.volume().toString())
        "SetVolume" -> {
            val v = call.args["DesiredVolume"]?.trim()?.toIntOrNull() ?: throw Upnp.SoapFault(402, "Invalid Args")
            backend.setVolume(v.coerceIn(0, 100)); emptyList()
        }
        "GetMute" -> listOf("CurrentMute" to if (backend.muted()) "1" else "0")
        "SetMute" -> {
            val m = call.args["DesiredMute"]?.trim()?.lowercase()
            backend.setMuted(m == "1" || m == "true" || m == "yes"); emptyList()
        }
        else -> throw Upnp.SoapFault(401, "Invalid Action")
    }

    private fun connectionManager(call: Upnp.SoapCall): List<Pair<String, String>> = when (call.action) {
        "GetProtocolInfo" -> listOf("Source" to "", "Sink" to Upnp.SINK_PROTOCOL_INFO)
        "GetCurrentConnectionIDs" -> listOf("ConnectionIDs" to "0")
        "GetCurrentConnectionInfo" -> listOf(
            "RcsID" to "0", "AVTransportID" to "0", "ProtocolInfo" to "", "PeerConnectionManager" to "",
            "PeerConnectionID" to "-1", "Direction" to "Input", "Status" to "OK",
        )
        else -> throw Upnp.SoapFault(401, "Invalid Action")
    }

    private fun currentActions(): String = when (backend.transportState()) {
        "PLAYING" -> "Pause,Stop,Seek"
        "PAUSED_PLAYBACK" -> "Play,Stop,Seek"
        "NO_MEDIA_PRESENT" -> ""
        else -> "Play,Stop"
    }

    // ------------------------------------------------------------------ eventos (GENA)

    private class Subscription(val sid: String, val service: Upnp.Service, var callbacks: List<String>, @Volatile var expires: Long) {
        val seq = AtomicLong(0)
        @Volatile var lastSent: String? = null
    }

    private val subs = ConcurrentHashMap<String, Subscription>()

    private fun subscribe(ex: HttpExchange, service: Upnp.Service) {
        val h = ex.requestHeaders
        val timeout = h.getFirst("TIMEOUT")?.substringAfter("Second-", "")?.toLongOrNull()?.coerceIn(60, 7200) ?: 1800
        val sid = h.getFirst("SID")
        if (sid != null) {
            val s = subs[sid] ?: return send(ex, 412, "text/plain", ByteArray(0))
            s.expires = System.currentTimeMillis() + timeout * 1000
            ex.responseHeaders.add("SID", sid)
        } else {
            if (h.getFirst("NT") != "upnp:event") return send(ex, 412, "text/plain", ByteArray(0))
            val callbacks = Regex("<([^>]+)>").findAll(h.getFirst("CALLBACK").orEmpty()).map { it.groupValues[1] }
                .filter { it.startsWith("http://") }.toList()
            if (callbacks.isEmpty()) return send(ex, 412, "text/plain", ByteArray(0))
            val newSid = "uuid:" + UUID.randomUUID()
            val s = Subscription(newSid, service, callbacks, System.currentTimeMillis() + timeout * 1000)
            subs[newSid] = s
            ex.responseHeaders.add("SID", newSid)
            // Evento inicial com o estado atual, logo depois da resposta.
            pool.execute { Thread.sleep(100); sendEvent(s, force = true) }
        }
        ex.responseHeaders.add("TIMEOUT", "Second-$timeout")
        ex.responseHeaders.add("SERVER", "Aether/$version UPnP/1.0")
        ex.sendResponseHeaders(200, -1)
    }

    private fun unsubscribe(ex: HttpExchange) {
        val sid = ex.requestHeaders.getFirst("SID")
        if (sid == null || subs.remove(sid) == null) return send(ex, 412, "text/plain", ByteArray(0))
        ex.sendResponseHeaders(200, -1)
    }

    /** Chamado a cada segundo e após cada comando: envia o que mudou para quem assinou. */
    private fun pushChanges() {
        val now = System.currentTimeMillis()
        subs.values.removeIf { it.expires < now }
        subs.values.forEach { sendEvent(it, force = false) }
    }

    private fun sendEvent(s: Subscription, force: Boolean) {
        val body = runCatching { eventBody(s.service) }.getOrNull() ?: return
        synchronized(s) {
            if (!force && body == s.lastSent) return
            s.lastSent = body
        }
        val seq = s.seq.getAndIncrement()
        s.callbacks.forEach { cb ->
            val uri = runCatching { URI(cb) }.getOrNull() ?: return@forEach
            val req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "text/xml; charset=\"utf-8\"")
                .header("NT", "upnp:event")
                .header("NTS", "upnp:propchange")
                .header("SID", s.sid)
                .header("SEQ", seq.toString())
                .method("NOTIFY", HttpRequest.BodyPublishers.ofString(body))
                .build()
            http.sendAsync(req, HttpResponse.BodyHandlers.discarding())
        }
    }

    private fun eventBody(service: Upnp.Service): String {
        val props: List<Pair<String, String>> = when (service) {
            Upnp.AV_TRANSPORT -> {
                val state = backend.transportState()
                val dur = UpnpTime.format(backend.durationMs())
                val inner = buildString {
                    append("""<Event xmlns="urn:schemas-upnp-org:metadata-1-0/AVT/"><InstanceID val="0">""")
                    append("""<TransportState val="$state"/><TransportStatus val="OK"/>""")
                    append("""<CurrentTransportActions val="${currentActions()}"/>""")
                    append("""<AVTransportURI val="${Upnp.xml(currentUri)}"/><CurrentTrackURI val="${Upnp.xml(currentUri)}"/>""")
                    append("""<CurrentMediaDuration val="$dur"/><CurrentTrackDuration val="$dur"/>""")
                    append("""<NumberOfTracks val="${if (currentUri.isEmpty()) 0 else 1}"/><CurrentTrack val="${if (currentUri.isEmpty()) 0 else 1}"/>""")
                    append("</InstanceID></Event>")
                }
                listOf("LastChange" to inner)
            }
            Upnp.RENDERING_CONTROL -> {
                val inner = """<Event xmlns="urn:schemas-upnp-org:metadata-1-0/RCS/"><InstanceID val="0"><Volume channel="Master" val="${backend.volume()}"/><Mute channel="Master" val="${if (backend.muted()) 1 else 0}"/><PresetNameList val="FactoryDefaults"/></InstanceID></Event>"""
                listOf("LastChange" to inner)
            }
            else -> listOf("SourceProtocolInfo" to "", "SinkProtocolInfo" to Upnp.SINK_PROTOCOL_INFO, "CurrentConnectionIDs" to "0")
        }
        return buildString {
            append("""<?xml version="1.0" encoding="utf-8"?><e:propertyset xmlns:e="urn:schemas-upnp-org:event-1-0">""")
            props.forEach { (k, v) -> append("<e:property><$k>").append(Upnp.xml(v)).append("</$k></e:property>") }
            append("</e:propertyset>")
        }
    }

    private fun send(ex: HttpExchange, code: Int, type: String, body: ByteArray) {
        ex.responseHeaders.add("Content-Type", type)
        ex.responseHeaders.add("Server", "Aether/$version UPnP/1.0")
        if (ex.requestMethod.equals("HEAD", true)) {
            ex.sendResponseHeaders(code, -1)
            return
        }
        ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) {
            try {
                ex.responseBody.use { it.write(body) }
            } catch (_: IOException) {
                // o app desconectou
            }
        }
    }

    private companion object {
        const val XML = "text/xml; charset=\"utf-8\""
        const val MAX_BODY = 256 * 1024
        const val PORTFOLIO = "https://www.antoniorafael.com.br/"
    }
}

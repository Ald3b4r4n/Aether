package aether.desktop.dlna

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/** Tipos e textos fixos do receptor UPnP AV (DLNA Digital Media Renderer). */
object Upnp {
    const val DEVICE_TYPE = "urn:schemas-upnp-org:device:MediaRenderer:1"
    const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"
    const val RCS = "urn:schemas-upnp-org:service:RenderingControl:1"
    const val CMS = "urn:schemas-upnp-org:service:ConnectionManager:1"

    /** Formatos aceitos (o VLC toca praticamente tudo; a lista ajuda apps que filtram por tipo). */
    val SINK_PROTOCOL_INFO = listOf(
        "video/mp4", "video/x-matroska", "video/webm", "video/mpeg", "video/mp2t", "video/quicktime", "video/x-msvideo",
        "video/x-flv", "video/3gpp", "video/x-ms-wmv", "application/vnd.apple.mpegurl", "application/x-mpegURL",
        "application/dash+xml", "audio/mpeg", "audio/mp4", "audio/aac", "audio/flac", "audio/x-flac", "audio/ogg",
        "audio/wav", "audio/x-wav", "audio/L16", "audio/x-ms-wma", "image/jpeg", "image/png",
    ).joinToString(",") { "http-get:*:$it:*" }

    data class Arg(val name: String, val out: Boolean, val variable: String)
    data class Action(val name: String, val args: List<Arg>)
    data class Variable(val name: String, val type: String, val events: Boolean = false, val allowed: List<String> = emptyList(), val range: IntRange? = null)
    data class Service(val type: String, val id: String, val path: String, val actions: List<Action>, val variables: List<Variable>) {
        val scpdUrl get() = "/$path/scpd.xml"
        val controlUrl get() = "/$path/control"
        val eventUrl get() = "/$path/event"
    }

    private fun i(name: String, v: String) = Arg(name, false, v)
    private fun o(name: String, v: String) = Arg(name, true, v)
    private const val IID = "A_ARG_TYPE_InstanceID"

    val AV_TRANSPORT = Service(
        AVT, "urn:upnp-org:serviceId:AVTransport", "AVTransport",
        actions = listOf(
            Action("SetAVTransportURI", listOf(i("InstanceID", IID), i("CurrentURI", "AVTransportURI"), i("CurrentURIMetaData", "AVTransportURIMetaData"))),
            Action("SetNextAVTransportURI", listOf(i("InstanceID", IID), i("NextURI", "NextAVTransportURI"), i("NextURIMetaData", "NextAVTransportURIMetaData"))),
            Action(
                "GetMediaInfo",
                listOf(
                    i("InstanceID", IID), o("NrTracks", "NumberOfTracks"), o("MediaDuration", "CurrentMediaDuration"),
                    o("CurrentURI", "AVTransportURI"), o("CurrentURIMetaData", "AVTransportURIMetaData"),
                    o("NextURI", "NextAVTransportURI"), o("NextURIMetaData", "NextAVTransportURIMetaData"),
                    o("PlayMedium", "PlaybackStorageMedium"), o("RecordMedium", "RecordStorageMedium"), o("WriteStatus", "RecordMediumWriteStatus"),
                ),
            ),
            Action(
                "GetTransportInfo",
                listOf(i("InstanceID", IID), o("CurrentTransportState", "TransportState"), o("CurrentTransportStatus", "TransportStatus"), o("CurrentSpeed", "TransportPlaySpeed")),
            ),
            Action(
                "GetPositionInfo",
                listOf(
                    i("InstanceID", IID), o("Track", "CurrentTrack"), o("TrackDuration", "CurrentTrackDuration"),
                    o("TrackMetaData", "CurrentTrackMetaData"), o("TrackURI", "CurrentTrackURI"), o("RelTime", "RelativeTimePosition"),
                    o("AbsTime", "AbsoluteTimePosition"), o("RelCount", "RelativeCounterPosition"), o("AbsCount", "AbsoluteCounterPosition"),
                ),
            ),
            Action(
                "GetDeviceCapabilities",
                listOf(i("InstanceID", IID), o("PlayMedia", "PossiblePlaybackStorageMedia"), o("RecMedia", "PossibleRecordStorageMedia"), o("RecQualityModes", "PossibleRecordQualityModes")),
            ),
            Action("GetTransportSettings", listOf(i("InstanceID", IID), o("PlayMode", "CurrentPlayMode"), o("RecQualityMode", "CurrentRecordQualityMode"))),
            Action("GetCurrentTransportActions", listOf(i("InstanceID", IID), o("Actions", "CurrentTransportActions"))),
            Action("Stop", listOf(i("InstanceID", IID))),
            Action("Play", listOf(i("InstanceID", IID), i("Speed", "TransportPlaySpeed"))),
            Action("Pause", listOf(i("InstanceID", IID))),
            Action("Seek", listOf(i("InstanceID", IID), i("Unit", "A_ARG_TYPE_SeekMode"), i("Target", "A_ARG_TYPE_SeekTarget"))),
            Action("Next", listOf(i("InstanceID", IID))),
            Action("Previous", listOf(i("InstanceID", IID))),
        ),
        variables = listOf(
            Variable("TransportState", "string", allowed = listOf("STOPPED", "PLAYING", "PAUSED_PLAYBACK", "TRANSITIONING", "NO_MEDIA_PRESENT")),
            Variable("TransportStatus", "string", allowed = listOf("OK", "ERROR_OCCURRED")),
            Variable("PlaybackStorageMedium", "string", allowed = listOf("NONE", "NETWORK")),
            Variable("RecordStorageMedium", "string", allowed = listOf("NOT_IMPLEMENTED")),
            Variable("PossiblePlaybackStorageMedia", "string"),
            Variable("PossibleRecordStorageMedia", "string"),
            Variable("CurrentPlayMode", "string", allowed = listOf("NORMAL")),
            Variable("TransportPlaySpeed", "string", allowed = listOf("1")),
            Variable("RecordMediumWriteStatus", "string", allowed = listOf("NOT_IMPLEMENTED")),
            Variable("CurrentRecordQualityMode", "string", allowed = listOf("NOT_IMPLEMENTED")),
            Variable("PossibleRecordQualityModes", "string"),
            Variable("NumberOfTracks", "ui4"),
            Variable("CurrentTrack", "ui4"),
            Variable("CurrentTrackDuration", "string"),
            Variable("CurrentMediaDuration", "string"),
            Variable("CurrentTrackMetaData", "string"),
            Variable("CurrentTrackURI", "string"),
            Variable("AVTransportURI", "string"),
            Variable("AVTransportURIMetaData", "string"),
            Variable("NextAVTransportURI", "string"),
            Variable("NextAVTransportURIMetaData", "string"),
            Variable("RelativeTimePosition", "string"),
            Variable("AbsoluteTimePosition", "string"),
            Variable("RelativeCounterPosition", "i4"),
            Variable("AbsoluteCounterPosition", "i4"),
            Variable("CurrentTransportActions", "string"),
            Variable("LastChange", "string", events = true),
            Variable("A_ARG_TYPE_SeekMode", "string", allowed = listOf("REL_TIME", "ABS_TIME", "TRACK_NR")),
            Variable("A_ARG_TYPE_SeekTarget", "string"),
            Variable(IID, "ui4"),
        ),
    )

    val RENDERING_CONTROL = Service(
        RCS, "urn:upnp-org:serviceId:RenderingControl", "RenderingControl",
        actions = listOf(
            Action("ListPresets", listOf(i("InstanceID", IID), o("CurrentPresetNameList", "PresetNameList"))),
            Action("SelectPreset", listOf(i("InstanceID", IID), i("PresetName", "A_ARG_TYPE_PresetName"))),
            Action("GetMute", listOf(i("InstanceID", IID), i("Channel", "A_ARG_TYPE_Channel"), o("CurrentMute", "Mute"))),
            Action("SetMute", listOf(i("InstanceID", IID), i("Channel", "A_ARG_TYPE_Channel"), i("DesiredMute", "Mute"))),
            Action("GetVolume", listOf(i("InstanceID", IID), i("Channel", "A_ARG_TYPE_Channel"), o("CurrentVolume", "Volume"))),
            Action("SetVolume", listOf(i("InstanceID", IID), i("Channel", "A_ARG_TYPE_Channel"), i("DesiredVolume", "Volume"))),
        ),
        variables = listOf(
            Variable("PresetNameList", "string"),
            Variable("LastChange", "string", events = true),
            Variable("Mute", "boolean"),
            Variable("Volume", "ui2", range = 0..100),
            Variable("A_ARG_TYPE_Channel", "string", allowed = listOf("Master")),
            Variable(IID, "ui4"),
            Variable("A_ARG_TYPE_PresetName", "string", allowed = listOf("FactoryDefaults")),
        ),
    )

    val CONNECTION_MANAGER = Service(
        CMS, "urn:upnp-org:serviceId:ConnectionManager", "ConnectionManager",
        actions = listOf(
            Action("GetProtocolInfo", listOf(o("Source", "SourceProtocolInfo"), o("Sink", "SinkProtocolInfo"))),
            Action("GetCurrentConnectionIDs", listOf(o("ConnectionIDs", "CurrentConnectionIDs"))),
            Action(
                "GetCurrentConnectionInfo",
                listOf(
                    i("ConnectionID", "A_ARG_TYPE_ConnectionID"), o("RcsID", "A_ARG_TYPE_RcsID"), o("AVTransportID", "A_ARG_TYPE_AVTransportID"),
                    o("ProtocolInfo", "A_ARG_TYPE_ProtocolInfo"), o("PeerConnectionManager", "A_ARG_TYPE_ConnectionManager"),
                    o("PeerConnectionID", "A_ARG_TYPE_ConnectionID"), o("Direction", "A_ARG_TYPE_Direction"), o("Status", "A_ARG_TYPE_ConnectionStatus"),
                ),
            ),
        ),
        variables = listOf(
            Variable("SourceProtocolInfo", "string", events = true),
            Variable("SinkProtocolInfo", "string", events = true),
            Variable("CurrentConnectionIDs", "string", events = true),
            Variable("A_ARG_TYPE_ConnectionStatus", "string", allowed = listOf("OK", "ContentFormatMismatch", "InsufficientBandwidth", "UnreliableChannel", "Unknown")),
            Variable("A_ARG_TYPE_ConnectionManager", "string"),
            Variable("A_ARG_TYPE_Direction", "string", allowed = listOf("Input", "Output")),
            Variable("A_ARG_TYPE_ProtocolInfo", "string"),
            Variable("A_ARG_TYPE_ConnectionID", "i4"),
            Variable("A_ARG_TYPE_AVTransportID", "i4"),
            Variable("A_ARG_TYPE_RcsID", "i4"),
        ),
    )

    val SERVICES = listOf(AV_TRANSPORT, RENDERING_CONTROL, CONNECTION_MANAGER)

    fun scpd(s: Service): String = buildString {
        append("""<?xml version="1.0" encoding="utf-8"?>""")
        append("""<scpd xmlns="urn:schemas-upnp-org:service-1-0"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>""")
        s.actions.forEach { a ->
            append("<action><name>").append(a.name).append("</name>")
            if (a.args.isNotEmpty()) {
                append("<argumentList>")
                a.args.forEach { arg ->
                    append("<argument><name>").append(arg.name).append("</name><direction>").append(if (arg.out) "out" else "in")
                    append("</direction><relatedStateVariable>").append(arg.variable).append("</relatedStateVariable></argument>")
                }
                append("</argumentList>")
            }
            append("</action>")
        }
        append("</actionList><serviceStateTable>")
        s.variables.forEach { v ->
            append("""<stateVariable sendEvents="${if (v.events) "yes" else "no"}"><name>""").append(v.name)
            append("</name><dataType>").append(v.type).append("</dataType>")
            if (v.allowed.isNotEmpty()) {
                append("<allowedValueList>")
                v.allowed.forEach { append("<allowedValue>").append(it).append("</allowedValue>") }
                append("</allowedValueList>")
            }
            v.range?.let { append("<allowedValueRange><minimum>${it.first}</minimum><maximum>${it.last}</maximum><step>1</step></allowedValueRange>") }
            append("</stateVariable>")
        }
        append("</serviceStateTable></scpd>")
    }

    fun deviceDescription(udn: String, friendlyName: String, version: String, manufacturerUrl: String, modelUrl: String): String = buildString {
        append("""<?xml version="1.0" encoding="utf-8"?>""")
        append("""<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:dlna="urn:schemas-dlna-org:device-1-0">""")
        append("<specVersion><major>1</major><minor>0</minor></specVersion><device>")
        append("<deviceType>$DEVICE_TYPE</deviceType>")
        append("<friendlyName>").append(xml(friendlyName)).append("</friendlyName>")
        append("<manufacturer>Antônio Rafael</manufacturer><manufacturerURL>").append(xml(manufacturerUrl)).append("</manufacturerURL>")
        append("<modelDescription>Aether: receptor de mídia para o PC</modelDescription><modelName>Aether</modelName>")
        append("<modelNumber>").append(xml(version)).append("</modelNumber><modelURL>").append(xml(modelUrl)).append("</modelURL>")
        append("<UDN>").append(udn).append("</UDN>")
        append("<dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC>")
        append("<iconList><icon><mimetype>image/png</mimetype><width>128</width><height>128</height><depth>32</depth><url>/icon.png</url></icon></iconList>")
        append("<serviceList>")
        SERVICES.forEach { s ->
            append("<service><serviceType>${s.type}</serviceType><serviceId>${s.id}</serviceId>")
            append("<SCPDURL>${s.scpdUrl}</SCPDURL><controlURL>${s.controlUrl}</controlURL><eventSubURL>${s.eventUrl}</eventSubURL></service>")
        }
        append("</serviceList></device></root>")
    }

    fun xml(s: String): String = buildString(s.length) {
        s.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }

    /** Pedido SOAP: nome da ação e argumentos (texto). */
    data class SoapCall(val action: String, val args: Map<String, String>)

    class SoapFault(val code: Int, val description: String) : Exception(description)

    fun parseSoap(body: ByteArray): SoapCall {
        val f = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Sem DTD nem entidades externas (XXE).
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val doc = try {
            f.newDocumentBuilder().parse(ByteArrayInputStream(body))
        } catch (e: Exception) {
            throw SoapFault(402, "Invalid Args")
        }
        val bodyEl = doc.documentElement.childElements().firstOrNull { it.localName == "Body" } ?: throw SoapFault(401, "Invalid Action")
        val actionEl = bodyEl.childElements().firstOrNull() ?: throw SoapFault(401, "Invalid Action")
        val args = actionEl.childElements().associate { (it.localName ?: it.nodeName) to it.textContent.orEmpty() }
        return SoapCall(actionEl.localName ?: actionEl.nodeName, args)
    }

    private fun Element.childElements(): List<Element> {
        val out = ArrayList<Element>()
        val nodes = childNodes
        for (k in 0 until nodes.length) (nodes.item(k) as? Element)?.let(out::add)
        return out
    }

    fun soapResponse(serviceType: String, action: String, out: List<Pair<String, String>>): String = buildString {
        append("""<?xml version="1.0" encoding="utf-8"?>""")
        append("""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""")
        append("<u:${action}Response xmlns:u=\"$serviceType\">")
        out.forEach { (k, v) -> append("<$k>").append(xml(v)).append("</$k>") }
        append("</u:${action}Response></s:Body></s:Envelope>")
    }

    fun soapFault(code: Int, description: String): String =
        """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>$code</errorCode><errorDescription>${xml(description)}</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""

    /** Título do item no DIDL-Lite enviado com SetAVTransportURI. */
    fun titleFromDidl(didl: String): String? =
        Regex("<dc:title[^>]*>(.*?)</dc:title>", RegexOption.DOT_MATCHES_ALL).find(didl)?.groupValues?.get(1)
            ?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&quot;", "\"")?.replace("&apos;", "'")?.replace("&amp;", "&")
            ?.trim()?.takeIf { it.isNotEmpty() }
}

/** Tempo no formato do UPnP: H+:MM:SS[.mmm]. */
object UpnpTime {
    fun format(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        return "%d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60)
    }

    fun parse(s: String): Long? {
        val parts = s.trim().split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val sec = parts[2].toDoubleOrNull() ?: return null
        if (h < 0 || m !in 0..59 || sec < 0 || sec >= 60) return null
        return h * 3_600_000 + m * 60_000 + (sec * 1000).toLong()
    }
}

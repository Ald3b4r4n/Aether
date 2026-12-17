package aether.desktop

import aether.core.Aether
import aether.core.DiscoveryResponder
import aether.core.Hello
import aether.core.PlayUrl
import aether.desktop.dlna.DlnaRenderer
import aether.desktop.dlna.RendererBackend
import aether.desktop.dlna.Ssdp
import aether.desktop.mirror.MirrorListener
import aether.desktop.mirror.MirrorServer
import aether.desktop.remote.Launcher
import aether.desktop.remote.RemoteHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estado de cada serviço de rede, para a tela principal. */
data class ServiceStatus(
    val mirror: String? = null,
    val discovery: String? = null,
    val dlna: String? = null,
    val ssdp: String? = null,
    val dlnaPort: Int = Aether.DLNA_HTTP_PORT,
) {
    val errors: List<String> get() = listOfNotNull(mirror, discovery, dlna, ssdp)
}

/**
 * Liga tudo o que faz o PC virar receptor: descoberta do Aether, espelhamento do celular,
 * receptor DLNA (SSDP + HTTP/SOAP) e a tela de reprodução.
 */
class Receiver(
    private val settings: DesktopSettings,
    val player: Player,
    val log: EventLog,
) {
    private val _status = MutableStateFlow(ServiceStatus())
    val status: StateFlow<ServiceStatus> = _status.asStateFlow()

    private val _mirroringFrom = MutableStateFlow<String?>(null)
    val mirroringFrom: StateFlow<String?> = _mirroringFrom.asStateFlow()

    private val udn = "uuid:" + settings.deviceId
    private val discovery = DiscoveryResponder(settings.deviceId, { settings.receiverName }, Aether.TCP_PORT, BuildInfo.VERSION)

    /** Controle remoto pelo celular (teclado, mouse, volume e modo TV). */
    val remote = RemoteHost(settings, { settings.receiverName }, { openService(it) }, log::add)

    private val mirror = MirrorServer(object : MirrorListener {
        override fun mirrorStarted(hello: Hello, from: String, streamUrl: String) {
            _mirroringFrom.value = hello.deviceName
            player.play(streamUrl, hello.deviceName, PlaySource.MIRROR, from, ":network-caching=150", ":live-caching=150", ":demux=ts")
        }

        override fun mirrorEnded(hello: Hello, reason: String?) {
            _mirroringFrom.value = null
            if (player.status.value.source == PlaySource.MIRROR) player.stop()
        }

        override fun playUrlRequested(request: PlayUrl, from: String, deviceName: String) {
            log.add("$deviceName pediu para tocar ${request.title ?: request.url}")
            mirrorStopForOtherMedia()
            player.play(request.url, request.title ?: request.url.substringAfterLast('/').take(80), PlaySource.LINK, deviceName)
        }

        override fun mirrorVolume(key: aether.core.RemoteKey) {
            when (key) {
                aether.core.RemoteKey.VOLUME_UP -> { player.muted = false; player.volume = (player.volume + 10).coerceAtMost(100) }
                aether.core.RemoteKey.VOLUME_DOWN -> player.volume = (player.volume - 10).coerceAtLeast(0)
                aether.core.RemoteKey.MUTE -> player.muted = !player.muted
                else -> Unit
            }
        }

        override fun log(text: String) = log.add(text)
    }, remote::handle)

    /** Ponte entre o DLNA e o player: o estado só vale enquanto o que toca veio do DLNA. */
    private val dlnaBackend = object : RendererBackend {
        @Volatile private var uri: String? = null
        @Volatile private var title: String? = null
        @Volatile private var controller: String? = null

        override fun setUri(uri: String, title: String?, controller: String) {
            this.uri = uri
            this.title = title
            this.controller = controller
            // Se já estava tocando algo do DLNA, troca direto (é o que as TVs fazem).
            if (player.status.value.source == PlaySource.DLNA && player.status.value.state == PlayState.PLAYING) play()
        }

        override fun play() {
            val u = uri ?: return
            if (player.status.value.source == PlaySource.DLNA && player.isCurrent(u)) {
                player.resume()
            } else {
                mirrorStopForOtherMedia()
                player.play(u, title, PlaySource.DLNA, controller)
            }
        }

        override fun pause() { if (ours()) player.pause() }
        override fun stop() { if (ours()) player.stop() }
        override fun seek(ms: Long) { if (ours()) player.seek(ms) }
        override fun positionMs() = if (ours()) player.positionMs() else 0
        override fun durationMs() = if (ours()) player.durationMs() else 0

        override fun transportState(): String {
            if (!ours()) return if (uri == null) "NO_MEDIA_PRESENT" else "STOPPED"
            return when (player.status.value.state) {
                PlayState.OPENING -> "TRANSITIONING"
                PlayState.PLAYING -> "PLAYING"
                PlayState.PAUSED -> "PAUSED_PLAYBACK"
                else -> "STOPPED"
            }
        }

        override fun volume() = player.volume
        override fun setVolume(v: Int) { player.volume = v }
        override fun muted() = player.muted
        override fun setMuted(m: Boolean) { player.muted = m }

        private fun ours() = player.status.value.source == PlaySource.DLNA
    }

    private val dlna = DlnaRenderer(udn, { settings.receiverName }, BuildInfo.VERSION, dlnaBackend, iconBytes(), log::add)
    private val ssdp = Ssdp(udn, { dlna.port }, serverHeader(), log::add)

    fun start() {
        var st = ServiceStatus()
        runCatching { mirror.start() }.onFailure {
            st = st.copy(mirror = "Espelhamento indisponível: a porta ${Aether.TCP_PORT} está em uso (outro Aether aberto?)")
        }
        runCatching { discovery.start() }.onFailure {
            st = st.copy(discovery = "Descoberta indisponível na porta UDP ${Aether.DISCOVERY_PORT}: ${it.message}")
        }
        if (settings.dlnaEnabled) {
            runCatching { dlna.start() }.onFailure { st = st.copy(dlna = "Receptor DLNA indisponível: ${it.message}") }
            runCatching { ssdp.start() }.onFailure { st = st.copy(ssdp = "Anúncio DLNA (SSDP, porta 1900) indisponível: ${it.message}") }
        }
        _status.value = st.copy(dlnaPort = dlna.port)
        st.errors.forEach(log::add)
        log.add("Pronto: \"${settings.receiverName}\" está visível na rede")
    }

    fun stop() {
        runCatching { ssdp.stop() }
        runCatching { dlna.stop() }
        runCatching { mirror.stop() }
        runCatching { discovery.stop() }
        player.release()
    }

    /** Botão Parar: encerra o que estiver tocando (e o espelhamento). */
    fun stopPlayback() {
        mirror.stopMirror()
        _mirroringFrom.value = null
        player.stop()
    }

    /** Modo TV: abre o serviço em tela cheia, parando o que o Aether estiver tocando. */
    fun openService(service: aether.core.StreamingService) {
        if (player.status.value.state != PlayState.IDLE) stopPlayback()
        Launcher.open(service)
    }

    private fun mirrorStopForOtherMedia() {
        if (_mirroringFrom.value != null) {
            mirror.stopMirror()
            _mirroringFrom.value = null
        }
    }

    private fun serverHeader(): String {
        val os = System.getProperty("os.name").orEmpty().replace(' ', '_').ifBlank { "Java" }
        val osv = System.getProperty("os.version").orEmpty().ifBlank { "1.0" }
        return "$os/$osv UPnP/1.0 Aether/${BuildInfo.VERSION}"
    }

    private fun iconBytes(): ByteArray? = runCatching {
        Thread.currentThread().contextClassLoader.getResourceAsStream("aether-128.png")?.use { it.readBytes() }
    }.getOrNull()
}

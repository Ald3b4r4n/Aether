package aether.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Color
import java.awt.GraphicsEnvironment
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

enum class PlayState { IDLE, OPENING, PLAYING, PAUSED, STOPPED, ENDED, ERROR }

enum class PlaySource(val label: String) { DLNA("DLNA"), MIRROR("Espelhamento"), LINK("Link do celular") }

data class PlayerStatus(
    val state: PlayState = PlayState.IDLE,
    val source: PlaySource? = null,
    val title: String? = null,
    val from: String? = null,
    val error: String? = null,
)

/**
 * A "TV" do Aether: uma janela própria (tela cheia com F11 ou duplo clique) que toca pelo VLC
 * instalado no PC (libVLC via vlcj). Sem o VLC, [available] fica falso e a interface avisa.
 */
class Player {
    var available: Boolean = discover()
        private set

    private val _status = MutableStateFlow(PlayerStatus())
    val status: StateFlow<PlayerStatus> = _status.asStateFlow()

    private var factory: MediaPlayerFactory? = null
    private var mediaPlayer: EmbeddedMediaPlayer? = null
    private var frame: JFrame? = null
    private var currentMrl: String? = null

    @Volatile private var desiredVolume = 100
    @Volatile private var desiredMute = false

    /** Procura o VLC de novo (o usuário pode ter acabado de instalar). */
    fun recheck(): Boolean {
        if (!available) available = discover()
        return available
    }

    private fun discover(): Boolean = runCatching { NativeDiscovery().discover() }.getOrDefault(false)

    /** Toca [mrl] na tela do Aether, substituindo o que estiver tocando. */
    fun play(mrl: String, title: String?, source: PlaySource, from: String?, vararg options: String) {
        if (!recheck()) {
            _status.value = PlayerStatus(PlayState.ERROR, source, title, from, "VLC não encontrado. Instale o VLC (64 bits) para reproduzir.")
            return
        }
        onEdt {
            val mp = ensurePlayer()
            showFrame()
            currentMrl = mrl
            _status.value = PlayerStatus(PlayState.OPENING, source, title, from)
            frame?.title = "Aether — " + (title ?: source.label)
            mp.media().play(mrl, *options)
        }
    }

    fun isCurrent(mrl: String) = currentMrl == mrl && status.value.state in setOf(PlayState.OPENING, PlayState.PLAYING, PlayState.PAUSED)

    fun resume() = withPlayer { it.controls().setPause(false) }
    fun pause() = withPlayer { it.controls().setPause(true) }
    fun togglePause() = withPlayer { it.controls().pause() }

    fun stop() {
        val mp = mediaPlayer ?: return
        currentMrl = null
        mp.submit { mp.controls().stop() }
        onEdt { leaveFullscreen(); frame?.isVisible = false }
    }

    fun seek(ms: Long) = withPlayer { it.controls().setTime(ms.coerceAtLeast(0)) }

    fun positionMs(): Long = mediaPlayer?.status()?.time()?.coerceAtLeast(0) ?: 0
    fun durationMs(): Long = mediaPlayer?.status()?.length()?.coerceAtLeast(0) ?: 0

    var volume: Int
        get() = desiredVolume
        set(v) {
            desiredVolume = v.coerceIn(0, 100)
            withPlayer { it.audio().setVolume(desiredVolume) }
        }

    var muted: Boolean
        get() = desiredMute
        set(m) {
            desiredMute = m
            withPlayer { it.audio().isMute = m }
        }

    fun showWindow() = onEdt { if (mediaPlayer != null) showFrame() }

    fun toggleFullscreen() = onEdt {
        val f = frame ?: return@onEdt
        val device = f.graphicsConfiguration?.device ?: GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
        if (device.fullScreenWindow === f) device.fullScreenWindow = null else device.fullScreenWindow = f
    }

    fun release() {
        runCatching { mediaPlayer?.controls()?.stop() }
        runCatching { mediaPlayer?.release() }
        runCatching { factory?.release() }
        onEdt { frame?.dispose() }
    }

    private fun withPlayer(block: (EmbeddedMediaPlayer) -> Unit) {
        val mp = mediaPlayer ?: return
        mp.submit { runCatching { block(mp) } }
    }

    private fun leaveFullscreen() {
        val f = frame ?: return
        val device = f.graphicsConfiguration?.device ?: return
        if (device.fullScreenWindow === f) device.fullScreenWindow = null
    }

    private fun showFrame() {
        val f = frame ?: return
        if (!f.isVisible) {
            f.isVisible = true
            f.toFront()
        }
    }

    private fun ensurePlayer(): EmbeddedMediaPlayer {
        mediaPlayer?.let { return it }
        val fac = MediaPlayerFactory("--no-video-title-show", "--quiet", "--no-snapshot-preview")
        val canvas = Canvas().apply { background = Color.BLACK }
        val f = JFrame("Aether").apply {
            defaultCloseOperation = WindowConstants.HIDE_ON_CLOSE
            contentPane.background = Color.BLACK
            contentPane.layout = BorderLayout()
            contentPane.add(canvas, BorderLayout.CENTER)
            setSize(1280, 720)
            setLocationRelativeTo(null)
            appIconImage()?.let { iconImage = it }
        }
        val mp = fac.mediaPlayers().newEmbeddedMediaPlayer()
        mp.videoSurface().set(fac.videoSurfaces().newVideoSurface(canvas))
        // O Java recebe mouse e teclado (o VLC não captura os eventos da janela).
        mp.input().enableMouseInputHandling(false)
        mp.input().enableKeyInputHandling(false)

        val keys = object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_F11, KeyEvent.VK_F -> toggleFullscreen()
                    KeyEvent.VK_ESCAPE -> onEdt { leaveFullscreen() }
                    KeyEvent.VK_SPACE -> togglePause()
                    KeyEvent.VK_RIGHT -> seek(positionMs() + 10_000)
                    KeyEvent.VK_LEFT -> seek(positionMs() - 10_000)
                    KeyEvent.VK_UP -> volume += 5
                    KeyEvent.VK_DOWN -> volume -= 5
                    KeyEvent.VK_M -> muted = !muted
                }
            }
        }
        val mouse = object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) toggleFullscreen()
            }
        }
        canvas.addKeyListener(keys)
        canvas.addMouseListener(mouse)
        f.addKeyListener(keys)
        f.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) = stop()
        })

        mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun opening(mediaPlayer: MediaPlayer) = set(PlayState.OPENING)
            override fun playing(mediaPlayer: MediaPlayer) {
                set(PlayState.PLAYING)
                // Não chamar o player dentro do callback: agenda na thread dele.
                mediaPlayer.submit {
                    mediaPlayer.audio().setVolume(desiredVolume)
                    mediaPlayer.audio().isMute = desiredMute
                }
            }
            override fun paused(mediaPlayer: MediaPlayer) = set(PlayState.PAUSED)
            override fun stopped(mediaPlayer: MediaPlayer) = set(PlayState.STOPPED)
            override fun finished(mediaPlayer: MediaPlayer) = set(PlayState.ENDED)
            override fun error(mediaPlayer: MediaPlayer) {
                _status.update { it.copy(state = PlayState.ERROR, error = "O VLC não conseguiu abrir a mídia.") }
            }
        })
        factory = fac
        mediaPlayer = mp
        frame = f
        return mp
    }

    private fun set(state: PlayState) = _status.update { it.copy(state = state, error = null) }

    private fun onEdt(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
    }
}

internal fun appIconImage(): java.awt.Image? = runCatching {
    Thread.currentThread().contextClassLoader.getResourceAsStream("aether.png")?.use { javax.imageio.ImageIO.read(it) }
}.getOrNull()

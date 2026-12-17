package aether.desktop.remote

import aether.core.MouseButton
import aether.core.RemoteCommand
import aether.core.RemoteKey
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Rectangle
import java.awt.Robot
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

/**
 * Executa no PC os comandos do controle remoto: teclado e mouse pelo [Robot] do Java e as teclas
 * de mídia/volume do Windows pela user32 (o Robot não tem essas teclas). As teclas de mídia
 * funcionam com o Netflix, Prime Video e YouTube abertos no Edge/Chrome mesmo sem foco.
 */
class RemoteInput {
    private val robot = Robot().apply { autoDelay = 0 }
    private val user32: User32Keys? = runCatching { Native.load("user32", User32Keys::class.java) }.getOrNull()

    @Suppress("FunctionName")
    private interface User32Keys : Library {
        fun keybd_event(bVk: Byte, bScan: Byte, dwFlags: Int, dwExtraInfo: Pointer?)
    }

    fun execute(c: RemoteCommand) {
        when (c) {
            is RemoteCommand.Key -> key(c.key)
            is RemoteCommand.Move -> move(c.dx, c.dy)
            is RemoteCommand.Click -> click(c.button, c.double)
            is RemoteCommand.Scroll -> robot.mouseWheel(c.amount)
            is RemoteCommand.Text -> type(c.text)
            is RemoteCommand.Launch -> Unit // tratado por quem chama (abre o serviço)
        }
    }

    private fun key(k: RemoteKey) {
        when (k) {
            RemoteKey.UP -> tap(KeyEvent.VK_UP)
            RemoteKey.DOWN -> tap(KeyEvent.VK_DOWN)
            RemoteKey.LEFT, RemoteKey.SEEK_BACK -> tap(KeyEvent.VK_LEFT)
            RemoteKey.RIGHT, RemoteKey.SEEK_FORWARD -> tap(KeyEvent.VK_RIGHT)
            RemoteKey.ENTER -> tap(KeyEvent.VK_ENTER)
            RemoteKey.BACK -> combo(KeyEvent.VK_ALT, KeyEvent.VK_LEFT)
            RemoteKey.ESCAPE -> tap(KeyEvent.VK_ESCAPE)
            RemoteKey.SPACE -> tap(KeyEvent.VK_SPACE)
            RemoteKey.BACKSPACE -> tap(KeyEvent.VK_BACK_SPACE)
            RemoteKey.TAB -> tap(KeyEvent.VK_TAB)
            RemoteKey.FULLSCREEN -> tap(KeyEvent.VK_F11)
            RemoteKey.CLOSE_WINDOW -> combo(KeyEvent.VK_ALT, KeyEvent.VK_F4)
            RemoteKey.PLAY_PAUSE -> media(VK_MEDIA_PLAY_PAUSE) { tap(KeyEvent.VK_SPACE) }
            RemoteKey.NEXT_TRACK -> media(VK_MEDIA_NEXT) {}
            RemoteKey.PREV_TRACK -> media(VK_MEDIA_PREV) {}
            RemoteKey.VOLUME_UP -> media(VK_VOLUME_UP) { tap(KeyEvent.VK_UP) }
            RemoteKey.VOLUME_DOWN -> media(VK_VOLUME_DOWN) { tap(KeyEvent.VK_DOWN) }
            RemoteKey.MUTE -> media(VK_VOLUME_MUTE) { tap(KeyEvent.VK_M) }
        }
    }

    private fun tap(code: Int) {
        robot.keyPress(code)
        robot.keyRelease(code)
    }

    private fun combo(modifier: Int, code: Int) {
        robot.keyPress(modifier)
        try {
            tap(code)
        } finally {
            robot.keyRelease(modifier)
        }
    }

    /** Tecla de mídia do Windows; sem a user32 (outro sistema), usa a alternativa de teclado. */
    private fun media(vk: Int, fallback: () -> Unit) {
        val u = user32 ?: return fallback()
        u.keybd_event(vk.toByte(), 0, KEYEVENTF_EXTENDEDKEY, null)
        u.keybd_event(vk.toByte(), 0, KEYEVENTF_EXTENDEDKEY or KEYEVENTF_KEYUP, null)
    }

    private fun move(dx: Int, dy: Int) {
        val p = MouseInfo.getPointerInfo()?.location ?: return
        val b = screens()
        robot.mouseMove((p.x + dx).coerceIn(b.x, b.x + b.width - 1), (p.y + dy).coerceIn(b.y, b.y + b.height - 1))
    }

    private fun click(button: MouseButton, double: Boolean) {
        val mask = when (button) {
            MouseButton.LEFT -> InputEvent.BUTTON1_DOWN_MASK
            MouseButton.MIDDLE -> InputEvent.BUTTON2_DOWN_MASK
            MouseButton.RIGHT -> InputEvent.BUTTON3_DOWN_MASK
        }
        repeat(if (double) 2 else 1) {
            robot.mousePress(mask)
            robot.mouseRelease(mask)
        }
    }

    /** Digita qualquer texto (acentos inclusive) colando pela área de transferência. */
    private fun type(text: String) {
        val clip = Toolkit.getDefaultToolkit().systemClipboard
        val previous = runCatching { clip.getContents(null) }.getOrNull()
        clip.setContents(StringSelection(text), null)
        combo(KeyEvent.VK_CONTROL, KeyEvent.VK_V)
        robot.delay(150)
        if (previous != null) runCatching { clip.setContents(previous, null) }
    }

    private fun screens(): Rectangle {
        var r: Rectangle? = null
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.forEach { d ->
            val b = d.defaultConfiguration.bounds
            r = r?.union(b) ?: b
        }
        return r ?: Rectangle(Toolkit.getDefaultToolkit().screenSize)
    }

    private companion object {
        const val KEYEVENTF_EXTENDEDKEY = 0x1
        const val KEYEVENTF_KEYUP = 0x2
        const val VK_VOLUME_MUTE = 0xAD
        const val VK_VOLUME_DOWN = 0xAE
        const val VK_VOLUME_UP = 0xAF
        const val VK_MEDIA_NEXT = 0xB0
        const val VK_MEDIA_PREV = 0xB1
        const val VK_MEDIA_PLAY_PAUSE = 0xB3
    }
}

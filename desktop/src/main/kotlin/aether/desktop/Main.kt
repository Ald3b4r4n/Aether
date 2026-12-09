package aether.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.imageio.ImageIO
import javax.swing.UIManager
import kotlin.system.exitProcess

fun main() {
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }

    val settings = DesktopSettings()
    val log = EventLog()
    val player = Player()
    val receiver = Receiver(settings, player, log)
    receiver.start()

    // Procura versão nova no GitHub ao abrir e a cada 6 horas.
    val updater = DesktopUpdater(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    updater.startPeriodicCheck()

    val iconImage = Thread.currentThread().contextClassLoader.getResourceAsStream("aether.png")?.use { ImageIO.read(it) }
    val icon = iconImage?.let { BitmapPainter(it.toComposeImageBitmap()) }

    fun update(release: DesktopRelease) {
        updater.download(release) { msi ->
            // Entrega para o script e fecha: o instalador não troca arquivos em uso.
            updater.launchInstaller(msi)
            receiver.stop()
            exitProcess(0)
        }
    }

    application {
        var visible by remember { mutableStateOf(true) }
        var about by remember { mutableStateOf(false) }
        val trayState = rememberTrayState()

        fun quit() {
            receiver.stop()
            exitApplication()
        }

        if (icon != null) {
            Tray(
                icon = icon,
                state = trayState,
                tooltip = "Aether — ${settings.receiverName}",
                onAction = { visible = true },
                menu = {
                    Item("Abrir Aether", onClick = { visible = true })
                    Item("Parar reprodução", onClick = { receiver.stopPlayback() })
                    Separator()
                    Item("Sair", onClick = { quit() })
                },
            )
        }

        Window(
            onCloseRequest = {
                if (icon == null) {
                    quit()
                } else {
                    // Fechar a janela não desliga o receptor: ele continua na bandeja, como uma TV em espera.
                    visible = false
                    if (!settings.trayHintShown) {
                        settings.trayHintShown = true
                        trayState.sendNotification(Notification("O Aether continua ligado", "O PC segue visível na rede. Para fechar de vez, use \"Sair\" no ícone da bandeja."))
                    }
                }
            },
            visible = visible,
            state = rememberWindowState(size = DpSize(960.dp, 760.dp)),
            title = "Aether",
            icon = icon,
        ) {
            window.minimumSize = java.awt.Dimension(760, 560)
            AetherTheme {
                AetherApp(receiver, settings, updater, onUpdate = ::update, onAbout = { about = true })
            }
        }

        if (about) {
            DialogWindow(
                onCloseRequest = { about = false },
                state = rememberDialogState(size = DpSize(640.dp, 760.dp)),
                title = "Sobre o Aether",
                icon = icon,
            ) {
                AetherTheme { AboutContent(updater, onUpdate = ::update) }
            }
        }
    }
}

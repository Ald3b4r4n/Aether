package aether.desktop

import aether.core.Aether
import aether.core.LocalAddresses
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.imageio.ImageIO

internal val Accent = Color(0xFF38BDF8)
internal val Violet = Color(0xFF8B5CF6)
internal val Bg = Color(0xFF0B0F1E)
internal val Panel = Color(0xFF141A2E)
internal val PanelHi = Color(0xFF1D2540)
internal val Muted = Color(0xFF8D96B5)
internal val Ok = Color(0xFF4ADE80)
internal val Bad = Color(0xFFF87171)
internal val Warn = Color(0xFFFBBF24)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF06121F),
    secondary = Violet,
    background = Bg,
    surface = Panel,
    onSurface = Color(0xFFE6EAF7),
    onBackground = Color(0xFFE6EAF7),
)

@Composable
internal fun AetherTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, content = content)

internal fun appLogo(): BitmapPainter? = imageResource("aether.png")

/** Imagem empacotada com o app (logo, foto do Sobre). */
internal fun imageResource(name: String): BitmapPainter? = runCatching {
    Thread.currentThread().contextClassLoader.getResourceAsStream(name)?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
}.getOrNull()

@Composable
fun AetherApp(
    receiver: Receiver,
    settings: DesktopSettings,
    updater: DesktopUpdater,
    onUpdate: (DesktopRelease) -> Unit,
    onAbout: () -> Unit,
) {
    val status by receiver.status.collectAsState()
    val playerStatus by receiver.player.status.collectAsState()
    val mirroringFrom by receiver.mirroringFrom.collectAsState()
    val log by receiver.log.entries.collectAsState()
    val scope = rememberCoroutineScope()
    var vlcOk by remember { mutableStateOf(receiver.player.available) }
    var firewallOk by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf(settings.receiverName) }
    var renaming by remember { mutableStateOf(false) }
    val addresses = remember { LocalAddresses.ipv4().filter { it.address.isSiteLocalAddress } }

    LaunchedEffect(Unit) { firewallOk = withContext(Dispatchers.IO) { Firewall.rulesPresent() } }

    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            UpdateBanner(updater, onUpdate, onDetails = onAbout)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Cabeçalho
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val logo = remember { appLogo() }
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(BrandGradient), contentAlignment = Alignment.Center) {
                        if (logo != null) Image(logo, null, Modifier.size(42.dp)) else Icon(Icons.Filled.Cast, null, tint = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Aether", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (status.errors.isEmpty()) Ok else Warn))
                            Spacer(Modifier.width(8.dp))
                            Text("Visível na rede como \"$name\"", color = Muted, fontSize = 13.sp)
                            IconButton(onClick = { renaming = true }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.Edit, "Renomear", tint = Muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    IconButton(onClick = onAbout) { Icon(Icons.Filled.Info, "Sobre", tint = Muted) }
                }

                if (!vlcOk) {
                    Notice(
                        Icons.Filled.Warning, Warn,
                        "VLC não encontrado",
                        "O Aether usa o VLC para tocar os vídeos. Instale o VLC 64 bits (gratuito) e clique em Verificar de novo.",
                    ) {
                        Button(onClick = { openUrl("https://www.videolan.org/vlc/") }) { Text("Baixar VLC") }
                        OutlinedButton(onClick = { vlcOk = receiver.player.recheck() }) { Text("Verificar de novo") }
                    }
                }
                if (!firewallOk && Firewall.isWindows) {
                    Notice(
                        Icons.Filled.Shield, Warn,
                        "Liberar no Firewall do Windows",
                        "Sem as regras de entrada, o celular e os apps de DLNA não encontram o PC. O Windows vai pedir permissão de administrador.",
                    ) {
                        Button(onClick = { scope.launch { firewallOk = withContext(Dispatchers.IO) { Firewall.install() } } }) { Text("Permitir no Firewall") }
                    }
                }
                status.errors.forEach { Notice(Icons.Filled.Warning, Bad, "Serviço indisponível", it) {} }

                NowPlaying(playerStatus, mirroringFrom, receiver)

                TvModeSection(receiver)
                RemotesSection(receiver, settings)

                // Como conectar
                Section("Como enviar para este PC") {
                    Step("1", "Celular Android com o app Aether", "Abra o Aether no celular, escolha \"$name\" e toque em Espelhar tela ou envie um link de vídeo. Também funciona pelo Compartilhar de outros apps.")
                    Step("2", "Apps com DLNA / UPnP", "VLC, BubbleUPnP, Web Video Caster, Kodi e outros mostram \"$name\" na lista de aparelhos para transmitir.")
                    Step("3", "Controle remoto", "Na aba Controle do app do celular: setas, OK, play/pausa, volume, touchpad e teclado para usar o Modo TV do sofá.")
                    Step("4", "Mesma rede", "O celular e o PC precisam estar no mesmo Wi-Fi ou rede local.")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Netflix, Prime Video, Disney+ e outros serviços com DRM não transmitem nem espelham para o Aether (eles só aceitam aparelhos certificados). " +
                            "Para assistir no PC, use o Modo TV acima: o serviço roda no navegador, oficialmente, e o celular vira o controle.",
                        color = Muted, fontSize = 12.sp,
                    )
                }

                Section("Rede") {
                    if (addresses.isEmpty()) {
                        Text("Nenhuma rede local encontrada.", color = Bad, fontSize = 13.sp)
                    } else {
                        addresses.forEach { a ->
                            Row {
                                Text(a.address.hostAddress, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.width(150.dp))
                                Text(a.interfaceName, color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Portas: espelhamento TCP ${Aether.TCP_PORT} · descoberta UDP ${Aether.DISCOVERY_PORT} · DLNA TCP ${status.dlnaPort} · SSDP UDP ${Aether.SSDP_PORT}",
                        color = Muted, fontSize = 12.sp,
                    )
                }

                Section("Atividade") {
                    if (log.isEmpty()) Text("Nada ainda.", color = Muted, fontSize = 13.sp)
                    log.take(20).forEach { e ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text(e.time, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Muted, modifier = Modifier.width(72.dp))
                            Text(e.text, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nome na rede") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.take(60) }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    Text("Os apps de DLNA podem guardar o nome antigo por alguns minutos.", color = Muted, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) {
                        settings.receiverName = text
                        name = settings.receiverName
                    }
                    renaming = false
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun NowPlaying(st: PlayerStatus, mirroringFrom: String?, receiver: Receiver) {
    val active = st.state in setOf(PlayState.OPENING, PlayState.PLAYING, PlayState.PAUSED)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (active) BrandGradient else androidx.compose.ui.graphics.SolidColor(Panel)).padding(22.dp)) {
        Text(if (active) "Tocando agora" else "Aguardando", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        val title = when {
            mirroringFrom != null -> "Espelhando $mirroringFrom"
            active -> st.title ?: "Mídia"
            st.state == PlayState.ERROR -> "Não foi possível tocar"
            else -> "Nada tocando"
        }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        val detail = when {
            st.state == PlayState.ERROR -> st.error
            active -> listOfNotNull(st.source?.label, st.from?.let { "de $it" }, if (st.state == PlayState.OPENING) "abrindo…" else null).joinToString(" · ")
            else -> "Envie um vídeo pelo celular ou por um app com DLNA."
        }
        if (!detail.isNullOrBlank()) Text(detail, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        if (active) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val onLight = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF2A1B6E))
                if (st.source != PlaySource.MIRROR) {
                    Button(onClick = { receiver.player.togglePause() }, colors = onLight) {
                        Icon(if (st.state == PlayState.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (st.state == PlayState.PAUSED) "Continuar" else "Pausar")
                    }
                }
                Button(onClick = { receiver.player.showWindow() }, colors = onLight) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Spacer(Modifier.width(6.dp)); Text("Mostrar tela")
                }
                Button(onClick = { receiver.player.toggleFullscreen() }, colors = onLight) {
                    Icon(Icons.Filled.Fullscreen, null); Spacer(Modifier.width(6.dp)); Text("Tela cheia")
                }
                OutlinedButton(onClick = { receiver.stopPlayback() }) {
                    Icon(Icons.Filled.Stop, null, tint = Color.White); Spacer(Modifier.width(6.dp)); Text("Parar", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, text: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tint.copy(alpha = 0.10f)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = 13.sp, color = Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
private fun Step(n: String, title: String, text: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(PanelHi), contentAlignment = Alignment.Center) {
            Text(n, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Accent)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(text, color = Muted, fontSize = 13.sp)
        }
    }
}

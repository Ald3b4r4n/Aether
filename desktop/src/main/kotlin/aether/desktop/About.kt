package aether.desktop

import aether.core.Aether
import aether.core.CHANGELOG
import aether.core.DESKTOP_LICENSES
import aether.core.Developer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Desktop
import java.net.URI

internal const val REPO_URL = Aether.REPO_URL
internal const val RELEASES_URL = "$REPO_URL/releases"

private val Gold = Color(0xFFF5C76B)
internal val BrandGradient = Brush.linearGradient(listOf(Color(0xFF2A1B6E), Color(0xFF5B3FD6), Color(0xFF38BDF8)))

internal fun openUrl(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
        .onFailure { runCatching { ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start() } }
}

internal fun bytes(n: Long): String = when {
    n >= 1 shl 30 -> "%.1f GB".format(n / 1073741824.0)
    n >= 1 shl 20 -> "%.1f MB".format(n / 1048576.0)
    n >= 1 shl 10 -> "%.0f KB".format(n / 1024.0)
    else -> "$n B"
}

/** Faixa no topo quando há versão nova (ou quando a última atualização falhou). */
@Composable
internal fun UpdateBanner(updater: DesktopUpdater, onUpdate: (DesktopRelease) -> Unit, onDetails: () -> Unit) {
    val state by updater.state.collectAsState()
    var installError by remember { mutableStateOf(updater.lastInstallError) }
    val text: String
    var action: (@Composable () -> Unit)? = null
    when (val s = state) {
        is DesktopUpdateState.Available -> {
            text = "Aether ${s.release.version} disponível. O Aether fecha, instala por cima e abre de novo."
            action = {
                TextButton(onClick = onDetails) { Text("Novidades", color = Muted) }
                if (updater.canInstall) {
                    Button(onClick = { onUpdate(s.release) }) { Text("Atualizar") }
                } else {
                    Button(onClick = { openUrl(s.release.pageUrl) }) { Text("Baixar") }
                }
            }
        }
        is DesktopUpdateState.Downloading -> {
            text = "Baixando Aether ${s.release.version}… ${bytes(s.done)}" + if (s.total > 0) " de ${bytes(s.total)}" else ""
        }
        is DesktopUpdateState.Installing -> text = "Instalando Aether ${s.release.version}… o Aether vai fechar e abrir de novo."
        is DesktopUpdateState.Failed -> {
            if (s.release == null) return
            text = "Não foi possível atualizar: ${s.message}"
            action = {
                TextButton(onClick = { openUrl(s.release.pageUrl) }) { Text("Baixar no GitHub", color = Muted) }
                Button(onClick = { onUpdate(s.release) }) { Text("Tentar de novo") }
            }
        }
        else -> {
            val err = installError ?: return
            text = err
            action = {
                TextButton(onClick = { updater.dismissError(); installError = null }) { Text("Ok", color = Muted) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().background(Accent.copy(alpha = 0.14f)).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SystemUpdateAlt, null, tint = Accent)
            Spacer(Modifier.width(12.dp))
            Text(text, modifier = Modifier.weight(1f), fontSize = 13.sp)
            action?.let { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { it() } }
        }
        val s = state
        if (s is DesktopUpdateState.Downloading) {
            Spacer(Modifier.height(8.dp))
            if (s.total > 0) {
                LinearProgressIndicator(progress = { (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Bg)
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Bg)
            }
        }
    }
}

/** Conteúdo da janela "Sobre": desenvolvedor, app e atualização, links, novidades, privacidade e licenças. */
@Composable
internal fun AboutContent(updater: DesktopUpdater, onUpdate: (DesktopRelease) -> Unit) {
    val state by updater.state.collectAsState()
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            DeveloperHeader()
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Cartão do app
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel).padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val logo = remember { appLogo() }
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                            if (logo != null) Image(logo, null, Modifier.size(56.dp)) else Icon(Icons.Filled.Cast, null, tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("Aether", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("versão ${BuildInfo.VERSION} · ${osName()}", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Transforma o PC em uma central de mídia na rede local, como uma TV: recebe vídeos de apps compatíveis com DLNA " +
                            "e o espelhamento da tela e do áudio do celular. Livre e de código aberto, sem nuvem e sem coleta de dados.",
                        color = Color.White, fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    UpdateSection(state, updater, onUpdate)
                }

                // Desenvolvedor
                Text(Developer.WORK, fontSize = 15.sp)
                Text(Developer.BIO, fontSize = 14.sp, color = Muted)
                StackCard(Icons.Rounded.PhoneAndroid, "Android", Developer.ANDROID_LEAD, Developer.ANDROID_STACK, Color(0xFFB794FF))
                StackCard(Icons.Rounded.Computer, "Desktop", Developer.DESKTOP_LEAD, Developer.DESKTOP_STACK, Color(0xFF6EA8FF))

                Section("Links") {
                    LinkRow(Icons.Rounded.Language, "Site e portfólio", "antoniorafael.com.br") { openUrl(Developer.SITE_URL) }
                    LinkRow(Icons.Rounded.Business, "A&R Software Development", "arsoftwaredevelopment.com.br") { openUrl(Developer.COMPANY_URL) }
                    LinkRow(Icons.Rounded.Code, "Repositório do Aether", REPO_URL.removePrefix("https://")) { openUrl(REPO_URL) }
                    LinkRow(Icons.Rounded.Code, "GitHub", Developer.GITHUB_URL.removePrefix("https://")) { openUrl(Developer.GITHUB_URL) }
                    LinkRow(Icons.Rounded.Work, "LinkedIn", Developer.LINKEDIN_NAME) { openUrl(Developer.LINKEDIN_URL) }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { openUrl(Developer.SITE_URL) },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF06121F)),
                    ) { Text("Quero um app como este", fontWeight = FontWeight.SemiBold) }
                }

                // Novidades
                Section("Novidades") {
                    var all by remember { mutableStateOf(false) }
                    val entries = if (all) CHANGELOG else CHANGELOG.take(3)
                    entries.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("v${e.version}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(e.date, color = Muted, fontSize = 12.sp)
                            if (e.version == BuildInfo.VERSION) {
                                Spacer(Modifier.width(8.dp))
                                Text("atual", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        e.notes.forEach { n ->
                            Row {
                                Text("•", color = Accent, modifier = Modifier.width(16.dp))
                                Text(n, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Row {
                        if (CHANGELOG.size > 3) TextButton(onClick = { all = !all }) { Text(if (all) "Mostrar menos" else "Mostrar tudo") }
                        TextButton(onClick = { openUrl(RELEASES_URL) }) { Text("Ver todas as versões") }
                    }
                }

                Section("Privacidade") {
                    Text(
                        "Tudo acontece na sua rede local: o vídeo vai direto do celular ou do app para o PC, sem passar por servidor ou nuvem. " +
                            "A internet só é usada para tocar os links que você enviar e para verificar e baixar atualizações do Aether no GitHub.",
                        fontSize = 13.sp, color = Muted,
                    )
                }

                Section("Licenças") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DESKTOP_LICENSES.forEach {
                            Column {
                                Text(it.title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text(it.detail, fontSize = 12.sp, color = Muted)
                            }
                        }
                    }
                }

                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Aether ${BuildInfo.VERSION} · Kotlin + Compose · VLC", fontSize = 12.sp, color = Muted)
                    Text("Feito no Brasil por ${Developer.NAME}", fontSize = 12.sp, color = Color(0xFF5A6488))
                }
            }
        }
    }
}

/** Topo com o gradiente da marca, a foto e o cargo. */
@Composable
private fun DeveloperHeader() {
    val photo = remember { imageResource("about_photo.jpg") }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(BrandGradient)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val frame = Modifier.size(112.dp).clip(CircleShape).border(3.dp, Gold, CircleShape)
        if (photo != null) {
            Image(photo, Developer.NAME, frame, contentScale = ContentScale.Crop)
        } else {
            Box(frame.background(Color.White.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Person, null, Modifier.size(56.dp), tint = Color.White)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(Developer.NAME, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(Developer.ROLE, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Gold)
        Spacer(Modifier.height(4.dp))
        Text(Developer.COMPANY, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun StackCard(icon: ImageVector, title: String, lead: String, tech: List<String>, accent: Color) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(lead, fontSize = 12.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tech.forEach {
                Text(
                    it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

private fun osName(): String = System.getProperty("os.name").orEmpty().let { if (it.lowercase().contains("win")) "Windows" else it }

@Composable
private fun UpdateSection(state: DesktopUpdateState, updater: DesktopUpdater, onUpdate: (DesktopRelease) -> Unit) {
    val white = Color.White
    when (state) {
        is DesktopUpdateState.Available -> {
            Text("Versão ${state.release.version} disponível", fontWeight = FontWeight.SemiBold, color = white)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (updater.canInstall) {
                    Button(
                        onClick = { onUpdate(state.release) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF2A1B6E)),
                    ) { Text("Baixar e atualizar agora") }
                }
                OutlinedButton(onClick = { openUrl(state.release.pageUrl) }) { Text("Baixar no GitHub", color = white) }
            }
        }
        is DesktopUpdateState.Downloading -> {
            Text("Baixando ${bytes(state.done)}" + if (state.total > 0) " de ${bytes(state.total)}" else "", color = white, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            if (state.total > 0) {
                LinearProgressIndicator(progress = { (state.done.toFloat() / state.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = white)
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = white)
            }
        }
        is DesktopUpdateState.Installing -> Text("Instalando… o Aether vai fechar e abrir de novo.", color = white)
        is DesktopUpdateState.Checking -> Text("Procurando atualizações…", color = white)
        is DesktopUpdateState.UpToDate -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, null, tint = Ok, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Você está na versão mais recente", color = white, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { updater.check() }) { Text("Verificar de novo", color = white) }
        }
        is DesktopUpdateState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Não foi possível verificar: ${state.message}", color = white, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { state.release?.let(onUpdate) ?: updater.check() }) { Text("Tentar de novo", color = white) }
        }
        DesktopUpdateState.Idle -> OutlinedButton(onClick = { updater.check() }) { Text("Procurar atualizações", color = white) }
    }
}

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Accent)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Accent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp), tint = Muted)
    }
}

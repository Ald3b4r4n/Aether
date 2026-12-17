package aether.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import aether.android.BuildConfig
import aether.android.MainActivity
import aether.android.R
import aether.android.UpdateUiState
import aether.android.update.ReleaseInfo
import aether.android.update.UpdateChecker
import aether.android.update.UpdateDownloads
import aether.android.update.UpdateInstaller
import aether.android.aether
import aether.core.ANDROID_LICENSES
import aether.core.CHANGELOG
import aether.core.Developer
import java.util.Locale

private const val REPO_URL = aether.core.Aether.REPO_URL
private const val RELEASES_URL = "$REPO_URL/releases"
private const val RECENT_VERSIONS = 5

private val Ink = Color(0xFF0D1120)
private val Gold = Color(0xFFF5C76B)
private val Mono = FontFamily.Monospace

@Composable
fun AboutScreen(activity: MainActivity, onBack: () -> Unit) {
    val app = activity.aether
    val update by app.update.collectAsState()
    BackHandler(onBack = onBack)

    val uri = LocalUriHandler.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
    ) {
        DeveloperHeader(onBack)
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard(update, onCheck = { app.checkForUpdates() })
            Text(Developer.WORK, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Text(Developer.BIO, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(horizontal = 4.dp))
            StackCard(R.drawable.ic_about_phone, "Android", Developer.ANDROID_LEAD, Developer.ANDROID_STACK, Color(0xFFB794FF))
            StackCard(R.drawable.ic_about_computer, "Desktop", Developer.DESKTOP_LEAD, Developer.DESKTOP_STACK, Color(0xFF6EA8FF))
            LinksCard { url -> runCatching { uri.openUri(url) } }
            ChangelogCard()
            PrivacyCard()
            LicensesCard()
            Footer()
        }
    }
}

// ---------------------------------------------------------------------------- app + versão

@Composable
private fun AppCard(update: UpdateUiState, onCheck: () -> Unit) {
    val uri = LocalUriHandler.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel)) {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Image(painterResource(R.drawable.ic_launcher_fg), contentDescription = null, modifier = Modifier.size(64.dp)) }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Aether", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "versão ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}",
                        fontFamily = Mono, fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Espelha a tela e o áudio do celular no PC e envia links de vídeo para o PC tocar, pela rede local. " +
                    "Livre e de código aberto: tudo vai direto do celular para o PC, sem nuvem e sem coleta de dados.",
                color = Color.White, fontSize = 14.sp,
            )
            Spacer(Modifier.height(18.dp))

            when (update) {
                is UpdateUiState.Available -> UpdatePanel(update.release)
                else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = onCheck, enabled = update != UpdateUiState.Checking) {
                        if (update == UpdateUiState.Checking) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (update) {
                                UpdateUiState.Checking -> "Verificando…"
                                UpdateUiState.UpToDate -> "Você está na versão mais recente"
                                UpdateUiState.Failed -> "Falha ao verificar. Tentar de novo"
                                else -> "Verificar atualizações"
                            },
                        )
                    }
                    FilledTonalButton(onClick = { uri.openUri(REPO_URL) }) {
                        Icon(Icons.Filled.Build, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Código-fonte")
                    }
                }
            }
        }
    }
}

/** Baixa, confere e instala a nova versão sem sair do app. O download continua fora desta tela. */
@Composable
private fun UpdatePanel(release: ReleaseInfo) {
    val app = LocalContext.current.aether
    val uri = LocalUriHandler.current
    val installer = app.updateInstaller
    val downloads = app.updateDownloads
    val version = release.version.toString()
    val current by downloads.state.collectAsState()
    // Estado de outra versão (ex.: download antigo) não vale para esta release.
    val state = current.takeIf {
        when (it) {
            UpdateDownloads.State.Idle -> true
            is UpdateDownloads.State.Downloading -> it.version == version
            is UpdateDownloads.State.Verifying -> it.version == version
            is UpdateDownloads.State.Ready -> it.version == version
            is UpdateDownloads.State.Failed -> it.version == version
        }
    } ?: UpdateDownloads.State.Idle
    var canInstall by remember { mutableStateOf(installer.canInstall()) }
    val scope = rememberCoroutineScope()

    // Volta das configurações (ou do segundo plano): confere a permissão de novo.
    LifecycleResumeEffect(Unit) {
        canInstall = installer.canInstall()
        onPauseOrDispose { }
    }

    // Download concluído e conferido: abre o instalador uma vez.
    LaunchedEffect(state, canInstall) {
        val ready = state as? UpdateDownloads.State.Ready ?: return@LaunchedEffect
        if (canInstall && downloads.autoInstalled != ready.version) {
            downloads.autoInstalled = ready.version
            runCatching { app.installUpdate(ready.apk) }
        }
    }

    val muted = Ink.copy(alpha = 0.7f)
    val goldButton = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF06121F))
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFF5B3FD6))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Versão $version disponível", fontWeight = FontWeight.SemiBold, color = Ink)
                    val size = release.apkSize.takeIf { it > 0 }?.let { " · " + String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", it / 1_048_576f) }.orEmpty()
                    Text("Baixe e instale sem sair do app$size", fontSize = 12.sp, color = muted)
                }
            }

            when (val s = state) {
                UpdateDownloads.State.Idle -> Button(
                    onClick = { downloads.start(release) },
                    enabled = release.apkUrl != null,
                    colors = goldButton,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Baixar e instalar")
                }
                is UpdateDownloads.State.Downloading, is UpdateDownloads.State.Verifying -> {
                    val progress = (s as? UpdateDownloads.State.Downloading)?.progress
                    Text(
                        when {
                            s is UpdateDownloads.State.Verifying -> "Conferindo o arquivo…"
                            progress != null -> "Baixando a atualização… ${(progress * 100).toInt()}%"
                            else -> "Baixando a atualização…"
                        },
                        color = Ink, fontSize = 14.sp,
                    )
                    if (progress != null) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF5B3FD6))
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color(0xFF5B3FD6))
                    }
                    Text(
                        "Pode sair desta tela ou usar outro app: o download continua, com o progresso na barra de notificações.",
                        fontSize = 12.sp, color = muted,
                    )
                    if (s is UpdateDownloads.State.Downloading) {
                        TextButton(onClick = downloads::cancel) { Text("Cancelar") }
                    }
                }
                is UpdateDownloads.State.Ready -> if (!canInstall) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.Lock, contentDescription = null, Modifier.size(20.dp), tint = Color(0xFF5B3FD6))
                        Spacer(Modifier.width(10.dp))
                        Text("Para instalar, permita que o Aether instale apps. Isso só é pedido uma vez.", color = Ink, fontSize = 14.sp)
                    }
                    Button(onClick = installer::openInstallPermission, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Text("Permitir instalação")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, Modifier.size(18.dp), tint = Color(0xFF16A34A))
                        Spacer(Modifier.width(8.dp))
                        Text("Arquivo conferido (SHA-256 e assinatura)", fontWeight = FontWeight.Medium, color = Ink, fontSize = 13.sp)
                    }
                    Text(
                        "Confirme a instalação na tela do Android. Suas configurações e os PCs salvos são mantidos.",
                        fontSize = 13.sp, color = muted,
                    )
                    Button(onClick = { scope.launch { runCatching { app.installUpdate(s.apk) } } }, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Text("Instalar agora")
                    }
                }
                is UpdateDownloads.State.Failed -> {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.Warning, contentDescription = null, Modifier.size(18.dp), tint = Color(0xFFDC2626))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when (s.reason) {
                                UpdateInstaller.Reason.CHECKSUM -> "O arquivo baixado veio corrompido (o SHA-256 não confere) e foi descartado."
                                UpdateInstaller.Reason.WRONG_PACKAGE -> "O arquivo baixado não é uma atualização válida do Aether."
                                UpdateInstaller.Reason.SIGNATURE -> "A atualização não tem a mesma assinatura do app instalado e foi descartada."
                                UpdateInstaller.Reason.NOT_NEWER -> "Você já está com esta versão ou uma mais nova."
                                UpdateInstaller.Reason.NETWORK, UpdateInstaller.Reason.NO_APK -> "Não foi possível baixar a atualização. Verifique a conexão e tente de novo."
                            },
                            color = Color(0xFFDC2626), fontSize = 14.sp,
                        )
                    }
                    Button(onClick = { downloads.start(release) }, colors = goldButton, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tentar de novo")
                    }
                }
            }
            TextButton(onClick = { uri.openUri(release.pageUrl) }) {
                Text("Ver no GitHub", color = muted)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, Modifier.size(16.dp), tint = muted)
            }
        }
    }
}

// ---------------------------------------------------------------------------- desenvolvedor

/** Topo com o gradiente da marca (até atrás da barra de status), a foto e o cargo. */
@Composable
private fun DeveloperHeader(onBack: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(BrandGradient)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White)
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.about_photo),
                contentDescription = Developer.NAME,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(112.dp).clip(CircleShape).border(3.dp, Gold, CircleShape),
            )
            Spacer(Modifier.height(16.dp))
            Text(Developer.NAME, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(Developer.ROLE, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Gold)
            Spacer(Modifier.height(4.dp))
            Text(Developer.COMPANY, fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun StackCard(icon: Int, title: String, lead: String, tech: List<String>, accent: Color) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(icon), contentDescription = null, tint = accent) }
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

@Composable
private fun LinksCard(open: (String) -> Unit) {
    SectionCard {
        CardTitle(Icons.Filled.Person, "Links")
        Spacer(Modifier.height(8.dp))
        LinkRow(R.drawable.ic_about_globe, "Site e portfólio", "antoniorafael.com.br") { open(Developer.SITE_URL) }
        LinkRow(R.drawable.ic_about_work, "A&R Software Development", "arsoftwaredevelopment.com.br") { open(Developer.COMPANY_URL) }
        LinkRow(R.drawable.ic_about_code, "Repositório do Aether", REPO_URL.removePrefix("https://")) { open(REPO_URL) }
        LinkRow(R.drawable.ic_about_code, "GitHub", Developer.GITHUB_URL.removePrefix("https://")) { open(Developer.GITHUB_URL) }
        LinkRow(R.drawable.ic_about_work, "LinkedIn", Developer.LINKEDIN_NAME) { open(Developer.LINKEDIN_URL) }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { open(Developer.SITE_URL) },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF06121F)),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Quero um app como este", fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun LinkRow(icon: Int, label: String, host: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Accent)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(host, fontSize = 12.sp, color = Muted)
        }
        Icon(painterResource(R.drawable.ic_about_open), contentDescription = null, Modifier.size(18.dp), tint = Muted)
    }
}

// ---------------------------------------------------------------------------- novidades

@Composable
private fun ChangelogCard() {
    val uri = LocalUriHandler.current
    val current = BuildConfig.VERSION_NAME.substringBefore('-')
    // Cada versão abre e fecha ao tocar; só a atual começa aberta. As antigas ficam escondidas.
    var expanded by rememberSaveable { mutableStateOf(setOf(current)) }
    var showOlder by rememberSaveable { mutableStateOf(false) }
    val visible = if (showOlder) CHANGELOG else CHANGELOG.take(RECENT_VERSIONS)
    SectionCard {
        CardTitle(Icons.Filled.Star, "Novidades")
        Spacer(Modifier.height(8.dp))
        visible.forEach { entry ->
            val open = entry.version in expanded
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { expanded = if (open) expanded - entry.version else expanded + entry.version }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(CircleShape).background(BrandGradient).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text("v${entry.version}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(10.dp))
                Text(entry.date, fontFamily = Mono, fontSize = 12.sp, color = Muted)
                if (entry.version == current) {
                    Spacer(Modifier.width(8.dp))
                    Text("atual", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (open) "Ocultar novidades" else "Mostrar novidades",
                    tint = Muted,
                )
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    entry.notes.forEach { note ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text("•", color = Accent, modifier = Modifier.width(16.dp))
                            Text(note, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        if (CHANGELOG.size > RECENT_VERSIONS) {
            TextButton(onClick = { showOlder = !showOlder }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showOlder) "Ocultar versões anteriores" else "Mostrar versões anteriores (${CHANGELOG.size - RECENT_VERSIONS})")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { uri.openUri(RELEASES_URL) }, modifier = Modifier.fillMaxWidth()) {
            Text("Ver todas as versões")
        }
    }
}

// ---------------------------------------------------------------------------- privacidade

@Composable
private fun PrivacyCard() {
    SectionCard {
        CardTitle(Icons.Filled.Lock, "Privacidade")
        Spacer(Modifier.height(12.dp))
        Text(
            "A tela e o áudio vão direto do celular para o PC pela rede local: nada passa por servidor ou nuvem. " +
                "A internet só é usada para verificar e baixar atualizações do Aether no GitHub. " +
                "Apps que bloqueiam a captura (como os de streaming com DRM) aparecem pretos e sem som, por decisão do Android.",
            fontSize = 14.sp, color = Muted,
        )
    }
}

// ---------------------------------------------------------------------------- licenças

@Composable
private fun LicensesCard() {
    SectionCard {
        CardTitle(Icons.Filled.Info, "Licenças")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ANDROID_LICENSES.forEach {
                Column {
                    Text(it.title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(it.detail, fontSize = 12.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel).padding(20.dp)) { content() }
}

@Composable
private fun CardTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Indigo)
        Spacer(Modifier.width(10.dp))
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun Footer() {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Aether ${BuildConfig.VERSION_NAME} · Kotlin + Compose", fontSize = 12.sp, color = Muted)
        Text("Feito no Brasil por ${Developer.NAME}", fontSize = 12.sp, color = Color(0xFF5A6488))
    }
}

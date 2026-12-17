package aether.android.ui

import aether.android.MainActivity
import aether.android.UpdateUiState
import aether.android.aether
import aether.android.mirror.MediaMuter
import aether.android.mirror.MirrorState
import aether.android.mirror.MirrorStatus
import aether.android.mirror.ReceiverClient
import aether.core.ReceiverInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(activity: MainActivity, onAbout: () -> Unit) {
    val app = activity.aether
    val receivers by app.receivers.collectAsState()
    val scanning by app.scanning.collectAsState()
    val mirror by MirrorState.status.collectAsState()
    val update by app.update.collectAsState()
    val pendingLink by activity.pendingLink
    val localBlocked by activity.localNetworkBlocked
    var selectedId by remember { mutableStateOf(app.lastReceiverId) }
    val selected = receivers.firstOrNull { it.id == selectedId } ?: receivers.firstOrNull()
    var addingIp by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (update is UpdateUiState.Available) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Accent.copy(alpha = 0.14f)).clickable(onClick = onAbout).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Star, null, tint = Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Versão ${(update as UpdateUiState.Available).release.version} disponível", fontWeight = FontWeight.SemiBold)
                        Text("Toque para ver as novidades e atualizar", fontSize = 12.sp, color = Muted)
                    }
                    Button(onClick = onAbout) { Text("Baixar") }
                }
            }
        }

        if (localBlocked) {
            item {
                Notice("O Android bloqueou o acesso à rede local", "Sem ele o Aether não encontra o PC.") {
                    TextButton(onClick = activity::askLocalNetwork) { Text("Permitir") }
                }
            }
        }

        // Status do espelhamento
        item { MirrorCard(mirror, selected, activity) }

        // Link compartilhado por outro app
        pendingLink?.let { link ->
            item { SharedLinkCard(link, selected, activity, onDone = { activity.pendingLink.value = null }) }
        }

        // PCs na rede
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("PCs na rede", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (scanning) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = app::scan) { Icon(Icons.Filled.Refresh, "Procurar de novo", tint = Muted) }
                }
                IconButton(onClick = { addingIp = true }) { Icon(Icons.Filled.Add, "Adicionar pelo IP", tint = Muted) }
            }
        }
        if (receivers.isEmpty()) {
            item {
                Notice(
                    if (scanning) "Procurando…" else "Nenhum PC encontrado",
                    "Abra o Aether no PC e confira se os dois estão no mesmo Wi-Fi. No Windows, libere o Aether no Firewall " +
                        "(o próprio app do PC oferece o botão). Você também pode adicionar o PC pelo IP mostrado nele.",
                ) {}
            }
        }
        receivers.forEach { r ->
            item(key = r.id) {
                ReceiverRow(r, selected = r.id == selected?.id, onClick = { selectedId = r.id; app.lastReceiverId = r.id }, onRemove = if (r.id.startsWith("manual:")) ({ app.removeManualHost(r.host) }) else null)
            }
        }

        item { SendLinkCard(selected, activity) }

        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(16.dp)) {
                Text("Bom saber", fontWeight = FontWeight.SemiBold, color = Accent)
                Spacer(Modifier.height(8.dp))
                Text(
                    "• Netflix, Prime Video, HBO Max e outros apps com DRM bloqueiam a captura: no PC eles aparecem pretos e sem som. " +
                        "Para esses, use a aba Controle: o PC abre o serviço oficial em tela cheia e o celular vira o controle.\n" +
                        "• Durante o espelhamento, o som de mídia sai só no PC. Notificações, ligações e alarmes continuam tocando no celular.\n" +
                        "• Para vídeos de apps com \"Transmitir\" por DLNA (VLC, BubbleUPnP, Web Video Caster), escolha o PC direto na lista do app.\n" +
                        "• Para o áudio ir junto no espelhamento, o Android pede a permissão do microfone. O Aether não grava o microfone: " +
                        "ela só libera o som que os apps tocam.",
                    fontSize = 13.sp, color = Muted,
                )
            }
        }
    }

    if (addingIp) AddIpDialog(onDismiss = { addingIp = false }, onAdd = { app.addManualHost(it); addingIp = false })
}

@Composable
private fun MirrorCard(status: MirrorStatus, selected: ReceiverInfo?, activity: MainActivity) {
    val active = status is MirrorStatus.Mirroring || status is MirrorStatus.Connecting
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandGradient).padding(22.dp)) {
        Text(
            when (status) {
                is MirrorStatus.Mirroring -> "Espelhando em ${status.receiver}"
                is MirrorStatus.Connecting -> "Conectando em ${status.receiver}…"
                else -> "Espelhar a tela"
            },
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when (status) {
                is MirrorStatus.Mirroring -> "${status.width}×${status.height} · " + if (status.audio) "tela e áudio" else "sem áudio (permissão negada ou aparelho não permite)"
                is MirrorStatus.Connecting -> "Preparando a captura da tela"
                is MirrorStatus.Failed -> status.message
                MirrorStatus.Idle -> if (selected != null) "Mostra a tela e o som do celular em \"${selected.name}\"." else "Escolha um PC na lista abaixo."
            },
            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
        )
        Spacer(Modifier.height(12.dp))
        val ctx = activity
        var soundOnlyPc by remember { mutableStateOf(MediaMuter.isEnabled(ctx)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Som só no PC", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Desliga o som de mídia do celular. Notificações e ligações continuam.", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
            }
            Switch(
                checked = soundOnlyPc,
                onCheckedChange = { soundOnlyPc = it; MediaMuter.setEnabled(ctx, it) },
                enabled = !active,
                colors = SwitchDefaults.colors(checkedTrackColor = Color.White, checkedThumbColor = Color(0xFF2A1B6E)),
            )
        }
        Spacer(Modifier.height(12.dp))
        val onLight = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF2A1B6E))
        if (active) {
            Button(onClick = activity::stopMirror, colors = onLight, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Close, null); Spacer(Modifier.width(8.dp)); Text("Parar espelhamento")
            }
        } else {
            Button(onClick = { selected?.let(activity::startMirror) }, enabled = selected != null, colors = onLight, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Espelhar agora")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { activity.pickingAppFor.value = selected },
                enabled = selected != null,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Search, null); Spacer(Modifier.width(8.dp)); Text("Buscar um app para espelhar")
            }
        }
    }
}

@Composable
private fun ReceiverRow(r: ReceiverInfo, selected: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
            .then(if (selected) Modifier.border(2.dp, Accent, RoundedCornerShape(18.dp)) else Modifier)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (selected) Accent else PanelHi), contentAlignment = Alignment.Center) {
            Text("PC", fontWeight = FontWeight.Bold, color = if (selected) Color(0xFF06121F) else Color.White, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, fontWeight = FontWeight.Medium)
            Text(
                r.host + (if (r.version.isNotBlank()) " · Aether ${r.version}" else " · adicionado pelo IP"),
                fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Muted,
            )
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, "Remover", tint = Muted) }
    }
}

@Composable
private fun SendLinkCard(selected: ReceiverInfo?, activity: MainActivity) {
    var url by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(16.dp)) {
        Text("Tocar um link no PC", fontWeight = FontWeight.SemiBold)
        Text("Vídeo ou áudio direto (MP4, MKV, HLS .m3u8, MP3…). Também dá para usar o Compartilhar de outros apps.", fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            url, { url = it; result = null }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("https://…") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val target = selected ?: return@Button
                val link = ReceiverClient.extractUrl(url) ?: run { result = "Isso não parece um link http(s)."; return@Button }
                sending = true
                scope.launch {
                    result = withContext(Dispatchers.IO) {
                        runCatching { activity.sendLink(target, link) }.fold({ "Enviado para ${target.name}." }, { "Falhou: ${it.message}" })
                    }
                    sending = false
                }
            },
            enabled = selected != null && url.isNotBlank() && !sending,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(8.dp)); Text(if (selected != null) "Tocar em ${selected.name}" else "Escolha um PC")
        }
        result?.let { Text(it, fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun SharedLinkCard(link: String, selected: ReceiverInfo?, activity: MainActivity, onDone: () -> Unit) {
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(link) { result = null }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Accent.copy(alpha = 0.12f)).padding(16.dp)) {
        Text("Link recebido", fontWeight = FontWeight.SemiBold)
        Text(link, fontSize = 12.sp, color = Muted, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val target = selected ?: return@Button
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { activity.sendLink(target, link) } }
                        if (r.isSuccess) onDone() else result = "Falhou: ${r.exceptionOrNull()?.message}"
                    }
                },
                enabled = selected != null,
            ) { Text(if (selected != null) "Tocar em ${selected.name}" else "Escolha um PC") }
            OutlinedButton(onClick = onDone) { Text("Descartar") }
        }
        result?.let { Text(it, fontSize = 13.sp, color = Bad, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun AddIpDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var ip by remember { mutableStateOf("") }
    val valid = Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(ip.trim())
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adicionar PC pelo IP") },
        text = {
            Column {
                Text("O IP aparece na tela do Aether no PC, em Rede.", fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(ip, { ip = it }, singleLine = true, placeholder = { Text("192.168.0.10") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(ip.trim()) }, enabled = valid) { Text("Adicionar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun Notice(title: String, text: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Warning, null, tint = Warn)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, fontSize = 13.sp, color = Muted)
        }
        actions()
    }
}

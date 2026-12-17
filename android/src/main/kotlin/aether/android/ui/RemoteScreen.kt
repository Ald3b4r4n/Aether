package aether.android.ui

import aether.android.MainActivity
import aether.android.aether
import aether.android.remote.RemoteState
import aether.core.MouseButton
import aether.core.ReceiverInfo
import aether.core.RemoteCommand
import aether.core.RemoteKey
import aether.core.StreamingServices
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Aba Controle: o celular vira o controle remoto do PC (Modo TV, teclado, mouse e volume). */
@Composable
fun RemoteScreen(activity: MainActivity) {
    val app = activity.aether
    val state by app.remote.state.collectAsState()
    val receivers by app.receivers.collectAsState()
    val selected = receivers.firstOrNull { it.id == app.lastReceiverId } ?: receivers.firstOrNull()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (val st = state) {
            is RemoteState.Ready -> Controls(activity, st.receiver)
            is RemoteState.Connecting -> Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Conectando em ${st.receiver}…")
                }
            }
            is RemoteState.Pairing -> PairingCard(st, onPair = app.remote::pair, onCancel = app.remote::disconnect)
            else -> ConnectCard(
                selected, receivers, (st as? RemoteState.Failed)?.message,
                onConnect = { r ->
                    app.lastReceiverId = r.id
                    app.remote.connect(r)
                },
                onScan = app::scan,
            )
        }
    }
}

@Composable
private fun ConnectCard(selected: ReceiverInfo?, receivers: List<ReceiverInfo>, error: String?, onConnect: (ReceiverInfo) -> Unit, onScan: () -> Unit) {
    var chosen by remember(selected) { mutableStateOf(selected) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandGradient).padding(22.dp)) {
        Text("Controle remoto do PC", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Abra Netflix, Prime Video, HBO Max, Crunchyroll ou YouTube no PC e controle tudo daqui: setas, OK, play/pausa, volume, touchpad e teclado.",
            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
        )
    }
    if (error != null) Card { Text(error, color = Bad, fontSize = 14.sp) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Escolha o PC", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = onScan) { Text("Procurar") }
    }
    if (receivers.isEmpty()) {
        Card { Text("Nenhum PC encontrado. Abra o Aether no PC (mesmo Wi-Fi) ou adicione pelo IP na aba Espelhar.", color = Muted, fontSize = 13.sp) }
    }
    receivers.forEach { r ->
        val sel = r.id == chosen?.id
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel)
                .then(if (sel) Modifier.border(2.dp, Accent, RoundedCornerShape(18.dp)) else Modifier)
                .clickable { chosen = r }.padding(14.dp),
        ) {
            Column {
                Text(r.name, fontWeight = FontWeight.Medium)
                Text(r.host, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Muted)
            }
        }
    }
    val target = chosen
    Button(onClick = { target?.let(onConnect) }, enabled = target != null, modifier = Modifier.fillMaxWidth()) {
        Text(if (target != null) "Controlar ${target.name}" else "Escolha um PC")
    }
    Text("Na primeira vez, o app do PC mostra um código de 4 dígitos para você digitar aqui.", color = Muted, fontSize = 12.sp)
}

@Composable
private fun PairingCard(st: RemoteState.Pairing, onPair: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    Card {
        Text("Parear com ${st.receiver}", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Spacer(Modifier.height(6.dp))
        Text("Digite o código que apareceu no Aether do PC.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            code, { v -> code = v.filter(Char::isDigit).take(4) },
            singleLine = true,
            textStyle = TextStyle(fontSize = 28.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (code.length == 4) { onPair(code); code = "" } }),
            modifier = Modifier.fillMaxWidth(),
        )
        st.message?.let { Text(it, color = Bad, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onPair(code); code = "" }, enabled = code.length == 4) { Text("Parear") }
            OutlinedButton(onClick = onCancel) { Text("Cancelar") }
        }
    }
}

@Composable
private fun Controls(activity: MainActivity, receiver: String) {
    val remote = activity.aether.remote
    val haptic = LocalHapticFeedback.current
    val send: (RemoteCommand) -> Unit = { c ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        remote.send(c)
    }
    val key: (RemoteKey) -> Unit = { send(RemoteCommand.Key(it)) }
    var touchpad by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(Ok))
        Spacer(Modifier.width(8.dp))
        Text("Controlando $receiver", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = remote::disconnect) { Text("Desconectar") }
    }

    // Modo TV: abre o serviço no PC em tela cheia.
    Text("Abrir no PC", color = Muted, fontSize = 13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StreamingServices.ALL.forEach { s ->
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(Color(s.color)).clickable { send(RemoteCommand.Launch(s.id)) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) { Text(s.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
        }
    }

    Segmented(listOf("Botões", "Touchpad"), if (touchpad) 1 else 0) { touchpad = it == 1 }

    if (touchpad) {
        Touchpad(onMove = remote::move, onClick = { b, d -> send(RemoteCommand.Click(b, d)) }, onScroll = { send(RemoteCommand.Scroll(it)) })
    } else {
        DPad(key)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("⏪ 10s", Modifier.weight(1f)) { key(RemoteKey.SEEK_BACK) }
        Pill("⏯ Play/Pausa", Modifier.weight(1.4f), primary = true) { key(RemoteKey.PLAY_PAUSE) }
        Pill("10s ⏩", Modifier.weight(1f)) { key(RemoteKey.SEEK_FORWARD) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Vol −", Modifier.weight(1f)) { key(RemoteKey.VOLUME_DOWN) }
        Pill("Mudo", Modifier.weight(1f)) { key(RemoteKey.MUTE) }
        Pill("Vol +", Modifier.weight(1f)) { key(RemoteKey.VOLUME_UP) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Voltar", Modifier.weight(1f)) { key(RemoteKey.BACK) }
        Pill("Esc", Modifier.weight(1f)) { key(RemoteKey.ESCAPE) }
        Pill("Tela cheia", Modifier.weight(1f)) { key(RemoteKey.FULLSCREEN) }
        Pill("Fechar", Modifier.weight(1f)) { key(RemoteKey.CLOSE_WINDOW) }
    }

    KeyboardCard(onText = { send(RemoteCommand.Text(it)) }, onKey = key)
}

@Composable
private fun DPad(key: (RemoteKey) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(240.dp).clip(CircleShape).background(Panel)) {
            ArrowButton(Icons.Filled.KeyboardArrowUp, "Cima", Modifier.align(Alignment.TopCenter)) { key(RemoteKey.UP) }
            ArrowButton(Icons.Filled.KeyboardArrowDown, "Baixo", Modifier.align(Alignment.BottomCenter)) { key(RemoteKey.DOWN) }
            ArrowButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Esquerda", Modifier.align(Alignment.CenterStart)) { key(RemoteKey.LEFT) }
            ArrowButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Direita", Modifier.align(Alignment.CenterEnd)) { key(RemoteKey.RIGHT) }
            Box(
                Modifier.align(Alignment.Center).size(92.dp).clip(CircleShape).background(BrandGradient).clickable { key(RemoteKey.ENTER) },
                contentAlignment = Alignment.Center,
            ) { Text("OK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
        }
    }
}

@Composable
private fun ArrowButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(74.dp)) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(44.dp))
    }
}

@Composable
private fun Touchpad(onMove: (Float, Float) -> Unit, onClick: (MouseButton, Boolean) -> Unit, onScroll: (Int) -> Unit) {
    val scrollAcc = remember { mutableFloatStateOf(0f) }
    Row(Modifier.fillMaxWidth().height(280.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Panel)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onClick(MouseButton.LEFT, false) },
                        onDoubleTap = { onClick(MouseButton.LEFT, true) },
                        onLongPress = { onClick(MouseButton.RIGHT, false) },
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onMove(drag.x * SENSITIVITY, drag.y * SENSITIVITY)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("Arraste para mover\nToque: clique · Toque duplo: duplo clique\nSegure: botão direito", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Box(
            Modifier.width(48.dp).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(PanelHi)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dy ->
                        change.consume()
                        scrollAcc.floatValue += dy
                        val steps = (scrollAcc.floatValue / 40f).toInt()
                        if (steps != 0) {
                            scrollAcc.floatValue -= steps * 40f
                            onScroll(-steps) // arrastar para cima desce a página, como no touchpad do notebook
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Text("⇕", color = Muted, fontSize = 22.sp) }
    }
}

@Composable
private fun KeyboardCard(onText: (String) -> Unit, onKey: (RemoteKey) -> Unit) {
    var text by remember { mutableStateOf("") }
    val submit = { if (text.isNotEmpty()) { onText(text); text = "" } }
    Card {
        Text("Digitar no PC", fontWeight = FontWeight.SemiBold)
        Text("Para a busca da Netflix, do YouTube e dos outros. Selecione o campo de busca antes.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it.take(RemoteCommand.MAX_TEXT) }, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text("Texto") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
            )
            IconButton(onClick = submit) { Icon(Icons.AutoMirrored.Filled.Send, "Enviar texto", tint = Accent) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("⌫", Modifier.weight(1f)) { onKey(RemoteKey.BACKSPACE) }
            Pill("Espaço", Modifier.weight(1.4f)) { onKey(RemoteKey.SPACE) }
            Pill("Tab", Modifier.weight(1f)) { onKey(RemoteKey.TAB) }
            Pill("Enter", Modifier.weight(1.2f)) { onKey(RemoteKey.ENTER) }
        }
    }
}

@Composable
private fun Pill(label: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(16.dp)).background(if (primary) Accent else Panel).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (primary) Color(0xFF06121F) else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(4.dp)) {
        options.forEachIndexed { i, label -> SegmentItem(label, i == selected) { onSelect(i) } }
    }
}

@Composable
private fun RowScope.SegmentItem(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (active) PanelHi else Color.Transparent).clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = if (active) Color.White else Muted, fontSize = 14.sp)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(16.dp)) { content() }
}

private const val SENSITIVITY = 1.6f

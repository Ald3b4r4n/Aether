package aether.desktop

import aether.core.StreamingService
import aether.core.StreamingServices
import aether.desktop.remote.Launcher
import aether.desktop.remote.PairRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Modo TV: atalhos para os sites oficiais dos serviços, abertos em tela cheia. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvModeSection(receiver: Receiver) {
    val hasChrome = remember { Launcher.chromePath() != null }
    Section("Modo TV") {
        Text(
            "Abre o serviço em tela cheia no PC, no site oficial e com a sua conta. No celular, use a aba Controle do app Aether para navegar, dar play e mudar o volume sem levantar do sofá.",
            color = Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StreamingServices.ALL.forEach { s -> ServiceTile(s) { receiver.openService(s) } }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (hasChrome) "Abre no Google Chrome, em janela própria e tela cheia (F11 ou o botão Tela cheia do controle alternam)."
            else "Google Chrome não encontrado: os serviços abrem no Edge ou no navegador padrão.",
            color = Muted, fontSize = 12.sp,
        )
    }
}

@Composable
private fun ServiceTile(s: StreamingService, onClick: () -> Unit) {
    Box(
        Modifier.width(150.dp).height(64.dp).clip(RoundedCornerShape(12.dp)).background(Color(s.color)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(s.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

/** Celulares autorizados a controlar o PC. */
@Composable
internal fun RemotesSection(receiver: Receiver, settings: DesktopSettings) {
    val trusted by settings.trustedRemotes.collectAsState()
    val connected by receiver.remote.connected.collectAsState()
    Section("Controle remoto") {
        if (trusted.isEmpty()) {
            Text(
                "Nenhum celular autorizado. No app Aether do celular, abra Controle e escolha este PC: um código vai aparecer aqui na tela para você digitar no celular.",
                color = Muted, fontSize = 13.sp,
            )
        }
        trusted.forEach { (id, name) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Icon(Icons.Filled.PhoneAndroid, null, tint = if (name in connected) Ok else Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (name in connected) Text("conectado", color = Ok, fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { settings.forget(id) }) { Text("Remover") }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Um celular autorizado controla o teclado e o mouse deste PC. Remova os que você não usa mais.", color = Muted, fontSize = 12.sp)
    }
}

/** Janela do pedido de pareamento: o código que a pessoa digita no celular. */
@Composable
internal fun PairingContent(req: PairRequest, onReject: () -> Unit) {
    Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("${req.deviceName} quer controlar este PC", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(PanelHi).padding(horizontal = 28.dp, vertical = 14.dp)) {
                Text(req.code.toCharArray().joinToString(" "), fontSize = 44.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Accent)
            }
            Spacer(Modifier.height(18.dp))
            Text("Digite este código no celular para autorizar. Se não foi você, recuse.", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onReject) { Text("Recusar") }
        }
    }
}

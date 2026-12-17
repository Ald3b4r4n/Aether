package aether.android.ui

import aether.android.MainActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

internal val Accent = Color(0xFF38BDF8)
internal val Indigo = Color(0xFF8B5CF6)
internal val Bg = Color(0xFF0B0F1E)
internal val Panel = Color(0xFF141A2E)
internal val PanelHi = Color(0xFF1D2540)
internal val Muted = Color(0xFF8D96B5)
internal val Ok = Color(0xFF4ADE80)
internal val Bad = Color(0xFFF87171)
internal val Warn = Color(0xFFFBBF24)
internal val BrandGradient = Brush.linearGradient(listOf(Color(0xFF2A1B6E), Color(0xFF5B3FD6), Color(0xFF38BDF8)))

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF06121F),
    secondary = Indigo,
    background = Bg,
    surface = Panel,
    onSurface = Color(0xFFE6EAF7),
    onBackground = Color(0xFFE6EAF7),
)

@Composable
fun AetherRoot(activity: MainActivity) {
    var about by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val picking = activity.pickingAppFor.value
    MaterialTheme(colorScheme = scheme) {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            if (about) {
                AboutScreen(activity, onBack = { about = false })
            } else if (picking != null) {
                AppPickerScreen(picking.name, onBack = { activity.pickingAppFor.value = null }, onPick = { app ->
                    activity.pickingAppFor.value = null
                    activity.startMirror(picking, app.packageName)
                })
            } else {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Aether", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text(if (tab == 0) "Seu celular na tela do PC" else "O celular como controle do PC", color = Muted, fontSize = 14.sp)
                        }
                        IconButton(onClick = { about = true }) { Icon(Icons.Filled.Info, "Sobre", tint = Muted) }
                    }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Segmented(listOf("Espelhar", "Controle"), tab) { tab = it }
                    }
                    if (tab == 0) HomeScreen(activity, onAbout = { about = true }) else RemoteScreen(activity)
                }
            }
        }
    }
}

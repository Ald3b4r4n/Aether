package aether.android.ui

import aether.android.MainActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
    MaterialTheme(colorScheme = scheme) {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            if (about) AboutScreen(activity, onBack = { about = false }) else HomeScreen(activity, onAbout = { about = true })
        }
    }
}

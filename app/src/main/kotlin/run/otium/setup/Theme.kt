package run.otium.setup

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// OTIUM's colors, from ../brand/brand-sheet.html: gold, paper, ink, raised, dim, terracotta
private val LIGHT = lightColorScheme(
    primary = Color(0xFF9A671D),
    onPrimary = Color(0xFFFAF7F0),
    surface = Color(0xFFFAF7F0),
    onSurface = Color(0xFF1F1C16),
    secondaryContainer = Color(0xFFF1EDE2),
    surfaceVariant = Color(0xFFF1EDE2),
    onSurfaceVariant = Color(0xA31F1C16),
    error = Color(0xFFB4543C),
)
private val DARK = darkColorScheme(
    primary = Color(0xFFD4A253),
    onPrimary = Color(0xFF14120E),
    surface = Color(0xFF14120E),
    onSurface = Color(0xFFF3EDE1),
    secondaryContainer = Color(0xFF24201A),
    surfaceVariant = Color(0xFF1C1914),
    onSurfaceVariant = Color(0xA3F3EDE1),
    error = Color(0xFFD2694D),
)

/** OTIUM's look. The font is the ROM's own, Exo 2. */
@Composable
fun OtiumTheme(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) DARK else LIGHT, content = content)

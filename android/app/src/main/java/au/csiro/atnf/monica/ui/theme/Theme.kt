package au.csiro.atnf.monica.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Observatory-inspired technical palette (high-contrast for control-room & outdoor use)
val MonicaCyan = Color(0xFF00B4D8)
val MonicaDeepBlue = Color(0xFF0A2463)
val MonicaSlate = Color(0xFF1E293B)
val MonicaAlarmBgLight = Color(0xFFFFF176)
val MonicaAlarmTextLight = Color(0xFFC62828)
val MonicaAlarmBgDark = Color(0xFF5C1A1B)
val MonicaAlarmTextDark = Color(0xFFFF8A80)
val MonicaStaleText = Color(0xFF9E9E9E)

// Distinct high-contrast colors for multi-series time series graphs
val SeriesPalette = listOf(
    Color(0xFF00B4D8), // Cyan
    Color(0xFFFF6D00), // Orange
    Color(0xFF00C853), // Green
    Color(0xFFAB47BC), // Purple
    Color(0xFFFFD600), // Amber/Gold
    Color(0xFFEF5350), // Red
    Color(0xFF26A69A), // Teal
    Color(0xFFEC407A)  // Pink
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF003547),
    primaryContainer = Color(0xFF004D66),
    onPrimaryContainer = Color(0xFFBFE9FF),
    secondary = Color(0xFF81C784),
    onSecondary = Color(0xFF003910),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF334155),
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = Color(0xFFFF6B6B)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF006494),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCE8FF),
    onPrimaryContainer = Color(0xFF001E30),
    secondary = Color(0xFF2E7D32),
    onSecondary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFC62828)
)

@Composable
fun MonicaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}

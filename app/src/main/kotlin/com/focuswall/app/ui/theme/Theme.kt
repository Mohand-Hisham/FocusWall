package com.focuswall.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.focuswall.app.data.ThemeChoice

// Petrol is the app; brick red always means "blocked".
val LightColors = lightColorScheme(
    primary = Color(0xFF0F5E63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6E7),
    onPrimaryContainer = Color(0xFF06363A),
    secondary = Color(0xFFB24A2A),
    onSecondary = Color.White,
    // Material marks chosen chips and tabs with this pair, so it stays petrol.
    secondaryContainer = Color(0xFFCFE6E7),
    onSecondaryContainer = Color(0xFF06363A),
    tertiary = Color(0xFF6A5B1E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF1E6B8),
    onTertiaryContainer = Color(0xFF3B3108),
    background = Color(0xFFF2F5F6),
    onBackground = Color(0xFF142225),
    surface = Color(0xFFF2F5F6),
    onSurface = Color(0xFF142225),
    surfaceVariant = Color(0xFFDDE5E7),
    onSurfaceVariant = Color(0xFF4A5C60),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFE9EEF0),
    surfaceContainerHigh = Color(0xFFE3EAEC),
    surfaceContainerHighest = Color(0xFFDDE5E7),
    outline = Color(0xFF75878B),
    outlineVariant = Color(0xFFC6D2D5),
    error = Color(0xFFA8242F),
    errorContainer = Color(0xFFF8DDD3),
    onErrorContainer = Color(0xFF5A1F0C),
)

val DarkColors = darkColorScheme(
    primary = Color(0xFF7CC9CC),
    onPrimary = Color(0xFF05363A),
    primaryContainer = Color(0xFF134B50),
    onPrimaryContainer = Color(0xFFCDEBEC),
    secondary = Color(0xFFF09A7A),
    onSecondary = Color(0xFF55200E),
    secondaryContainer = Color(0xFF134B50),
    onSecondaryContainer = Color(0xFFCDEBEC),
    tertiary = Color(0xFFDACB87),
    onTertiary = Color(0xFF3B3108),
    tertiaryContainer = Color(0xFF52481A),
    onTertiaryContainer = Color(0xFFF7E9B4),
    background = Color(0xFF0D1618),
    onBackground = Color(0xFFDCE6E8),
    surface = Color(0xFF0D1618),
    onSurface = Color(0xFFDCE6E8),
    surfaceVariant = Color(0xFF2B3A3D),
    onSurfaceVariant = Color(0xFFA9BABE),
    surfaceContainerLowest = Color(0xFF091113),
    surfaceContainerLow = Color(0xFF152124),
    surfaceContainer = Color(0xFF1A272A),
    surfaceContainerHigh = Color(0xFF223033),
    surfaceContainerHighest = Color(0xFF2B3A3D),
    outline = Color(0xFF7F9195),
    outlineVariant = Color(0xFF364649),
    error = Color(0xFFFFB3B4),
    errorContainer = Color(0xFF6E2F1A),
    onErrorContainer = Color(0xFFFFDDD1),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val AppTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun FocusWallTheme(theme: ThemeChoice = ThemeChoice.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (theme) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(if (dark) DarkColors else LightColors, shapes = AppShapes, typography = AppTypography, content = content)
}

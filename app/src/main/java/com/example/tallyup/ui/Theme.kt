package com.example.tallyup.ui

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
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Palette adapted from Kanri (GPL-3.0, see NOTICE-UI-ATTRIBUTION.md): soft-cream light theme and
// charcoal dark theme with monochrome primaries and bordered surfaces.
private val OffWhite = Color(0xFFF2F2F5)
private val Cream = Color(0xFFFAF9F5)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Cream,
    primaryContainer = Color(0xFFECEAE2),
    onPrimaryContainer = Color.Black,
    secondary = Color(0xFF1F1E1A),
    onSecondary = Cream,
    secondaryContainer = Color(0xFFE6E3DB),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF3B3931),
    onTertiary = Cream,
    tertiaryContainer = Color(0xFFDFDCD4),
    onTertiaryContainer = Color.Black,
    background = Cream,
    onBackground = Color.Black,
    surface = Cream,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFECEAE2),
    onSurfaceVariant = Color(0xFF48453C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F5EF),
    surfaceContainer = Color(0xFFF4F2EB),
    surfaceContainerHigh = Color(0xFFEFECE4),
    surfaceContainerHighest = Color(0xFFE6E3DB),
    outline = Color(0xFF949185),
    outlineVariant = Color(0xFFDDD9CD)
)

private val DarkColors = darkColorScheme(
    primary = OffWhite,
    onPrimary = Color(0xFF121212),
    primaryContainer = Color(0xFF2C2C2C),
    onPrimaryContainer = OffWhite,
    secondary = Color(0xFFE2E2E2),
    onSecondary = Color(0xFF121212),
    secondaryContainer = Color(0xFF222222),
    onSecondaryContainer = Color(0xFFE2E2E2),
    tertiary = Color(0xFFCCCCCC),
    onTertiary = Color(0xFF121212),
    tertiaryContainer = Color(0xFF1A1A1A),
    onTertiaryContainer = Color(0xFFCCCCCC),
    background = Color(0xFF121212),
    onBackground = OffWhite,
    surface = Color(0xFF121212),
    onSurface = OffWhite,
    surfaceVariant = Color(0xFF222222),
    onSurfaceVariant = Color(0xFFA6A6A6),
    surfaceContainerLowest = Color(0xFF0E0E0E),
    surfaceContainerLow = Color(0xFF161616),
    surfaceContainer = Color(0xFF1A1A1A),
    surfaceContainerHigh = Color(0xFF222222),
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = Color(0xFF383838),
    outlineVariant = Color(0xFF262626)
)

private val TallyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val IncomeColor = Color(0xFF30A46C)
val ExpenseColor = Color(0xFFE5484D)

/** themeMode: 0 = follow system, 1 = light, 2 = dark */
@Composable
fun TallyTheme(themeMode: Int, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = TallyTypography,
        shapes = TallyShapes,
        content = content
    )
}

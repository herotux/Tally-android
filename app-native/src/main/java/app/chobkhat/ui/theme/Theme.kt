package app.chobkhat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightScheme = lightColorScheme(
    primary = ChobColors.BrandLight,
    onPrimary = ChobColors.LightSurface,
    primaryContainer = ChobColors.LightSurfaceAlt,
    onPrimaryContainer = ChobColors.LightText,
    secondary = ChobColors.LightTextSecondary,
    background = ChobColors.LightBackground,
    onBackground = ChobColors.LightText,
    surface = ChobColors.LightSurface,
    onSurface = ChobColors.LightText,
    surfaceVariant = ChobColors.LightSurfaceAlt,
    onSurfaceVariant = ChobColors.LightTextSecondary,
    outline = ChobColors.LightOutline,
    error = ChobColors.Expense
)

private val ChobShapes = Shapes(\n    extraSmall = RoundedCornerShape(8.dp),\n    small = RoundedCornerShape(12.dp),\n    medium = RoundedCornerShape(16.dp),\n    large = RoundedCornerShape(20.dp),\n    extraLarge = RoundedCornerShape(24.dp)\n)\n\nprivate val DarkScheme = darkColorScheme(
    primary = ChobColors.BrandDark,
    onPrimary = ChobColors.DarkBackground,
    primaryContainer = ColorTokens.DarkBrandContainer,
    onPrimaryContainer = ChobColors.DarkText,
    secondary = ChobColors.DarkTextSecondary,
    background = ChobColors.DarkBackground,
    onBackground = ChobColors.DarkText,
    surface = ChobColors.DarkSurface,
    onSurface = ChobColors.DarkText,
    surfaceVariant = ChobColors.DarkSurfaceAlt,
    onSurfaceVariant = ChobColors.DarkTextSecondary,
    outline = ChobColors.DarkOutline,
    error = ChobColors.ExpenseDark
)

@Composable
fun ChobKhatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = ChobTypography,
        shapes = ChobShapes,
        content = content
    )
}

private object ColorTokens {
    val DarkBrandContainer = androidx.compose.ui.graphics.Color(0xFF203A30)
}

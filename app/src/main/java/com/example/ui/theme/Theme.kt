package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalMatrixTokens = staticCompositionLocalOf { OledDarkTokens }

private val ZeroRadiusShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

@Composable
fun MatrixDeskTheme(
    tokens: MatrixTokens = OledDarkTokens,
    content: @Composable () -> Unit
) {
    val colorScheme = if (tokens.isDark) {
        darkColorScheme(
            primary = tokens.cyan,
            onPrimary = tokens.tileBg,
            secondary = tokens.emerald,
            onSecondary = tokens.tileBg,
            tertiary = tokens.amber,
            error = tokens.red,
            background = tokens.tileBg,
            onBackground = tokens.textPrimary,
            surface = tokens.tileBg,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.tileHover,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.gridLine,
            outlineVariant = tokens.rowLine
        )
    } else {
        lightColorScheme(
            primary = tokens.cyan,
            onPrimary = tokens.tileBg,
            secondary = tokens.emerald,
            onSecondary = tokens.tileBg,
            tertiary = tokens.amber,
            error = tokens.red,
            background = tokens.tileBg,
            onBackground = tokens.textPrimary,
            surface = tokens.tileBg,
            onSurface = tokens.textPrimary,
            surfaceVariant = tokens.tileHover,
            onSurfaceVariant = tokens.textSecondary,
            outline = tokens.gridLine,
            outlineVariant = tokens.rowLine
        )
    }

    CompositionLocalProvider(LocalMatrixTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MatrixTypography,
            shapes = ZeroRadiusShapes,
            content = content
        )
    }
}

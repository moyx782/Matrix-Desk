package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class MatrixTokens(
    val id: String,
    val displayName: String,
    val isDark: Boolean,
    val gridLine: Color,
    val rowLine: Color,
    val tileBg: Color,
    val tileHover: Color,
    val tileActive: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val cyan: Color,
    val emerald: Color,
    val amber: Color,
    val red: Color,
    val rose: Color,
    val drawerBg: Color,
    val pulseBg: Color,
    val critBg: Color,
    val warnBg: Color,
    val scrimBg: Color
)

val OledDarkTokens = MatrixTokens(
    id = "oled",
    displayName = "OLED 深邃黑 #09090B",
    isDark = true,
    gridLine = Color(0xFF27272A),
    rowLine = Color(0xFF18181B),
    tileBg = Color(0xFF09090B),
    tileHover = Color(0xFF111115),
    tileActive = Color(0xFF16161D),
    textPrimary = Color(0xFFF4F4F5),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF52525B),
    cyan = Color(0xFF06B6D4),
    emerald = Color(0xFF10B981),
    amber = Color(0xFFF59E0B),
    red = Color(0xFFEF4444),
    rose = Color(0xFFE11D48),
    drawerBg = Color(0xF509090B),
    pulseBg = Color(0xA627272A),
    critBg = Color(0x14EF4444),
    warnBg = Color(0x12F59E0B),
    scrimBg = Color(0xB8000000)
)

val EinkLightTokens = MatrixTokens(
    id = "eink",
    displayName = "墨水屏浅色 #FAFAFA",
    isDark = false,
    gridLine = Color(0xFFD4D4D8),
    rowLine = Color(0xFFE4E4E7),
    tileBg = Color(0xFFFAFAFA),
    tileHover = Color(0xFFF4F4F5),
    tileActive = Color(0xFFECECEF),
    textPrimary = Color(0xFF09090B),
    textSecondary = Color(0xFF52525B),
    textMuted = Color(0xFFA1A1AA),
    cyan = Color(0xFF0284C7),
    emerald = Color(0xFF059669),
    amber = Color(0xFFD97706),
    red = Color(0xFFDC2626),
    rose = Color(0xFFBE123C),
    drawerBg = Color(0xF7FAFAFA),
    pulseBg = Color(0xA6D4D4D8),
    critBg = Color(0x10DC2626),
    warnBg = Color(0x10D97706),
    scrimBg = Color(0x9909090B)
)

/**
 * Extensible Theme Token Registry.
 * Secondary developers can register custom theme packs or override primary accent hex at runtime.
 */
object ThemeTokenRegistry {
    private val themes = linkedMapOf(
        OledDarkTokens.id to OledDarkTokens,
        EinkLightTokens.id to EinkLightTokens
    )

    fun register(tokens: MatrixTokens) {
        themes[tokens.id] = tokens
    }

    fun all(): List<MatrixTokens> = themes.values.toList()

    fun resolve(themeId: String, customAccentHex: String = ""): MatrixTokens {
        val base = themes[themeId] ?: OledDarkTokens
        val parsedAccent = parseHexColorOrNull(customAccentHex)
        return if (parsedAccent != null) base.copy(cyan = parsedAccent) else base
    }

    fun parseHexColorOrNull(raw: String): Color? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 6 && cleaned.length != 8) return null
        return try {
            val value = cleaned.toLong(16)
            if (cleaned.length == 6) Color(0xFF000000 or value) else Color(value)
        } catch (_: NumberFormatException) {
            null
        }
    }
}

package com.thequartzite.turncoat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import org.jetbrains.compose.resources.Font
import com.thequartzite.turncoat.res.Res
import com.thequartzite.turncoat.res.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class Palette(
    val key: String, val name: String, val retro: Boolean,
    val bg: Color, val panel: Color, val field: Color, val text: Color, val bright: Color,
    val dim: Color, val faint: Color, val accent: Color, val ai: Color, val bad: Color,
    val style: String = "", val light: Boolean = false, val goose: Color? = null,
    val beak: Color = Color(0xFFFFB33D), val outfit: String = "", val gradient: List<Color>? = null,
) {
    /** Square corners: the retro, Soviet, Metro and Vaporwave looks. */
    val square: Boolean get() = retro || style in setOf("soviet", "metro", "vapor")
    val gooseColor: Color get() = goose ?: if (key == "light") Color(0xFF2A2926) else text
    /** Background: a gradient for Aero and Vaporwave, flat otherwise. */
    val bgBrush: Brush get() = gradient?.let { Brush.verticalGradient(it) } ?: androidx.compose.ui.graphics.SolidColor(bg)

    fun heading(t: String): String = when {
        retro -> "> ${t.uppercase()}"
        style == "soviet" -> "★ ${t.uppercase()}"
        style == "vapor" -> fullwidth(t.uppercase())
        style == "metro" -> t.lowercase()
        else -> t
    }
    fun group(t: String): String = when {
        retro -> "[ ${t.uppercase()} ]"
        style == "soviet" -> "★ ${t.uppercase()}"
        style == "vapor" -> "✧ ${t.lowercase()} ✧"
        style == "metro" -> t.lowercase()
        else -> t
    }
    fun tab(t: String): String = when {
        retro || style == "soviet" || style == "vapor" -> t.uppercase()
        style == "metro" -> t.lowercase()
        else -> t
    }
}

fun fullwidth(t: String) = buildString { t.forEach { ch -> append(if (ch in '!'..'~') (ch.code + 0xFEE0).toChar() else if (ch == ' ') '\u3000' else ch) } }

private fun c(hex: Long) = Color(0xFF000000 or hex)

val PALETTES = listOf(
    Palette("green", "Phosphor green (retro)", true, c(0x020904), c(0x06120a), c(0x010603), c(0x5dff8f),
        c(0xc8ffd9), c(0x2d8f52), c(0x12402a), c(0x5dff8f), c(0xc8ffd9), c(0xff6f6f)),
    Palette("amber", "Amber (retro)", true, c(0x0a0500), c(0x140b02), c(0x060300), c(0xffb33d),
        c(0xffe2ad), c(0xa1661a), c(0x432a08), c(0xffb33d), c(0xffe2ad), c(0xff6f6f)),
    Palette("modern", "Modern dark", false, c(0x191a20), c(0x262833), c(0x1e1f26), c(0xe6e6ef),
        c(0xffffff), c(0x8a8ca0), c(0x3a3c4a), c(0x7a5cff), c(0xc9a7ff), c(0xff8a8a)),
    Palette("light", "Light", false, c(0xefeff3), c(0xffffff), c(0xffffff), c(0x1d1d24),
        c(0x000000), c(0x6b6d7d), c(0xd0d0da), c(0x5b3fd6), c(0x5b2a9a), c(0xc62828)),
    Palette("aero", "Frutiger Aero", false, c(0xcfeeff), c(0xf3fbff), c(0xffffff), c(0x0d3b5e),
        c(0x000000), c(0x4d7895), c(0xa8d4ee), c(0x1c97e6), c(0x24803a), c(0xd0312d),
        style = "aero", light = true, goose = c(0x2b86cf), beak = c(0xffa726), outfit = "leaf",
        gradient = listOf(c(0x9fdcff), c(0xdff4ff), c(0xc8f0c8))),
    Palette("aero_dark", "Frutiger Aero (dark)", false, c(0x04182c), c(0x0b2a45), c(0x061a2f), c(0xdcf2ff),
        c(0xffffff), c(0x7fb4d8), c(0x1d4a6f), c(0x38b6ff), c(0x86f27a), c(0xff6b6b),
        style = "aero", goose = c(0x8fd8ff), beak = c(0xffa726), outfit = "leaf",
        gradient = listOf(c(0x021022), c(0x06325a), c(0x0a4a5e), c(0x0d5b3c))),
    Palette("metro", "Frutiger Metro", false, c(0x111111), c(0x1d1d1d), c(0x262626), c(0xffffff),
        c(0xffffff), c(0x9a9a9a), c(0x3a3a3a), c(0xe3008c), c(0x00b7ff), c(0xff5c5c),
        style = "metro", goose = c(0xffffff), beak = c(0xff8c00), outfit = "headphones"),
    Palette("soviet", "Soviet", false, c(0xece0c4), c(0xf5ebd3), c(0xfbf5e6), c(0x1c1410),
        c(0x000000), c(0x755a44), c(0xcbb48d), c(0xc4161c), c(0xa01010), c(0xc4161c),
        style = "soviet", light = true, goose = c(0x1c1410), beak = c(0xe0a526), outfit = "ushanka"),
    Palette("vapor", "Vaporwave", false, c(0x1b0b33), c(0x2a1150), c(0x13072a), c(0xff8ad8),
        c(0xfffb96), c(0xb967ff), c(0x4d2b80), c(0x01cdfe), c(0x05ffa1), c(0xff5c7a),
        style = "vapor", goose = c(0xff71ce), beak = c(0xfffb96), outfit = "shades",
        gradient = listOf(c(0x1b0b33), c(0x3a0d5c), c(0x7a1f6e))),
)

fun palette(key: String) = PALETTES.firstOrNull { it.key == key } ?: PALETTES[0]

val LocalPalette = staticCompositionLocalOf { PALETTES[0] }

/** Bundled fonts, loaded through Compose resources (same files on Android and iPad). */
val Vt323: FontFamily @Composable get() = FontFamily(Font(Res.font.vt323))
val PlexMono: FontFamily @Composable get() = FontFamily(Font(Res.font.plex_mono), Font(Res.font.plex_mono_bold, FontWeight.Bold))

/** Display font: VT323 on retro themes, the system font otherwise. */
@Composable fun displayFont(): FontFamily = if (LocalPalette.current.retro) Vt323 else FontFamily.Default
@Composable fun bodyFont(): FontFamily = if (LocalPalette.current.retro) PlexMono else FontFamily.Default

@Composable
fun GeraetTheme(p: Palette, content: @Composable () -> Unit) {
    val scheme = if (p.key == "light" || p.light) lightColorScheme(
        primary = p.accent, onPrimary = Color.White, background = p.bg, onBackground = p.text,
        surface = p.panel, onSurface = p.text, surfaceVariant = p.field, onSurfaceVariant = p.dim,
        outline = p.dim, outlineVariant = p.faint, error = p.bad, secondary = p.accent,
        surfaceContainer = p.panel, surfaceContainerHigh = p.panel, surfaceContainerHighest = p.field,
    ) else darkColorScheme(
        primary = if (p.retro) p.text else p.accent, onPrimary = if (p.retro) p.bg else Color.White,
        background = p.bg, onBackground = p.text, surface = p.panel, onSurface = p.text,
        surfaceVariant = p.field, onSurfaceVariant = p.dim, outline = p.dim, outlineVariant = p.faint,
        error = p.bad, secondary = if (p.retro) p.text else p.accent, onSecondary = p.bg,
        secondaryContainer = p.faint, onSecondaryContainer = p.text,
        surfaceContainer = p.panel, surfaceContainerHigh = p.panel, surfaceContainerHighest = p.field,
        surfaceContainerLow = p.bg, surfaceContainerLowest = p.bg,
    )
    val vt = p.retro || p.style == "vapor"
    val body = if (vt) PlexMono else FontFamily.Default
    val disp = if (vt) Vt323 else FontFamily.Default
    val titleWeight = when (p.style) { "soviet" -> FontWeight.Black; "metro" -> FontWeight.Light; else -> null }
    val t = Typography()
    val typo = Typography(
        displayLarge = t.displayLarge.copy(fontFamily = disp), displayMedium = t.displayMedium.copy(fontFamily = disp),
        displaySmall = t.displaySmall.copy(fontFamily = disp), headlineLarge = t.headlineLarge.copy(fontFamily = disp),
        headlineMedium = t.headlineMedium.copy(fontFamily = disp), headlineSmall = t.headlineSmall.copy(fontFamily = disp),
        titleLarge = t.titleLarge.copy(fontWeight = titleWeight, fontFamily = disp, fontSize = if (vt) 26.sp else t.titleLarge.fontSize),
        titleMedium = t.titleMedium.copy(fontWeight = titleWeight, fontFamily = disp, fontSize = if (vt) 21.sp else t.titleMedium.fontSize),
        titleSmall = t.titleSmall.copy(fontWeight = titleWeight, fontFamily = disp, fontSize = if (vt) 19.sp else t.titleSmall.fontSize),
        labelLarge = t.labelLarge.copy(fontWeight = if (p.style == "soviet") FontWeight.Black else null, fontFamily = disp, fontSize = if (vt) 20.sp else t.labelLarge.fontSize),
        labelMedium = t.labelMedium.copy(fontFamily = body), labelSmall = t.labelSmall.copy(fontFamily = body),
        bodyLarge = t.bodyLarge.copy(fontFamily = body, fontSize = if (p.retro) 15.sp else t.bodyLarge.fontSize),
        bodyMedium = t.bodyMedium.copy(fontFamily = body, fontSize = if (p.retro) 13.sp else t.bodyMedium.fontSize),
        bodySmall = t.bodySmall.copy(fontFamily = body),
    )
    val shapes = if (p.square) androidx.compose.material3.Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(0),
        small = androidx.compose.foundation.shape.RoundedCornerShape(0),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(0),
        large = androidx.compose.foundation.shape.RoundedCornerShape(0),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(0),
    ) else androidx.compose.material3.Shapes()
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = typo, shapes = shapes, content = content)
    }
}

/** Faint CRT scanlines and a vignette over everything (retro themes only). */
fun Modifier.scanlines(enabled: Boolean): Modifier = if (!enabled) this else drawWithContent {
    drawContent()
    val line = Color.Black.copy(alpha = 0.27f)
    var y = 2f
    while (y < size.height) {
        drawRect(line, topLeft = Offset(0f, y), size = Size(size.width, 1f))
        y += 3f
    }
    drawRect(
        Brush.radialGradient(
            0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
            center = Offset(size.width / 2, size.height / 2), radius = maxOf(size.width, size.height) * 0.75f,
        )
    )
}

@Composable fun retroLabel(): TextStyle =
    MaterialTheme.typography.titleSmall.copy(color = LocalPalette.current.text)

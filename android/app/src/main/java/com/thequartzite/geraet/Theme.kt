package com.thequartzite.geraet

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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class Palette(
    val key: String, val name: String, val retro: Boolean,
    val bg: Color, val panel: Color, val field: Color, val text: Color, val bright: Color,
    val dim: Color, val faint: Color, val accent: Color, val ai: Color, val bad: Color,
)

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
)

fun palette(key: String) = PALETTES.firstOrNull { it.key == key } ?: PALETTES[0]

val LocalPalette = staticCompositionLocalOf { PALETTES[0] }

val Vt323 = FontFamily(Font(R.font.vt323))
val PlexMono = FontFamily(Font(R.font.plex_mono), Font(R.font.plex_mono_bold, FontWeight.Bold))

/** Display font: VT323 on retro themes, the system font otherwise. */
@Composable fun displayFont(): FontFamily = if (LocalPalette.current.retro) Vt323 else FontFamily.Default
@Composable fun bodyFont(): FontFamily = if (LocalPalette.current.retro) PlexMono else FontFamily.Default

@Composable
fun GeraetTheme(p: Palette, content: @Composable () -> Unit) {
    val scheme = if (p.key == "light") lightColorScheme(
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
    val body = if (p.retro) PlexMono else FontFamily.Default
    val disp = if (p.retro) Vt323 else FontFamily.Default
    val t = Typography()
    val typo = Typography(
        displayLarge = t.displayLarge.copy(fontFamily = disp), displayMedium = t.displayMedium.copy(fontFamily = disp),
        displaySmall = t.displaySmall.copy(fontFamily = disp), headlineLarge = t.headlineLarge.copy(fontFamily = disp),
        headlineMedium = t.headlineMedium.copy(fontFamily = disp), headlineSmall = t.headlineSmall.copy(fontFamily = disp),
        titleLarge = t.titleLarge.copy(fontFamily = disp, fontSize = if (p.retro) 26.sp else t.titleLarge.fontSize),
        titleMedium = t.titleMedium.copy(fontFamily = disp, fontSize = if (p.retro) 21.sp else t.titleMedium.fontSize),
        titleSmall = t.titleSmall.copy(fontFamily = disp, fontSize = if (p.retro) 19.sp else t.titleSmall.fontSize),
        labelLarge = t.labelLarge.copy(fontFamily = disp, fontSize = if (p.retro) 20.sp else t.labelLarge.fontSize),
        labelMedium = t.labelMedium.copy(fontFamily = body), labelSmall = t.labelSmall.copy(fontFamily = body),
        bodyLarge = t.bodyLarge.copy(fontFamily = body, fontSize = if (p.retro) 15.sp else t.bodyLarge.fontSize),
        bodyMedium = t.bodyMedium.copy(fontFamily = body, fontSize = if (p.retro) 13.sp else t.bodyMedium.fontSize),
        bodySmall = t.bodySmall.copy(fontFamily = body),
    )
    val shapes = if (p.retro) androidx.compose.material3.Shapes(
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

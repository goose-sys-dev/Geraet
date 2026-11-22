package com.thequartzite.geraet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Same shapes as the desktop logo sheet (unit_svg / goose_svg in geraet.py). */
object BrandColors {
    val phosphor = Color(0xFF5DFF8F)
    val amber = Color(0xFFFFB33D)
    val body = Color(0xFFEBE7DF)
    val screen = Color(0xFF06120A)
    val grille = Color(0xFF2A2926)
}

private fun svgPath(d: String): Path = PathParser().parsePathString(d).toPath()

/** Draws the Gerät unit into a 100×100 box scaled to the canvas. */
fun DrawScope.drawUnit(small: Boolean, phosphor: Color = BrandColors.phosphor, body: Color = BrandColors.body,
                       screen: Color = BrandColors.screen, grille: Color = BrandColors.grille, amber: Color = BrandColors.amber) {
    val k = size.minDimension / 100f
    scale(k, k, pivot = Offset.Zero) {
        drawRoundRect(body, Offset(0f, 0f), Size(100f, 100f), CornerRadius(20f, 20f))
        drawCircle(phosphor, 5.5f, Offset(30f, 16f))
        drawCircle(amber, 5.5f, Offset(44f, 16f))
        val (x, y, s) = if (small) Triple(26f, 46f, 1.4f) else Triple(22f, 48f, 1f)
        drawRoundRect(screen, Offset(14f, 28f), Size(if (small) 72f else 46f, 56f), CornerRadius(7f, 7f))
        val chevron = Path().apply { moveTo(x, y); lineTo(x + 8 * s, y + 7 * s); lineTo(x, y + 14 * s) }
        drawPath(chevron, phosphor, style = Stroke(width = 4 * s, cap = StrokeCap.Square))
        drawRect(phosphor, Offset(x + 12 * s, y + 10 * s), Size(12 * s, 5 * s))
        if (!small) {
            for (gy in listOf(34f, 45.5f, 57f, 68.5f, 80f)) for (gx in listOf(70f, 79f, 88f))
                drawCircle(grille, 2.9f, Offset(gx, gy))
        }
    }
}

@Composable
fun UnitLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawUnit(small = size < 40.dp) }
}

enum class GooseState { IDLE, WORK, ERROR, DONE }

private val P_TAIL = svgPath("M30 80 L14 70 L26 92 Z")
private val P_WING_UP = svgPath("M48 72 L38 44 L62 66 Z")
private val P_WING_LINE = svgPath("M40 82 Q58 70 78 82")
private val P_NECK_WORK = svgPath("M80 74 C90 64 94 60 96 66")
private val P_BEAK_WORK = svgPath("M104 76 L110 88 L100 80 Z")
private val P_NECK = svgPath("M80 74 C86 58 82 46 84 36")
private val P_BEAK = svgPath("M94 24 L110 28 L94 32 Z")
private val P_RUFFLE = svgPath("M66 10 L70 22 M74 8 L74 20 M82 8 L78 20")

/** Draws GOOSE.SYS into a 120×120 box scaled to the canvas. */
fun DrawScope.drawGoose(state: GooseState, color: Color, bg: Color, beak: Color = BrandColors.amber) {
    val k = size.minDimension / 120f
    scale(k, k, pivot = Offset.Zero) {
        drawPath(P_TAIL, color)
        drawOval(color, Offset(24f, 65f), Size(68f, 38f))
        if (state == GooseState.DONE) drawPath(P_WING_UP, color)
        else drawPath(P_WING_LINE, bg, style = Stroke(3f, cap = StrokeCap.Round))
        drawLine(beak, Offset(50f, 102f), Offset(50f, 113f), 3.5f)
        drawLine(beak, Offset(66f, 102f), Offset(66f, 113f), 3.5f)
        drawLine(beak, Offset(50f, 113f), Offset(57f, 113f), 3.5f, cap = StrokeCap.Round)
        drawLine(beak, Offset(66f, 113f), Offset(73f, 113f), 3.5f, cap = StrokeCap.Round)
        if (state == GooseState.WORK) {
            drawPath(P_NECK_WORK, color, style = Stroke(10f, cap = StrokeCap.Round))
            drawOval(color, Offset(90f, 64.5f), Size(18f, 15f))
            drawPath(P_BEAK_WORK, beak)
            drawRect(bg, Offset(99f, 68f), Size(3f, 3f))
            drawRoundRect(color, Offset(88f, 94f), Size(26f, 18f), CornerRadius(3f, 3f), style = Stroke(2.5f))
            drawRect(color, Offset(93f, 104f), Size(8f, 3f))
        } else {
            drawPath(P_NECK, color, style = Stroke(10f, cap = StrokeCap.Round))
            drawOval(color, Offset(76f, 19.5f), Size(20f, 17f))
            drawPath(P_BEAK, beak)
            if (state == GooseState.ERROR) {
                drawLine(bg, Offset(85f, 23f), Offset(90f, 28f), 2f)
                drawLine(bg, Offset(90f, 23f), Offset(85f, 28f), 2f)
                drawPath(P_RUFFLE, color, style = Stroke(2.5f, cap = StrokeCap.Round))
            } else {
                drawRect(bg, Offset(86f, 24f), Size(3.5f, 3.5f))
            }
        }
    }
}

/** The goose in the current theme's colours (white goose on Modern dark, dark goose on Light). */
@Composable
fun Goose(state: GooseState, size: Dp, bg: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val color = if (p.key == "light") Color(0xFF2A2926) else p.text
    Canvas(modifier.size(size)) { drawGoose(state, color, bg) }
}

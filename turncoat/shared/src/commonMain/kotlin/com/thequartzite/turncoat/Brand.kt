package com.thequartzite.turncoat

import androidx.compose.ui.draw.clip
import com.thequartzite.turncoat.res.Res
import com.thequartzite.turncoat.res.icon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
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
    androidx.compose.foundation.Image(org.jetbrains.compose.resources.painterResource(Res.drawable.icon),
        "Turncoat", modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(size / 5)))
}

enum class GooseState { IDLE, WORK, ERROR, DONE, PECK }

private val P_TAIL = svgPath("M30 80 L14 70 L26 92 Z")
private val P_WING_UP = svgPath("M48 72 L38 44 L62 66 Z")
private val P_WING_LINE = svgPath("M40 82 Q58 70 78 82")
private val P_RUFFLE = svgPath("M66 10 L70 22 M74 8 L74 20 M82 8 L78 20")
private val P_BREAD = svgPath("M92 117 L92 108 Q90 102 96 101 Q102 99 108 101 Q114 102 112 108 L112 117 Z")
private val P_CRUMB = svgPath("M95 115 L95 108 Q94 104 98 104 Q102 103 106 104 Q110 105 109 108 L109 115 Z")

/** Head (centre x, y, rx, ry), neck and beak for each pose — same shapes as the desktop app. */
private class Pose(val cx: Float, val cy: Float, val rx: Float, val ry: Float, neck: String, beak: String) {
    val neck = svgPath(neck); val beak = svgPath(beak)
}
private val POSES = mapOf(
    "up" to Pose(86f, 28f, 10f, 8.5f, "M80 74 C86 58 82 46 84 36", "M94 24 L110 28 L94 32 Z"),
    "work" to Pose(99f, 72f, 9f, 7.5f, "M80 74 C90 64 94 60 96 66", "M104 76 L110 88 L100 80 Z"),
    "peck0" to Pose(99f, 96f, 9f, 7.5f, "M80 74 C92 76 96 86 97 92", "M104 99 L107 110 L100 103 Z"),
    "peck1" to Pose(97f, 82f, 9f, 7.5f, "M80 74 C90 68 94 72 95 80", "M103 83 L113 89 L102 88 Z"),
)

private fun starPath(cx: Float, cy: Float, r: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = kotlin.math.PI / 2 + i * kotlin.math.PI / 5
        val rr = if (i % 2 == 0) r else r * 0.42f
        val x = cx + rr * kotlin.math.cos(a).toFloat(); val y = cy - rr * kotlin.math.sin(a).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.drawOutfit(outfit: String, cx: Float, cy: Float, ry: Float) {
    when (outfit) {
        "ushanka" -> {
            drawRoundRect(Color(0xFF6B4A2B), Offset(cx - 12, cy - 17), Size(22f, 11f), CornerRadius(4f, 4f))
            drawRoundRect(Color(0xFF6B4A2B), Offset(cx - 13, cy - 8), Size(6f, 12f), CornerRadius(2f, 2f))
            drawRoundRect(Color(0xFF8D6A45), Offset(cx - 13, cy - 9), Size(24f, 4.5f), CornerRadius(2f, 2f))
            drawPath(starPath(cx - 1, cy - 12, 4.2f), Color(0xFFD8261D))
        }
        "shades" -> {
            drawLine(Color(0xFF14072A), Offset(cx - 9, cy - 5), Offset(cx - 2, cy - 5), 2f)
            drawRect(Color(0xFF14072A), Offset(cx - 3, cy - 7), Size(13f, 5f))
            drawRect(Color(0xFF01CDFE), Offset(cx - 1, cy - 6), Size(3f, 2f))
            drawRect(Color(0xFF01CDFE), Offset(cx + 5, cy - 6), Size(3f, 2f))
        }
        "headphones" -> {
            drawArc(Color(0xFF1D1D1D), 200f, 130f, false, Offset(cx - 9, cy - 10), Size(18f, 19f), style = Stroke(3f))
            drawRect(Color(0xFFE3008C), Offset(cx - 11, cy - 4), Size(7f, 9f))
        }
        "leaf" -> {
            val top = cy - ry + 1
            drawPath(Path().apply { moveTo(cx - 1, top); quadraticTo(cx + 1, top - 14, cx + 11, top - 13); quadraticTo(cx + 8, top - 4, cx - 1, top); close() }, Color(0xFF53C43F))
            val bubble = Color(0xFFBFE9FF).copy(alpha = 0.55f)
            drawCircle(bubble, 6f, Offset(22f, 50f)); drawCircle(Color.White, 6f, Offset(22f, 50f), style = Stroke(1.2f))
            drawCircle(Color.White, 1.6f, Offset(20f, 48f))
            drawCircle(bubble, 3.5f, Offset(35f, 38f)); drawCircle(Color.White, 3.5f, Offset(35f, 38f), style = Stroke(1f))
        }
    }
}

/** Draws GOOSE.SYS into a 120×120 box scaled to the canvas. PECK pecks at a slice of bread (frame 0/1). */
fun DrawScope.drawGoose(state: GooseState, color: Color, bg: Color, beak: Color = BrandColors.amber,
                        outfit: String = "", frame: Int = 0, crust: Color = Color(0xFFC98A3D), crumb: Color = Color(0xFFF3D79E)) {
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
        val pose = POSES[when (state) { GooseState.WORK -> "work"; GooseState.PECK -> "peck${frame % 2}"; else -> "up" }]!!
        if (state == GooseState.PECK) {
            drawPath(P_BREAD, crust); drawPath(P_CRUMB, crumb)
            if (frame % 2 == 1) { drawRect(crust, Offset(113f, 98f), Size(2.5f, 2.5f)); drawRect(crumb, Offset(104f, 95f), Size(2f, 2f)) }
        }
        drawPath(pose.neck, color, style = Stroke(if (state == GooseState.IDLE || state == GooseState.ERROR || state == GooseState.DONE) 10f else 9.5f, cap = StrokeCap.Round))
        drawOval(color, Offset(pose.cx - pose.rx, pose.cy - pose.ry), Size(pose.rx * 2, pose.ry * 2))
        drawPath(pose.beak, beak)
        when (state) {
            GooseState.WORK -> {
                drawRect(bg, Offset(99f, 68f), Size(3f, 3f))
                drawRoundRect(color, Offset(88f, 94f), Size(26f, 18f), CornerRadius(3f, 3f), style = Stroke(2.5f))
                if (frame % 2 == 0) drawRect(color, Offset(93f, 104f), Size(8f, 3f))
                else { drawRect(color, Offset(93f, 99f), Size(14f, 2.5f)); drawRect(color, Offset(93f, 104f), Size(5f, 3f)) }
            }
            GooseState.ERROR -> {
                drawLine(bg, Offset(85f, 23f), Offset(90f, 28f), 2f)
                drawLine(bg, Offset(90f, 23f), Offset(85f, 28f), 2f)
                drawPath(P_RUFFLE, color, style = Stroke(2.5f, cap = StrokeCap.Round))
            }
            GooseState.PECK -> drawRect(bg, Offset(pose.cx, pose.cy - 4), Size(3f, 3f))
            else -> drawRect(bg, Offset(86f, 24f), Size(3.5f, 3.5f))
        }
        drawOutfit(outfit, pose.cx, pose.cy, pose.ry)
    }
}

/** The goose in the current theme's colours and outfit; WORK and PECK animate. */
@Composable
fun Goose(state: GooseState, size: Dp, bg: Color, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var frame by remember { mutableIntStateOf(0) }
    if (state == GooseState.WORK || state == GooseState.PECK) {
        LaunchedEffect(state) { while (true) { delay(if (state == GooseState.PECK) 320 else 380); frame++ } }
    }
    val crust = if (p.retro) p.beak else Color(0xFFC98A3D)
    val crumb = if (p.retro) p.dim else Color(0xFFF3D79E)
    Canvas(modifier.size(size)) { drawGoose(state, p.gooseColor, bg, p.beak, p.outfit, frame, crust, crumb) }
}

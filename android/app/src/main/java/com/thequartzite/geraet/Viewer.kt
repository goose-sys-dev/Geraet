package com.thequartzite.geraet

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.random.Random

/**
 * Shows an image fitted to the box. zoomable=true: pinch to zoom, drag to pan, double-tap
 * toggles 1× / 2.5×. staticKey: change it to play a burst of CRT static.
 */
@Composable
fun ImageViewer(
    bitmap: ImageBitmap?, modifier: Modifier = Modifier, zoomable: Boolean = true, staticKey: Any? = null,
    playStatic: Boolean = false, onTap: (() -> Unit)? = null, empty: @Composable BoxScope.() -> Unit = {},
) {
    val p = LocalPalette.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(bitmap?.width, bitmap?.height) { if (bitmap == null) { scale = 1f; offset = Offset.Zero } }
    var gestures = Modifier.pointerInput(zoomable, onTap) {
        detectTapGestures(
            onTap = { onTap?.invoke() },
            onDoubleTap = { tap ->
                if (!zoomable) return@detectTapGestures
                if (scale > 1.01f) { scale = 1f; offset = Offset.Zero }
                else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f }
            },
        )
    }
    if (zoomable) gestures = gestures.pointerInput(Unit) {
        detectTransformGestures { centroid, pan, zoom, _ ->
            val newScale = (scale * zoom).coerceIn(1f, 12f)
            offset = if (newScale <= 1.001f) Offset.Zero
                     else (offset + pan) * 1f + (centroid - Offset(size.width / 2f, size.height / 2f)) * (1 - zoom)
            scale = newScale
        }
    }
    Box(modifier.background(p.field).then(gestures), contentAlignment = Alignment.Center) {
        if (bitmap == null) empty()
        else Image(
            bitmap, null, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
            },
            contentScale = ContentScale.Fit,
            filterQuality = if (scale >= 2f) FilterQuality.None else FilterQuality.High,
        )
        CrtStatic(staticKey, playStatic, Modifier.fillMaxSize())
    }
}

/** A burst of analogue static: snow, a rolling dark band, tearing lines and a flash. */
@Composable
fun CrtStatic(key: Any?, enabled: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val t = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        if (first) { first = false; return@LaunchedEffect }
        if (!enabled) return@LaunchedEffect
        t.snapTo(0f)
        t.animateTo(1f, tween(360, easing = LinearEasing))
    }
    if (t.value >= 1f) return
    val tint = if (p.retro) p.bright else Color.White
    val noise = remember { arrayOfNulls<Bitmap>(1) }
    Canvas(modifier) {
        val tv = t.value
        val strength = if (tv < 0.28f) 1f else Math.pow((1 - (tv - 0.28f) / 0.72f).toDouble(), 1.6).toFloat()
        val nw = maxOf(1, (size.width / 9).toInt()); val nh = maxOf(1, (size.height / 9).toInt())
        var bmp = noise[0]
        if (bmp == null || bmp.width != nw || bmp.height != nh) { bmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888); noise[0] = bmp }
        val px = IntArray(nw * nh)
        val r = (tint.red * 255).toInt(); val g = (tint.green * 255).toInt(); val b = (tint.blue * 255).toInt()
        for (i in px.indices) { val v = Random.nextInt(256); px[i] = (0xFF shl 24) or ((r * v / 255) shl 16) or ((g * v / 255) shl 8) or (b * v / 255) }
        bmp!!.setPixels(px, 0, nw, 0, 0, nw, nh)
        drawImage(bmp.asImageBitmap(), IntOffset.Zero, IntSize(nw, nh), IntOffset.Zero,
            IntSize(size.width.toInt(), size.height.toInt()), alpha = 0.92f * strength, filterQuality = FilterQuality.None)
        val bandH = size.height / 5
        val y = (((tv * 1.7f) % 1f) * (size.height + bandH)) - bandH
        drawRect(Color.Black.copy(alpha = 0.43f * strength), Offset(0f, y), Size(size.width, bandH))
        repeat(4) {
            drawRect(tint.copy(alpha = Random.nextInt(60, 170) / 255f * strength),
                Offset(-Random.nextInt(0, 40).toFloat(), Random.nextFloat() * size.height),
                Size(size.width + 40, Random.nextInt(1, 5) * density))
        }
        if (tv < 0.1f) drawRect(tint.copy(alpha = 0.55f * (1 - tv / 0.1f)))
    }
}

/** Full-screen zoomable view (phones). Tap outside / back to close. */
@Composable
fun FullscreenViewer(bitmap: ImageBitmap, caption: String, onClose: () -> Unit) {
    val p = LocalPalette.current
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            ImageViewer(bitmap, Modifier.fillMaxSize(), zoomable = true)
            Column(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Dim(caption, Modifier.padding(bottom = 8.dp))
                GhostButton("Close", onClose)
            }
        }
    }
}

@Composable
fun EmptyViewer(text: String, goose: GooseState = GooseState.IDLE) {
    val p = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
        Goose(goose, 110.dp, p.field)
        Gap(12)
        androidx.compose.material3.Text(if (p.retro) text.uppercase() + "\n\n> _" else text,
            style = androidx.compose.material3.MaterialTheme.typography.titleSmall, color = p.dim, textAlign = TextAlign.Center)
    }
}

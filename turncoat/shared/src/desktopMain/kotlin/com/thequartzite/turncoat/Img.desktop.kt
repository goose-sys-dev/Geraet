package com.thequartzite.turncoat

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/** Image work with Skia (what Compose draws with on the desktop too). */
actual object Img {
    private fun decode(b: ByteArray): Image? = try { Image.makeFromEncoded(b) } catch (_: Throwable) { null }
    private fun Image.png(): ByteArray = encodeToData(EncodedImageFormat.PNG)?.bytes ?: throw ApiError("Couldn't encode the PNG.")

    private fun render(w: Int, h: Int, bg: Int?, block: (org.jetbrains.skia.Canvas) -> Unit): Image {
        val s = try { Surface.makeRasterN32Premul(w, h) } catch (_: Throwable) { null }
            ?: throw ApiError("The image (${w}×$h) is too large for this device's memory.")
        s.canvas.clear(bg ?: 0)
        block(s.canvas)
        return s.makeImageSnapshot()
    }

    private fun scaled(src: Image, w: Int, h: Int): Image = render(w, h, null) {
        it.drawImageRect(src, Rect.makeWH(src.width.toFloat(), src.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()),
            SamplingMode.LINEAR, null, true)
    }

    actual fun bitmap(bytes: ByteArray): ImageBitmap? = decode(bytes)?.toComposeImageBitmap()

    actual fun size(bytes: ByteArray): Pair<Int, Int>? = decode(bytes)?.let { it.width to it.height }

    actual fun thumb(bytes: ByteArray, max: Int): ImageBitmap? {
        val src = decode(bytes) ?: return null
        val f = minOf(1f, max.toFloat() / maxOf(src.width, src.height))
        return (if (f < 1f) scaled(src, maxOf(1, (src.width * f).toInt()), maxOf(1, (src.height * f).toInt())) else src).toComposeImageBitmap()
    }

    actual fun coverPng(bytes: ByteArray, w: Int, h: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("The base image couldn't be read.")
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val sw = src.width * scale; val sh = src.height * scale
        return render(w, h, 0xFF000000.toInt()) {
            it.drawImageRect(src, Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                Rect.makeXYWH((w - sw) / 2, (h - sh) / 2, sw, sh), SamplingMode.LINEAR, null, true)
        }.png()
    }

    actual fun letterboxPng(bytes: ByteArray, cw: Int, ch: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("That file couldn't be read as an image.")
        val f = minOf(cw.toFloat() / src.width, ch.toFloat() / src.height)
        val sw = src.width * f; val sh = src.height * f
        return render(cw, ch, 0xFF000000.toInt()) {
            it.drawImageRect(src, Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                Rect.makeXYWH((cw - sw) / 2, (ch - sh) / 2, sw, sh), SamplingMode.LINEAR, null, true)
        }.png()
    }

    actual fun fitPng(bytes: ByteArray, max: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("That file couldn't be read as an image.")
        val f = minOf(1f, max.toFloat() / maxOf(src.width, src.height))
        return (if (f < 1f) scaled(src, (src.width * f).toInt(), (src.height * f).toInt()) else src).png()
    }

    actual fun stitch(sources: List<ByteArray>, vertical: Boolean, align: String, gap: Int, background: Int?, match: Boolean): Stitched {
        var imgs = sources.map { decode(it) ?: throw ApiError("One of the images couldn't be read.") }
        if (match) {
            imgs = if (vertical) { val t = imgs.minOf { it.width }; imgs.map { if (it.width == t) it else scaled(it, t, maxOf(1, it.height * t / it.width)) } }
                   else { val t = imgs.minOf { it.height }; imgs.map { if (it.height == t) it else scaled(it, maxOf(1, it.width * t / it.height), t) } }
        }
        val w = if (vertical) imgs.maxOf { it.width } else imgs.sumOf { it.width } + gap * (imgs.size - 1)
        val h = if (vertical) imgs.sumOf { it.height } + gap * (imgs.size - 1) else imgs.maxOf { it.height }
        if (w > Stitcher.MAX_DIM || h > Stitcher.MAX_DIM) throw ApiError("The stitched image would be ${w}×$h — the limit is ${Stitcher.MAX_DIM} px on a side. Remove some images or turn on Match sizes.")
        val copy = Paint().apply { blendMode = BlendMode.SRC }      // every pixel copied exactly
        val out = render(w, h, background) { c ->
            var pos = 0
            for (im in imgs) {
                if (vertical) {
                    val off = when (align) { "start" -> 0; "end" -> w - im.width; else -> (w - im.width) / 2 }
                    c.drawImage(im, off.toFloat(), pos.toFloat(), copy); pos += im.height + gap
                } else {
                    val off = when (align) { "start" -> 0; "end" -> h - im.height; else -> (h - im.height) / 2 }
                    c.drawImage(im, pos.toFloat(), off.toFloat(), copy); pos += im.width + gap
                }
            }
        }
        val f = 4096f / maxOf(w, h)
        val prev = if (f >= 1f) out else scaled(out, maxOf(1, (w * f).toInt()), maxOf(1, (h * f).toInt()))
        return Stitched(out.png(), prev.toComposeImageBitmap(), w, h)
    }
}

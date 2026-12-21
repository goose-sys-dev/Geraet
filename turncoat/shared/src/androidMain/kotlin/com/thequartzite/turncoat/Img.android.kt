package com.thequartzite.turncoat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

actual object Img {
    private fun decode(b: ByteArray, sample: Int = 1): Bitmap? = BitmapFactory.decodeByteArray(b, 0, b.size,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false; inSampleSize = sample })
    private fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    actual fun bitmap(bytes: ByteArray): ImageBitmap? = decode(bytes)?.asImageBitmap()

    actual fun size(bytes: ByteArray): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return if (o.outWidth > 0) o.outWidth to o.outHeight else null
    }

    actual fun thumb(bytes: ByteArray, max: Int): ImageBitmap? {
        val (w, h) = size(bytes) ?: return null
        return decode(bytes, maxOf(1, maxOf(w, h) / max))?.asImageBitmap()
    }

    actual fun coverPng(bytes: ByteArray, w: Int, h: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("The base image couldn't be read.")
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val sw = maxOf(w, (src.width * scale).toInt()); val sh = maxOf(h, (src.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(src, sw, sh, true)
        val cropped = Bitmap.createBitmap(scaled, (sw - w) / 2, (sh - h) / 2, w, h)
        val rgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(rgb).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(cropped, 0f, 0f, null) }
        return png(rgb)
    }

    actual fun letterboxPng(bytes: ByteArray, cw: Int, ch: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("That file couldn't be read as an image.")
        val f = minOf(cw.toFloat() / src.width, ch.toFloat() / src.height)
        val sw = maxOf(1, (src.width * f).toInt()); val sh = maxOf(1, (src.height * f).toInt())
        val canvas = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt()) }
        Canvas(canvas).drawBitmap(Bitmap.createScaledBitmap(src, sw, sh, true), ((cw - sw) / 2).toFloat(), ((ch - sh) / 2).toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.setHasAlpha(false)
        return png(canvas)
    }

    actual fun fitPng(bytes: ByteArray, max: Int): ByteArray {
        val src = decode(bytes) ?: throw ApiError("That file couldn't be read as an image.")
        val f = minOf(1f, max.toFloat() / maxOf(src.width, src.height))
        return png(if (f < 1f) Bitmap.createScaledBitmap(src, (src.width * f).toInt(), (src.height * f).toInt(), true) else src)
    }

    actual fun stitch(sources: List<ByteArray>, vertical: Boolean, align: String, gap: Int, background: Int?, match: Boolean): Stitched {
        var imgs = sources.map { decode(it) ?: throw ApiError("One of the images couldn't be read.") }
        if (match) {
            if (vertical) { val t = imgs.minOf { it.width }; imgs = imgs.map { if (it.width == t) it else Bitmap.createScaledBitmap(it, t, maxOf(1, it.height * t / it.width), true) } }
            else { val t = imgs.minOf { it.height }; imgs = imgs.map { if (it.height == t) it else Bitmap.createScaledBitmap(it, maxOf(1, it.width * t / it.height), t, true) } }
        }
        val w = if (vertical) imgs.maxOf { it.width } else imgs.sumOf { it.width } + gap * (imgs.size - 1)
        val h = if (vertical) imgs.sumOf { it.height } + gap * (imgs.size - 1) else imgs.maxOf { it.height }
        if (w > Stitcher.MAX_DIM || h > Stitcher.MAX_DIM) throw ApiError("The stitched image would be ${w}×$h — the limit is ${Stitcher.MAX_DIM} px on a side. Remove some images or turn on Match sizes.")
        val out = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (e: OutOfMemoryError) {
            throw ApiError("The stitched image (${w}×$h) is too large for this device's memory.")
        }
        out.eraseColor(background ?: 0)
        val c = Canvas(out)
        val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC); isFilterBitmap = false; isAntiAlias = false }
        var pos = 0
        for (im in imgs) {
            if (vertical) {
                val off = when (align) { "start" -> 0; "end" -> w - im.width; else -> (w - im.width) / 2 }
                c.drawBitmap(im, off.toFloat(), pos.toFloat(), paint); pos += im.height + gap
            } else {
                val off = when (align) { "start" -> 0; "end" -> h - im.height; else -> (h - im.height) / 2 }
                c.drawBitmap(im, pos.toFloat(), off.toFloat(), paint); pos += im.width + gap
            }
        }
        if (background != null) out.setHasAlpha(false)
        val bytes = png(out)
        // A smaller copy for the screen; drawing huge bitmaps directly crashes Android's renderer.
        val f = 4096f / maxOf(w, h)
        val prev = if (f >= 1f) out else Bitmap.createScaledBitmap(out, maxOf(1, (w * f).toInt()), maxOf(1, (h * f).toInt()), true)
        return Stitched(bytes, prev.asImageBitmap(), w, h)
    }
}

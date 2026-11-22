package com.thequartzite.geraet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StitchItem(val id: Int, val bytes: ByteArray, val name: String, val thumb: ImageBitmap?, val w: Int, val h: Int)

object Stitcher {
    const val MAX_DIM = 32767

    private fun decodeFull(b: ByteArray): Bitmap = BitmapFactory.decodeByteArray(b, 0, b.size,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false })
        ?: throw ApiError("One of the images couldn't be read.")

    /** Joins images edge to edge. Without [match] every source pixel is copied 1:1 (no resampling);
     *  smaller images are aligned and the leftover space is filled with [background] (null = transparent). */
    fun stitch(sources: List<ByteArray>, vertical: Boolean, align: String, gap: Int, background: Int?, match: Boolean): Bitmap {
        var imgs = sources.map { decodeFull(it) }
        if (match) {
            if (vertical) { val t = imgs.minOf { it.width }; imgs = imgs.map { if (it.width == t) it else Bitmap.createScaledBitmap(it, t, maxOf(1, it.height * t / it.width), true) } }
            else { val t = imgs.minOf { it.height }; imgs = imgs.map { if (it.height == t) it else Bitmap.createScaledBitmap(it, maxOf(1, it.width * t / it.height), t, true) } }
        }
        val w = if (vertical) imgs.maxOf { it.width } else imgs.sumOf { it.width } + gap * (imgs.size - 1)
        val h = if (vertical) imgs.sumOf { it.height } + gap * (imgs.size - 1) else imgs.maxOf { it.height }
        if (w > MAX_DIM || h > MAX_DIM) throw ApiError("The stitched image would be ${w}×$h — the limit is $MAX_DIM px on a side. Remove some images or turn on Match sizes.")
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
        return out
    }

    /** PNG is always lossless. */
    fun png(b: Bitmap, opaque: Boolean): ByteArray {
        if (opaque) b.setHasAlpha(false)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** A smaller copy for the screen; drawing huge bitmaps directly crashes Android's renderer. */
    fun preview(b: Bitmap, max: Int = 4096): Bitmap {
        val f = max.toFloat() / maxOf(b.width, b.height)
        return if (f >= 1f) b else Bitmap.createScaledBitmap(b, maxOf(1, (b.width * f).toInt()), maxOf(1, (b.height * f).toInt()), true)
    }
}

class StitchState(private val app: AppState) {
    val items = mutableStateListOf<StitchItem>()
    var vertical by mutableStateOf(app.prefs.bool("stitch_vertical", true))
    var align by mutableStateOf(app.prefs.str("stitch_align", "center"))
    var gap by mutableIntStateOf(app.prefs.int("stitch_gap", 0))
    var bg by mutableStateOf(app.prefs.str("stitch_bg", "transparent"))
    var custom by mutableStateOf(app.prefs.str("stitch_custom", "#000000"))
    var match by mutableStateOf(app.prefs.bool("stitch_match", false))
    var resultPng by mutableStateOf<ByteArray?>(null)
    var preview by mutableStateOf<ImageBitmap?>(null)
    var info by mutableStateOf("")
    var working by mutableStateOf(false)
    private var nextId = 1

    fun add(bytes: ByteArray, name: String) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) return app.flash("Skipped $name — not an image.")
        val thumbOpts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 192) }
        val thumb = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, thumbOpts)?.asImageBitmap()
        items += StitchItem(nextId++, bytes, name, thumb, o.outWidth, o.outHeight)
    }

    fun move(i: Int, d: Int) { val j = i + d; if (j in items.indices) { val t = items[i]; items[i] = items[j]; items[j] = t } }

    fun bgColor(): Int? = when (bg) {
        "black" -> 0xFF000000.toInt(); "white" -> 0xFFFFFFFF.toInt()
        "custom" -> try { android.graphics.Color.parseColor(custom.trim().let { if (it.startsWith("#")) it else "#$it" }) or 0xFF000000.toInt() } catch (_: Exception) { 0xFF000000.toInt() }
        else -> null
    }

    fun persist() {
        app.save("stitch_vertical", vertical); app.save("stitch_align", align); app.save("stitch_gap", gap)
        app.save("stitch_bg", bg); app.save("stitch_custom", custom); app.save("stitch_match", match)
    }

    suspend fun rebuild() {
        persist()
        if (items.isEmpty()) { resultPng = null; preview = null; info = ""; return }
        working = true
        val srcs = items.map { it.bytes }
        val bgc = bgColor()
        try {
            val (png, prev, dims) = withContext(Dispatchers.Default) {
                val out = Stitcher.stitch(srcs, vertical, align, gap, bgc, match)
                val png = Stitcher.png(out, opaque = bgc != null)
                Triple(png, Stitcher.preview(out).asImageBitmap(), "${out.width}×${out.height}")
            }
            resultPng = png; preview = prev
            info = "$dims px · ${items.size} image(s) · PNG %.1f MB".format(png.size / 1048576.0) + (if (match) "" else " · lossless, every pixel copied exactly")
        } catch (e: ApiError) { resultPng = null; preview = null; info = e.message ?: ""
        } catch (e: OutOfMemoryError) { resultPng = null; preview = null; info = "Not enough memory to stitch these images."
        } finally { working = false }
    }

    fun fileName() = "stitch_" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
}

@Composable
fun StitchScreen(app: AppState, wide: Boolean) {
    val s = app.stitch
    val p = LocalPalette.current
    val ctx = app.context
    var fullscreen by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) app.run("Couldn't open images", { uris.map { Storage.read(ctx, it) to (it.lastPathSegment ?: "image") } },
            onOk = { list -> list.forEach { (b, n) -> s.add(b, n) } })
    }
    val key = s.items.map { it.id }.joinToString() + "|${s.vertical}|${s.align}|${s.gap}|${s.bg}|${s.custom}|${s.match}"
    LaunchedEffect(key) { delay(150); s.rebuild() }
    s.preview?.let { if (fullscreen) FullscreenViewer(it, s.info) { fullscreen = false } }

    val list = @Composable {
        Heading("Images to stitch")
        if (s.items.isEmpty()) Dim("On the Images tab use More ▾ → Send to Stitch, or add pictures from your gallery.")
        s.items.forEachIndexed { i, it ->
            Row(Modifier.fillMaxWidth().border(1.dp, p.faint).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                it.thumb?.let { t -> Image(t, null, Modifier.size(52.dp), contentScale = ContentScale.Crop) }
                HGap(8)
                Dim("${i + 1}. ${it.w}×${it.h}\n${it.name}", Modifier.weight(1f))
                GhostButton("▲", { s.move(i, -1) }, enabled = i > 0)
                GhostButton("▼", { s.move(i, 1) }, enabled = i < s.items.lastIndex)
                GhostButton("×", { s.items.remove(it) })
            }
        }
        ButtonRow {
            GhostButton("Add from gallery…", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f))
            GhostButton("Clear", { s.items.clear() }, enabled = s.items.isNotEmpty())
        }
    }
    val options = @Composable {
        Section("Layout") {
            Chooser("Direction", listOf("Vertical ↓ (stacked)" to true, "Horizontal → (side by side)" to false), s.vertical, { s.vertical = it })
            Chooser("Align", if (s.vertical) listOf("Left" to "start", "Centre" to "center", "Right" to "end")
                else listOf("Top" to "start", "Middle" to "center", "Bottom" to "end"), s.align, { s.align = it })
            SliderRow("Gap (px)", s.gap.toFloat(), 0f..400f, { s.gap = it.toInt() }, decimals = 0)
            Chooser("Background", listOf("Transparent" to "transparent", "Black" to "black", "White" to "white", "Custom colour" to "custom"), s.bg, { s.bg = it })
            if (s.bg == "custom") Field(s.custom, { s.custom = it.take(9) }, label = "Colour (hex)", placeholder = "#1a1a1a")
            CheckRow("Match sizes (scales larger images down)", s.match) { s.match = it }
        }
    }
    val result = @Composable { mod: Modifier ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val prev = s.preview
            ImageViewer(prev, if (wide) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth()
                .aspectRatio(if (prev != null) (prev.width.toFloat() / prev.height).coerceIn(0.4f, 2.5f) else 1.3f),
                zoomable = wide, staticKey = 0, playStatic = false, onTap = { if (!wide && prev != null) fullscreen = true }) {
                EmptyViewer("Your stitched image will appear here.\nSend images from the Images tab or add them from your gallery.")
            }
            Dim(if (s.working) "Stitching…" else s.info)
            val png = s.resultPng
            ButtonRow {
                PrimaryButton("Save PNG", {
                    val b = png ?: return@PrimaryButton
                    app.run("Couldn't save", { Storage.saveImage(ctx, b, s.fileName()) }, onOk = { app.flash("Saved to Pictures/NovelAI.") })
                }, Modifier.weight(1f), enabled = png != null)
                GhostButton("Share", {
                    val b = png ?: return@GhostButton
                    app.run("Couldn't share", { Storage.saveImage(ctx, b, s.fileName()) }, onOk = { u -> if (u != null) Storage.share(ctx, u, "image/png") })
                }, enabled = png != null)
                GhostButton("To PC", {
                    val b = png ?: return@GhostButton
                    app.run("Couldn't send", { Storage.saveImage(ctx, b, s.fileName()) }, onOk = { u ->
                        if (u != null && !Storage.sendToPc(ctx, listOf(u))) app.flash("KDE Connect isn't installed — pick another way to send it.") })
                }, enabled = png != null)
                GhostButton("DeviantArt…", { png?.let { app.daUpload = DaUploadRequest(it, s.fileName() + ".png", "novelai, aiart") } }, enabled = png != null)
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list(); options()
            }
            result(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            result(Modifier.fillMaxWidth()); list(); options()
        }
    }
}

package com.thequartzite.geraet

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class StitchItem(val id: Int, val bytes: ByteArray, val name: String, val thumb: ImageBitmap?, val w: Int, val h: Int)

object Stitcher {
    const val MAX_DIM = 32767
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
        val (w, h) = Img.size(bytes) ?: return app.flash("Skipped $name — not an image.")
        items += StitchItem(nextId++, bytes, name, Img.thumb(bytes, 192), w, h)
    }

    fun move(i: Int, d: Int) { val j = i + d; if (j in items.indices) { val t = items[i]; items[i] = items[j]; items[j] = t } }

    fun bgColor(): Int? = when (bg) {
        "black" -> 0xFF000000.toInt(); "white" -> 0xFFFFFFFF.toInt()
        "custom" -> parseHexColor(custom) ?: 0xFF000000.toInt()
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
            val st = withContext(IO) { Img.stitch(srcs, vertical, align, gap, bgc, match) }
            resultPng = st.png; preview = st.preview
            info = "${st.width}×${st.height} px · ${items.size} image(s) · PNG ${fmt(st.png.size / 1048576.0, 1)} MB" +
                (if (match) "" else " · lossless, every pixel copied exactly")
        } catch (e: ApiError) { resultPng = null; preview = null; info = e.message ?: ""
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Throwable) { resultPng = null; preview = null; info = "Not enough memory to stitch these images."
        } finally { working = false }
    }

    fun fileName() = "stitch_" + stamp()
}

@Composable
fun StitchScreen(app: AppState, wide: Boolean) {
    val s = app.stitch
    val p = LocalPalette.current
    var fullscreen by remember { mutableStateOf(false) }
    val picker = rememberImagePicker(true) { files -> files.forEach { s.add(it.bytes, it.name) } }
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
            GhostButton("Add from gallery…", { picker() }, Modifier.weight(1f))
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
                    app.run("Couldn't save", { Storage.saveImage(b, s.fileName()) }, onOk = { app.flash("Saved to ${platform.galleryName}.") })
                }, Modifier.weight(1f), enabled = png != null)
                GhostButton("Share", {
                    val b = png ?: return@GhostButton
                    app.run("Couldn't share", { Storage.saveImage(b, s.fileName()) }, onOk = { u -> if (u != null) Storage.share(u) })
                }, enabled = png != null)
                GhostButton("To PC", {
                    val b = png ?: return@GhostButton
                    app.run("Couldn't send", { Storage.saveImage(b, s.fileName()) }, onOk = { u ->
                        if (u != null && !Storage.sendToPc(listOf(u))) app.flash("KDE Connect isn't installed — pick another way to send it.") })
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

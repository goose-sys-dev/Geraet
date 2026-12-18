package com.thequartzite.geraet

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

class GenImage(val bytes: ByteArray, val bitmap: ImageBitmap?, val seed: Long, var uri: String? = null, val secs: Double = 0.0)

/** How many images of this session stay in memory (older batches drop off the strip). */
const val MAX_SESSION_IMAGES = 24

fun fmtSecs(t: Double): String = if (t < 60) fmt(t, 1) + " s" else "${(t / 60).toInt()}:" + fmt(t % 60, 1).padStart(4, '0')

class Batch(val id: Int, val size: Int, val meta: String, val estimate: String) {
    val images = mutableStateListOf<GenImage>()
    var selected by mutableIntStateOf(0)
    var costText by mutableStateOf("")
    var secs by mutableStateOf(0.0)
}

class CharRow(prompt: String = "", uc: String = "") {
    var prompt by mutableStateOf(TextFieldValue(prompt))
    var uc by mutableStateOf(uc)
}

class BaseImage(val bytes: ByteArray, val bitmap: ImageBitmap?, val w: Int, val h: Int, val source: String)

/** Everything the Images screen remembers while you switch tabs. */
class ImagesState(private val app: AppState) {
    private val pr = app.prefs
    var model by mutableStateOf(pr.str("img_model", "nai-diffusion-4-5-full"))
    var prompt by mutableStateOf(TextFieldValue(pr.str("img_prompt")))
    var quality by mutableStateOf(pr.bool("img_quality", true))
    var qualityTags by mutableStateOf(pr.str("img_quality_tags", NovelAI.QUALITY_V4))
    var negative by mutableStateOf(TextFieldValue(pr.str("img_negative", NovelAI.UC_V4)))
    val characters = mutableStateListOf<CharRow>()
    var width by mutableIntStateOf(pr.int("img_w", 832))
    var height by mutableIntStateOf(pr.int("img_h", 1216))
    var steps by mutableIntStateOf(pr.int("img_steps", 28))
    var scale by mutableFloatStateOf(pr.float("img_scale", 5f))
    var rescale by mutableFloatStateOf(pr.float("img_rescale", 0f))
    var sampler by mutableStateOf(pr.str("img_sampler", "k_euler_ancestral"))
    var schedule by mutableStateOf(pr.str("img_schedule", "karras"))
    var seed by mutableStateOf("")
    var count by mutableIntStateOf(pr.int("img_count", 1))
    var variety by mutableStateOf(pr.bool("img_variety", false))
    var opusFree by mutableStateOf(pr.bool("img_opus_free", true))
    var live by mutableStateOf(pr.bool("img_live", true))
    var autosave by mutableStateOf(pr.bool("img_autosave", true))
    var clipSkip by mutableIntStateOf(pr.int("img_clip_skip", 2))
    val refs = mutableStateListOf<RefItem>()
    var refMode by mutableStateOf(pr.str("img_ref_mode", "precise"))
    val loras = mutableStateListOf<LoraItem>().apply {
        pr.str("img_loras").split("\n").filter { "\t" in it }.forEach {
            add(LoraItem(it.substringBefore("\t"), it.substringAfter("\t").toFloatOrNull() ?: 0.8f))
        }
    }

    var base by mutableStateOf<BaseImage?>(null)
    var strength by mutableFloatStateOf(pr.float("img_strength", 0.7f))
    var noise by mutableFloatStateOf(pr.float("img_noise", 0f))

    var running by mutableStateOf(false)
    var cancelled = false
    var job: Job? = null
    var preview by mutableStateOf<ImageBitmap?>(null)
    var stepText by mutableStateOf("")
    var stepFrac by mutableFloatStateOf(0f)
    val batches = mutableStateListOf<Batch>()
    var current by mutableStateOf<Batch?>(null)
    var staticKey by mutableIntStateOf(0)
    var viewerGoose by mutableStateOf(GooseState.IDLE)
    var waiting by mutableStateOf(false)
    var clock by mutableStateOf("")
    var imgClock by mutableStateOf("")
    private var t0 = 0L
    private var tImg = 0L
    private var ticker: Job? = null

    private fun markWaiting(on: Boolean) { waiting = on; app.busy("image_wait", on) }
    private var nextId = 1

    fun local() = Comfy.isLocal(model)
    fun family() = if (local()) "local" else if (NovelAI.isV4Plus(model)) "v4" else "v3"

    private fun defaults(f: String) = when (f) {
        "local" -> Comfy.QUALITY to Comfy.UC
        "v3" -> NovelAI.QUALITY_V3 to NovelAI.UC_V3
        else -> NovelAI.QUALITY_V4 to NovelAI.UC_V4
    }

    fun chooseModel(m: String) {
        val oldFam = family()
        model = m
        val fam = family()
        if (fam != oldFam) {
            val (oldQ, oldUc) = defaults(oldFam)
            val (q, uc) = defaults(fam)
            if (qualityTags.isBlank() || qualityTags == oldQ) qualityTags = q
            if (negative.text.isBlank() || negative.text == oldUc) negative = TextFieldValue(uc)
        }
    }

    /** Model choices: NovelAI's, then the local engine's checkpoints. */
    fun modelOptions(): List<Pair<String, String>> {
        val locals = app.local.checkpoints.map { "Local · ${Comfy.displayName(it)}" to Comfy.PREFIX + it }
        val keep = if (local() && locals.none { it.second == model }) listOf("Local · ${Comfy.displayName(model.removePrefix(Comfy.PREFIX))}" to model) else emptyList()
        return NovelAI.imageModels + locals + keep
    }

    fun effective(): Triple<Int, Int, Int> =
        if (local()) Triple(maxOf(64, width / 8 * 8), maxOf(64, height / 8 * 8), steps) else NovelAI.effective(width, height, steps, opusFree)

    fun refsSupported() = if (refMode == "precise") Refs.supportsPrecise(model) else Refs.supportsVibe(model)

    fun refItems(): List<Refs.Item> = if (local() || !refsSupported()) emptyList()
        else refs.onEach { it.applyMode(refMode) }.mapNotNull { it.item(model) }

    fun estimate(): NovelAI.Estimate {
        val (w, h, st) = effective()
        if (local()) return NovelAI.Estimate(0, 0, true, "Local · free", "Runs on your own ComfyUI at ${w}×$h, $st steps — no Anlas used.")
        val e = NovelAI.estimate(model, w, h, st, count, app.account, if (base != null) strength.toDouble() else null)
        val items = refItems()
        val newVibes = if (refMode == "vibe") items.count { !Refs.isCached(it.image, it.second, model) } else 0
        return Refs.adjust(e, refMode, items.size, newVibes, count)
    }

    fun addRef(bytes: ByteArray, source: String) {
        if (refs.size >= Refs.MAX) return app.flash("Up to ${Refs.MAX} references here.")
        try { refs += RefItem(bytes, source).also { it.applyMode(refMode) } } catch (e: ApiError) { return app.error("Can't use that image", e.message ?: "") }
        app.flash("Reference added." + if (refsSupported()) "" else " It's used with V4.5 and V5 models.")
    }

    fun switchRefMode(m: String) { refMode = m; refs.forEach { it.applyMode(m) } }

    private fun persist() {
        listOf("img_model" to model, "img_prompt" to prompt.text, "img_quality" to quality, "img_quality_tags" to qualityTags,
            "img_negative" to negative.text, "img_w" to width, "img_h" to height, "img_steps" to steps, "img_scale" to scale,
            "img_rescale" to rescale, "img_sampler" to sampler, "img_schedule" to schedule, "img_count" to count,
            "img_variety" to variety, "img_opus_free" to opusFree, "img_live" to live, "img_autosave" to autosave,
            "img_strength" to strength, "img_noise" to noise, "img_clip_skip" to clipSkip, "img_ref_mode" to refMode,
            "img_loras" to loras.filter { it.name.isNotBlank() }.joinToString("\n") { "${it.name}\t${it.strength}" })
            .forEach { (k, v) -> app.save(k, v) }
    }

    fun setBase(bytes: ByteArray, source: String) {
        val (w0, h0) = Img.size(bytes) ?: return app.error("Can't use that image", "It couldn't be read as an image.")
        var w = w0; var h = h0
        val f = minOf(1.0, 2048.0 / maxOf(w, h), kotlin.math.sqrt(1536.0 * 2048 / (w.toDouble() * h)))
        w = maxOf(64, (w * f).toInt() / 64 * 64); h = maxOf(64, (h * f).toInt() / 64 * 64)
        base = BaseImage(bytes, Storage.imageBitmap(bytes), w, h, source)
        width = w; height = h
        app.flash("Base image set (${w}×$h). Adjust Strength/Noise, then Generate.")
    }

    fun currentImage(): GenImage? = current?.let { b -> b.images.getOrNull(b.selected) }

    fun generate() {
        if (running) return
        val token = app.token
        val isLocal = local()
        if (!isLocal && token.isBlank()) return app.error("No API token", "Add your NovelAI token in Settings first.")
        if (isLocal && !app.local.enabled) return app.error("Local engine is off", "Turn it on in Settings → Local engine.")
        var text = prompt.text.trim()
        if (text.isEmpty()) return app.flash("Write a prompt first.")
        var smp = sampler
        if (smp == "ddim_v3" && NovelAI.isV4Plus(model)) { smp = "k_euler_ancestral"; app.flash("DDIM only works with V3 — using Euler Ancestral.") }
        if (quality && qualityTags.isNotBlank()) text = "$text, ${qualityTags.trim()}"
        val (w, h, st) = effective()
        val baseSeed = seed.trim().toLongOrNull()?.let { it % 4294967296L }
        val chars = if (NovelAI.isV4Plus(model)) characters.map { NovelAI.Character(it.prompt.text.trim(), it.uc.trim()) } else emptyList()
        val b = base
        val est = estimate()
        persist()
        val modelName = modelOptions().firstOrNull { it.second == model }?.first ?: model
        val refItemsNow = refItems(); val refModeNow = refMode
        if (!isLocal && refs.isNotEmpty() && refItemsNow.isEmpty()) app.flash("References left out: this model doesn't support them.")
        val lorasNow = if (isLocal) loras.filter { it.name.isNotBlank() }.map { Comfy.Lora(it.name, it.strength.toDouble()) } else emptyList()
        val urlNow = app.local.url; val clipNow = clipSkip
        val meta = "$modelName · ${w}×$h · $st steps" +
            (if (b != null) (if (isLocal) " · img2img (strength ${fmt(strength, 2)})" else " · img2img (strength ${fmt(strength, 2)}, noise ${fmt(noise, 2)})") else "") +
            (if (lorasNow.isNotEmpty()) " · LoRA " + lorasNow.joinToString(", ") { "${Comfy.displayName(it.name)} ${fmt(it.strength, 2)}" } else "") +
            (if (refItemsNow.isNotEmpty()) " · ${refItemsNow.size} ${if (refModeNow == "vibe") "vibe" else "reference"}(s)" else "")
        val batch = Batch(nextId++, count, meta, est.label)
        val anlasBefore = if (isLocal) null else app.account?.anlas
        running = true; cancelled = false
        t0 = nowMs(); tImg = t0
        markWaiting(true)
        ticker?.cancel()
        ticker = app.scope.launch {
            while (true) {
                val now = nowMs()
                imgClock = fmtSecs((now - tImg) / 1000.0)
                clock = imgClock + if (count > 1) " · batch " + fmtSecs((now - t0) / 1000.0) else ""
                delay(100)
            }
        }
        stepText = if (isLocal) "Waiting for ComfyUI…" else "Waiting for NovelAI…"; stepFrac = 0f
        app.busy("image", true)
        if (current == null) viewerGoose = GooseState.WORK
        val n = count
        val strengthNow = strength.toDouble(); val noiseNow = noise.toDouble(); val liveNow = live
        val modelNow = model; val negNow = negative.text.trim(); val scaleNow = scale.toDouble()
        val rescaleNow = rescale.toDouble(); val schedNow = schedule; val varietyNow = variety
        job = app.scope.launch {
            try {
                val baseB64 = if (b != null) withContext(IO) { Storage.basePayload(b.bytes, w, h) } else null
                var uploaded: String? = null
                for (i in 0 until n) {
                    if (cancelled) break
                    val sd = if (baseSeed != null) (baseSeed + i) % 4294967296L else Random.nextLong(0, 4294967296L)
                    app.status = "Generating image ${i + 1} of $n…"
                    if (isLocal) {
                        if (baseB64 != null && uploaded == null) uploaded = withContext(IO) {
                            Comfy.upload(urlNow, B64.decode(baseB64))
                        }
                        val wf = Comfy.workflow(modelNow.removePrefix(Comfy.PREFIX), lorasNow, text, negNow, w, h, st, scaleNow,
                            smp, schedNow, sd, clipNow, uploaded, strengthNow)
                        val got = withContext(IO) {
                            Comfy.run(urlNow, wf, { cancelled }, { bytes, step, total ->
                                val bmp = Storage.imageBitmap(bytes)
                                app.scope.launch {
                                    if (bmp != null) { preview = bmp; markWaiting(false) }
                                    stepFrac = step.toFloat() / maxOf(1, total)
                                    stepText = (if (n > 1) "Image ${i + 1} of $n · " else "") + "Step $step / $total"
                                }
                            }) { step, total -> app.scope.launch { stepFrac = step.toFloat() / maxOf(1, total); stepText = (if (n > 1) "Image ${i + 1} of $n · " else "") + "Step $step / $total" } }
                        }
                        if (got.isEmpty()) break
                        for (bytes in got) addResult(batch, bytes, sd, i, n)
                        continue
                    }
                    var payload: JsonObject = NovelAI.imagePayload(modelNow, text, negNow, w, h, st, scaleNow, rescaleNow, smp,
                        schedNow, sd, varietyNow, chars, baseB64?.let { NovelAI.Base(it, strengthNow, noiseNow) })
                    if (refItemsNow.isNotEmpty()) payload = withContext(IO) {
                        Refs.attach(payload, refModeNow, refItemsNow, token) { st2 -> app.scope.launch { app.status = st2 } }
                    }
                    app.status = "Generating image ${i + 1} of $n…"
                    var attempts = 0
                    var imgs: List<ByteArray>? = null
                    while (true) {
                        try {
                            val pl = payload
                            imgs = withContext(IO) {
                                NovelAI.generate(token, pl, liveNow, { cancelled }) { bytes, step, total ->
                                    val bmp = Storage.imageBitmap(bytes)
                                    app.scope.launch {
                                        if (bmp != null) { preview = bmp; markWaiting(false) }
                                        stepFrac = step.toFloat() / maxOf(1, total)
                                        stepText = (if (n > 1) "Image ${i + 1} of $n · " else "") + "Step $step / $total"
                                    }
                                }
                            }
                            break
                        } catch (e: ApiError) {
                            if ((e.message ?: "").contains("HTTP 429") && attempts < 2 && !cancelled) {
                                attempts++; app.status = "Rate limited — retrying…"; delay(4000L * attempts); continue
                            }
                            throw e
                        }
                    }
                    val got = imgs ?: break
                    for (bytes in got) addResult(batch, bytes, sd, i, n)
                    if (!isLocal) app.refreshAccount()
                    if (i + 1 < n && !cancelled) delay(1000)
                }
                if (batch.images.isNotEmpty()) {
                    app.mascot(GooseState.DONE, 6000)
                    // Report the actual cost from the balance before and after.
                    if (anlasBefore != null) {
                        val after = withContext(IO) { try { NovelAI.account(token) } catch (_: Exception) { null } }
                        if (after != null) {
                            app.account = after
                            val used = anlasBefore - after.anlas
                            batch.costText = if (used <= 0) "no Anlas used" else "used ${grouped(used)} Anlas"
                            app.status = "Finished — ${batch.costText} (estimate was ${batch.estimate})."
                        }
                    } else app.status = "Finished."
                } else app.status = "Ready."
                if (current == null) viewerGoose = GooseState.IDLE
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                val oom = e::class.simpleName == "OutOfMemoryError" || "OOM" in (e.message ?: "") || "out of memory" in (e.message ?: "")
                if (oom) {      // free the older half of this session's images so the next try has room
                    while (batches.size > 1 && batches.sumOf { it.images.size } > MAX_SESSION_IMAGES / 2) batches.removeAt(batches.size - 1)
                } else if (e !is Exception) throw e
                if (current == null) viewerGoose = GooseState.ERROR
                app.error("Image generation failed", if (oom) "Gerät ran out of memory, so it cleared older images from this session " +
                    "(they're still in Pictures/NovelAI if saving is on). Press Generate to try again." else errText(e))
            } finally {
                running = false; preview = null
                ticker?.cancel(); markWaiting(false)
                batch.secs = (nowMs() - t0) / 1000.0
                app.busy("image", false)
            }
        }
    }

    private suspend fun addResult(batch: Batch, bytes: ByteArray, sd: Long, i: Int, n: Int) {
        val now = nowMs()
        val gi = GenImage(bytes, Storage.imageBitmap(bytes), sd, secs = (now - tImg) / 1000.0)
        tImg = now
        if (i + 1 < n) markWaiting(true)
        if (autosave) gi.uri = withContext(IO) {
            Storage.saveImage(bytes, stamp() + "_$sd")
        }
        batch.images += gi
        batch.selected = batch.images.size - 1
        if (batch !in batches) batches.add(0, batch)
        trimHistory(batch)
        current = batch
        preview = null
        stepText = if (n > 1) "Done · image ${i + 1} of $n" else "Done"
    }

    /** Each image costs ~6 MB in memory (file + decoded picture); phones give an app ~256 MB in all.
     *  Keep the newest images of this session only. Saved images stay in Pictures/NovelAI. */
    private fun trimHistory(keep: Batch) {
        var total = batches.sumOf { it.images.size }
        while (total > MAX_SESSION_IMAGES && batches.size > 1) {
            val old = batches.last()
            if (old === keep) break
            batches.removeAt(batches.size - 1)
            total -= old.images.size
        }
    }

    fun stop() { cancelled = true; app.status = "Stopping…" }

    fun select(b: Batch, index: Int, user: Boolean) {
        val changed = current !== b || b.selected != index
        current = b
        b.selected = index
        if (user && changed && app.crtStatic) staticKey++
    }

    suspend fun suggest(frag: String): List<NovelAI.Tag> {
        val t = app.token
        if (t.isBlank()) return emptyList()
        val m = if (local() || model.startsWith("nai-diffusion-5")) "nai-diffusion-4-5-full" else model
        val nai = try { NovelAI.suggestTags(t, tagModel ?: m, frag) } catch (e: ApiError) {
            if (tagModel == null && model != "nai-diffusion-4-5-full" && (e.message ?: "").startsWith("HTTP 4")) {
                tagModel = "nai-diffusion-4-5-full"; NovelAI.suggestTags(t, tagModel!!, frag)
            } else throw e
        }
        return Danbooru.merge(nai, frag)
    }
    private var tagModel: String? = null
}

@Composable
fun ImagesScreen(app: AppState, wide: Boolean) {
    val s = app.images
    var fullscreen by remember { mutableStateOf(false) }
    val img = s.currentImage()
    val shown = s.preview ?: img?.bitmap
    if (fullscreen && shown != null) FullscreenViewer(shown, infoLine(s)) { fullscreen = false }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(400.dp).fillMaxHeight()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) { ImageControls(app, s) }
                GenerateBar(app, s)
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageViewer(shown, Modifier.weight(1f).fillMaxWidth(), zoomable = true, staticKey = s.staticKey,
                    playStatic = app.crtStatic) { EmptyViewer("Your images will appear here.\nWrite a prompt and press Generate.", if (s.waiting) GooseState.PECK else s.viewerGoose) }
                ResultPanel(app, s)
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ImageViewer(shown, Modifier.fillMaxWidth().aspectRatio(
                    if (shown != null) (shown.width.toFloat() / shown.height).coerceIn(0.5f, 1.6f) else 1f),
                    zoomable = false, staticKey = s.staticKey, playStatic = app.crtStatic,
                    onTap = { if (shown != null) fullscreen = true }) {
                    EmptyViewer("Your images will appear here.\nWrite a prompt and press Generate.", if (s.waiting) GooseState.PECK else s.viewerGoose)
                }
                if (shown != null) Dim("Tap the image to view full screen and pinch to zoom.")
                ResultPanel(app, s)
                ImageControls(app, s)
            }
            GenerateBar(app, s)
        }
    }
}

private fun infoLine(s: ImagesState): String {
    val b = s.current ?: return ""
    val im = b.images.getOrNull(b.selected) ?: return ""
    val pos = if (b.images.size > 1) "Image ${b.selected + 1} of ${b.images.size} · " else ""
    val took = if (im.secs > 0) " · took " + fmtSecs(im.secs) + (if (b.images.size > 1 && b.secs > 0) " (batch " + fmtSecs(b.secs) + ")" else "") else ""
    return pos + "Seed ${im.seed} · ${b.meta}$took" + (if (b.costText.isNotEmpty()) " · ${b.costText}" else "")
}

@Composable
private fun ResultPanel(app: AppState, s: ImagesState) {
    val p = LocalPalette.current
    if (s.running && s.waiting && (s.current != null)) {
        Row(Modifier.fillMaxWidth().background(p.panel).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Goose(GooseState.PECK, 48.dp, p.panel)
            HGap(8)
            Dim("Waiting for the next image… " + s.imgClock)
        }
    }
    if (s.running) {
        Column {
            LinearProgressIndicator(progress = { s.stepFrac }, Modifier.fillMaxWidth().height(10.dp),
                color = if (p.retro) p.text else p.accent, trackColor = p.faint)
            Dim(s.stepText + if (s.clock.isNotEmpty()) "  ·  " + s.clock else "")
        }
    }
    val im = s.currentImage()
    if (im != null) {
        Dim(infoLine(s) + (if (im.uri != null) " · saved to ${platform.galleryName}" else ""))
        var menu by remember { mutableStateOf(false) }
        ButtonRow {
            GhostButton("Use as base", { s.setBase(im.bytes, "seed ${im.seed}") }, Modifier.weight(1f))
            GhostButton("Share", {
                app.run("Couldn't share", { im.uri ?: Storage.saveImage(im.bytes, "novelai_${im.seed}").also { im.uri = it } },
                    onOk = { uri -> if (uri != null) Storage.share(uri) })
            }, Modifier.weight(1f))
            Box {
                GhostButton("More ▾", { menu = true })
                DropdownMenu(menu, { menu = false }, Modifier.background(p.panel)) {
                    DropdownMenuItem({ Text("Reuse seed", color = p.text) }, { s.seed = im.seed.toString(); menu = false })
                    if (!s.local()) DropdownMenuItem({ Text("Use as reference", color = p.text) }, { s.addRef(im.bytes, "seed ${im.seed}"); menu = false })
                    if (im.uri == null) DropdownMenuItem({ Text("Save to gallery", color = p.text) }, {
                        menu = false
                        app.run("Couldn't save", { Storage.saveImage(im.bytes, "novelai_${im.seed}") },
                            onOk = { u -> im.uri = u; app.flash("Saved to ${platform.galleryName}.") }) })
                    DropdownMenuItem({ Text("Send to PC (KDE Connect)", color = p.text) }, {
                        menu = false
                        app.run("Couldn't send", { listOf(im.uri ?: Storage.saveImage(im.bytes, "novelai_${im.seed}").also { im.uri = it }) },
                            onOk = { u -> if (!Storage.sendToPc(u.filterNotNull())) app.flash("KDE Connect isn't installed — pick another way to send it.") })
                    })
                    val cb = s.current
                    if (cb != null && cb.images.size > 1) DropdownMenuItem({ Text("Send whole batch to PC", color = p.text) }, {
                        menu = false
                        app.run("Couldn't send", { cb.images.map { g -> g.uri ?: Storage.saveImage(g.bytes, "novelai_${g.seed}").also { g.uri = it } } },
                            onOk = { u -> if (!Storage.sendToPc(u.filterNotNull())) app.flash("KDE Connect isn't installed — pick another way to send them.") })
                    })
                    DropdownMenuItem({ Text("Send to Stitch", color = p.text) }, {
                        app.stitch.add(im.bytes, "seed ${im.seed}"); app.flash("Added to Stitch (${app.stitch.items.size})."); menu = false })
                    val b = s.current
                    if (b != null && b.images.size > 1) DropdownMenuItem({ Text("Send whole batch to Stitch", color = p.text) }, {
                        b.images.forEach { app.stitch.add(it.bytes, "seed ${it.seed}") }
                        app.flash("Added ${b.images.size} images to Stitch."); menu = false })
                    DropdownMenuItem({ Text("Make 3D model (Meshy)…", color = p.text) }, {
                        menu = false
                        app.meshy.sendImage(im.bytes, s.prompt.text.replace(",", " ").split(" ").filter { it.isNotBlank() }.take(5).joinToString(" "))
                        app.goTo = Screen.THREE_D })
                    if (b != null && b.images.size > 1) DropdownMenuItem({ Text("Make 3D model from the batch as views", color = p.text) }, {
                        menu = false
                        val first = b.images.getOrNull(b.selected) ?: b.images[0]
                        app.meshy.sendViews(listOf(first.bytes) + b.images.filter { it !== first }.map { it.bytes },
                            s.prompt.text.replace(",", " ").split(" ").filter { it.isNotBlank() }.take(5).joinToString(" "))
                        app.flash("The image you were looking at is the front view.")
                        app.goTo = Screen.THREE_D })
                    DropdownMenuItem({ Text("Upload to DeviantArt…", color = p.text) }, {
                        val tags = s.prompt.text.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() && "::" !in it }
                            .take(8).map { it.replace(' ', '_') } + listOf("novelai", "aiart")
                        app.daUpload = DaUploadRequest(im.bytes, "novelai_${im.seed}.png", tags.joinToString(", ")); menu = false })
                }
            }
        }
    }
    val cur = s.current
    if (cur != null && cur.images.size > 1) {
        Text(if (p.retro) "BATCH · ${cur.images.size} IMAGES" else "Batch · ${cur.images.size} images",
            style = MaterialTheme.typography.titleSmall, color = p.text)
        Thumbs(cur.images.map { it.bitmap }, cur.selected, 64) { s.select(cur, it, user = true) }
    }
    if (s.batches.isNotEmpty()) {
        Heading("History")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.batches, key = { it.id }) { b ->
                val sel = b === s.current
                Box(Modifier.size(84.dp).border(2.dp, if (sel) (if (p.retro) p.text else p.accent) else p.faint,
                    if (p.square) RoundedCornerShape(0) else RoundedCornerShape(8.dp))
                    .clickable { s.select(b, b.selected.coerceAtMost(b.images.size - 1), user = false) }.padding(3.dp)) {
                    b.images.firstOrNull()?.bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (b.images.size > 1) Text("×${b.images.size}", Modifier.align(Alignment.BottomEnd)
                        .background(if (p.retro) p.text else p.accent).padding(horizontal = 4.dp),
                        color = if (p.retro) p.bg else androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun Thumbs(bitmaps: List<ImageBitmap?>, selected: Int, sizeDp: Int, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(bitmaps) { i, bmp ->
            Box(Modifier.size(sizeDp.dp).border(2.dp, if (i == selected) (if (p.retro) p.text else p.accent) else p.faint)
                .clickable { onPick(i) }.padding(2.dp)) {
                bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}

@Composable
private fun GenerateBar(app: AppState, s: ImagesState) {
    val p = LocalPalette.current
    val est = s.estimate()
    val short = app.account?.let { est.total > it.anlas } ?: false
    var showDetail by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(p.panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (showDetail) Dim(est.detail, Modifier.padding(bottom = 6.dp))
        ButtonRow {
            if (s.running) {
                PrimaryButton("Generating…", {}, Modifier.weight(1f), enabled = false)
                GhostButton("Stop", { s.stop() })
            } else {
                PrimaryButton("Generate · ${est.label}", { s.generate() }, Modifier.weight(1f), danger = short)
                GhostButton(if (showDetail) "×" else "?", { showDetail = !showDetail })
            }
        }
    }
}

@Composable
private fun ImageControls(app: AppState, s: ImagesState) {
    val p = LocalPalette.current
    val picker = rememberImagePicker(false) { files -> files.firstOrNull()?.let { s.setBase(it.bytes, "from your gallery") } }
    val refPicker = rememberImagePicker(false) { files -> files.firstOrNull()?.let { s.addRef(it.bytes, "from your gallery") } }
    Chooser("Model", s.modelOptions(), s.model, { s.chooseModel(it) })
    if (s.local()) Dim("Local engine · LoRAs below · no Anlas")
    var browsing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("Prompt", Modifier.weight(1f))
        GhostButton("Tags…", { browsing = true })
    }
    if (browsing) TagBrowser(app, { tags -> s.prompt = Danbooru.insert(s.prompt, tags) }, { browsing = false })
    TagField(s.prompt, { s.prompt = it }, { s.suggest(it) }, enabled = app.tagSuggest,
        placeholder = "1girl, silver hair, starry night, city lights", minLines = 3)
    CheckRow("Add quality tags", s.quality) { s.quality = it }
    if (s.quality) Field(s.qualityTags, { s.qualityTags = it }, placeholder = "quality tags")
    Heading("Undesired content")
    TagField(s.negative, { s.negative = it }, { s.suggest(it) }, enabled = app.tagSuggest, minLines = 2)

    Section("Base image (img2img)") {
        val b = s.base
        if (b == null) {
            Dim("No base image. Tap “Use as base” under any generated image, or pick one from your gallery.")
            GhostButton("Pick from gallery…", { picker() })
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                b.bitmap?.let { Image(it, null, Modifier.size(72.dp).border(1.dp, p.dim), contentScale = ContentScale.Crop) }
                HGap(10)
                Column(Modifier.weight(1f)) {
                    Dim("${b.w}×${b.h} · ${b.source}")
                    ButtonRow {
                        GhostButton("Change…", { picker() })
                        GhostButton("Remove", { s.base = null })
                    }
                }
            }
            SliderRow("Strength — how much it may change", s.strength, 0.01f..0.99f, { s.strength = it })
            SliderRow("Noise — adds fresh detail", s.noise, 0f..0.99f, { s.noise = it })
        }
    }

    if (!s.local()) Section("References") {
        Chooser(null, listOf("Precise Reference — keep a character or style" to "precise", "Vibe Transfer — borrow the overall feel" to "vibe"),
            s.refMode, { s.switchRefMode(it) })
        s.refs.forEach { r ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.faint).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    r.thumb?.let { Image(it, null, Modifier.size(56.dp), contentScale = ContentScale.Crop) }
                    HGap(8)
                    Dim("${r.prepared.w}×${r.prepared.h} · ${r.source}", Modifier.weight(1f))
                    GhostButton("×", { s.refs.remove(r) })
                }
                val v5 = Refs.isV5(s.model) && s.refMode == "precise"
                if (s.refMode == "precise") Chooser("Type", Refs.TYPES, r.type, { r.type = it })
                if (v5 && r.type in setOf("character", "character&style"))
                    CheckRow("Prefer same outfit", r.prefer()) { r.preferOutfit = it }
                SliderRow(if (s.refMode == "precise") "Strength" else "Reference strength", r.strength,
                    if (v5) 0f..5f else 0f..1f, { r.strength = it })
                if (!v5) SliderRow(if (s.refMode == "precise") "Fidelity" else "Information extracted", r.second, 0f..1f, { r.second = it })
            }
        }
        if (s.refs.size < Refs.MAX) GhostButton("+ Add reference…", { refPicker() })
        Dim(when {
            !s.refsSupported() -> "⚠ Only works with " + (if (s.refMode == "precise") "V4.5 and V5" else "V4 and V4.5") + " models — NovelAI hasn't added it to this one yet."
            s.refMode == "precise" && Refs.isV5(s.model) -> "Copies a character, a style, an outfit, or any mix. Strength goes up to 5: raise it if a style isn't coming through. About ${Refs.PRECISE_COST} Anlas per image for each reference."
            s.refMode == "precise" -> "Copies a character, a style, or both. About ${Refs.PRECISE_COST} Anlas per image for each reference." +
                (if (s.refs.any { it.type == "costume" }) " Outfit references only work on V5, so they're left out here." else "")
            else -> "Borrows colours, mood and style. Each new image costs ${Refs.VIBE_COST} Anlas to encode once."
        })
    }

    if (s.local()) Section("LoRAs") {
        val names = app.local.loras
        s.loras.forEach { l ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.faint).padding(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Chooser(null, (names + l.name).distinct().filter { it.isNotBlank() }.map { Comfy.displayName(it) to it }, l.name,
                        { l.name = it }, Modifier.weight(1f))
                    HGap(6)
                    GhostButton("×", { s.loras.remove(l) })
                }
                SliderRow("Weight", l.strength, -1f..2f, { l.strength = (it * 20).toInt() / 20f })
            }
        }
        ButtonRow {
            GhostButton("+ Add LoRA", { if (names.isEmpty()) app.flash("No LoRAs found in ComfyUI. Tap ⟳ or add some to models/loras.")
                else s.loras += LoraItem(names.first()) }, Modifier.weight(1f))
            GhostButton("⟳", { app.local.refresh(quiet = false) })
        }
        Dim("Weights around 0.6–1.0 are typical. Get new LoRAs with the desktop app's Browse Civitai.")
    }

    if (NovelAI.isV4Plus(s.model) && !s.local()) Section("Characters") {
        s.characters.forEachIndexed { i, c ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.faint).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dim("Character ${i + 1}", Modifier.weight(1f))
                    GhostButton("Remove", { s.characters.remove(c) })
                }
                TagField(c.prompt, { c.prompt = it }, { s.suggest(it) }, enabled = app.tagSuggest, placeholder = "girl, red hair, smiling")
                Field(c.uc, { c.uc = it }, placeholder = "undesired (optional)")
            }
        }
        if (s.characters.size < 6) GhostButton("+ Add character", { s.characters += CharRow() })
        Dim("Describe each person separately; the base prompt sets the scene.")
    }

    Section("Size") {
        val presets = NovelAI.sizePresets.map { "${it.first} (${it.second}×${it.third})" to (it.second to it.third) } +
            listOf("Custom" to (0 to 0))
        val cur = (s.width to s.height).let { wh -> if (presets.any { it.second == wh }) wh else (0 to 0) }
        Chooser(null, presets, cur, { (w, h) -> if (w > 0) { s.width = w; s.height = h } })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(s.width.toString(), { v -> v.toIntOrNull()?.let { s.width = it.coerceIn(64, 2048) } },
                Modifier.weight(1f), label = "Width", keyboard = KeyboardType.Number)
            Field(s.height.toString(), { v -> v.toIntOrNull()?.let { s.height = it.coerceIn(64, 2048) } },
                Modifier.weight(1f), label = "Height", keyboard = KeyboardType.Number)
        }
    }

    Section("Sampling") {
        SliderRow("Steps", s.steps.toFloat(), 1f..50f, { s.steps = it.toInt() }, decimals = 0)
        SliderRow("Prompt guidance", s.scale, 0f..10f, { s.scale = (it * 10).toInt() / 10f }, decimals = 1)
        if (!s.local()) SliderRow("Guidance rescale", s.rescale, 0f..1f, { s.rescale = (it * 50).toInt() / 50f })
        Chooser("Sampler", NovelAI.samplers, s.sampler, { s.sampler = it })
        Chooser("Noise schedule", NovelAI.schedules.map { it to it }, s.schedule, { s.schedule = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(s.seed, { v -> s.seed = v.filter { it.isDigit() }.take(10) }, Modifier.weight(1f), label = "Seed",
                placeholder = "random", keyboard = KeyboardType.Number)
            HGap(8)
            GhostButton("Random", { s.seed = "" })
        }
        SliderRow("Images", s.count.toFloat(), 1f..8f, { s.count = it.toInt() }, decimals = 0, steps = 6)
        if (s.local()) SliderRow("CLIP skip", s.clipSkip.toFloat(), 1f..4f, { s.clipSkip = it.toInt() }, decimals = 0, steps = 2)
        else CheckRow("Variety boost", s.variety) { s.variety = it }
    }
    if (!s.local()) CheckRow("Keep within Opus free-generation limits", s.opusFree) { s.opusFree = it }
    CheckRow("Live preview (watch each step)", s.live) { s.live = it }
    CheckRow("Save every image to Pictures/NovelAI", s.autosave) { s.autosave = it }
    Gap(8)
}

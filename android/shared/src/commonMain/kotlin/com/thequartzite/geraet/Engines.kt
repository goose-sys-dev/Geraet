package com.thequartzite.geraet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toPath
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// ---------------------------------------------------------------------------- NovelAI references

object Refs {
    val TYPES = listOf("Character" to "character", "Style" to "style", "Character & Style" to "character&style",
        "Outfit (V5)" to "costume")
    /** V4.5: letterboxed onto one of these. */
    private val CANVASES = listOf(1024 to 1536, 1536 to 1024, 1472 to 1472)
    /** V5: the 97 aspect buckets NovelAI's encoder accepts (≈1 MP); scaled to cover, centre-cropped. */
    val V5_BUCKETS = listOf(
        256 to 4096, 256 to 4032, 256 to 3968, 256 to 3904, 256 to 3840, 256 to 3776, 256 to 3712, 256 to 3648,
        256 to 3584, 256 to 3520, 256 to 3456, 256 to 3392, 256 to 3328, 320 to 3264, 320 to 3200, 320 to 3136,
        320 to 3072, 320 to 3008, 320 to 2944, 320 to 2880, 320 to 2816, 320 to 2752, 384 to 2688, 384 to 2624,
        384 to 2560, 384 to 2496, 384 to 2432, 384 to 2368, 448 to 2304, 448 to 2240, 448 to 2176, 448 to 2112,
        512 to 2048, 512 to 1984, 512 to 1920, 512 to 1856, 576 to 1792, 576 to 1728, 576 to 1664, 640 to 1600,
        640 to 1536, 704 to 1472, 704 to 1408, 768 to 1344, 768 to 1280, 832 to 1216, 896 to 1152, 960 to 1088,
        1024 to 1024, 1088 to 960, 1152 to 896, 1216 to 832, 1280 to 768, 1344 to 768, 1408 to 704, 1472 to 704,
        1536 to 640, 1600 to 640, 1664 to 576, 1728 to 576, 1792 to 576, 1856 to 512, 1920 to 512, 1984 to 512,
        2048 to 512, 2112 to 448, 2176 to 448, 2240 to 448, 2304 to 448, 2368 to 384, 2432 to 384, 2496 to 384,
        2560 to 384, 2624 to 384, 2688 to 384, 2752 to 320, 2816 to 320, 2880 to 320, 2944 to 320, 3008 to 320,
        3072 to 320, 3136 to 320, 3200 to 320, 3264 to 320, 3328 to 256, 3392 to 256, 3456 to 256, 3520 to 256,
        3584 to 256, 3648 to 256, 3712 to 256, 3776 to 256, 3840 to 256, 3904 to 256, 3968 to 256, 4032 to 256,
        4096 to 256,
    )

    const val PRECISE_COST = 5
    const val VIBE_COST = 2
    const val MAX = 4
    var cacheDir: String? = null

    fun supportsVibe(m: String) = m.startsWith("nai-diffusion-4")
    fun supportsPrecise(m: String) = m.startsWith("nai-diffusion-4-5") || m.startsWith("nai-diffusion-5")
    fun isV5(m: String) = m.startsWith("nai-diffusion-5")

    /** base_caption NovelAI expects. V5 adds Outfit ("costume") and "Prefer same outfit": on for Character →
     *  character_mainoutfit; off for Character & Style → character&style_anyoutfit. V4.5 has no outfits (null). */
    fun caption(kind: String, preferOutfit: Boolean, v5: Boolean): String? = when {
        !v5 -> if (kind == "costume") null else kind
        kind == "character" && preferOutfit -> "character_mainoutfit"
        kind == "character&style" && !preferOutfit -> "character&style_anyoutfit"
        else -> kind
    }

    fun bucket(w: Int, h: Int): Pair<Int, Int> {
        val t = kotlin.math.ln(w.toDouble() / h)
        return V5_BUCKETS.minBy { kotlin.math.abs(t - kotlin.math.ln(it.first.toDouble() / it.second)) }
    }

    data class Prepared(val precise: String, val v5: String, val vibe: String, val w: Int, val h: Int)

    /** V4.5 letterboxed onto a canvas; V5 cover-cropped to its bucket; Vibe Transfer at most 1536 px. */
    fun prepare(bytes: ByteArray): Prepared {
        val (w, h) = Img.size(bytes) ?: throw ApiError("That file couldn't be read as an image.")
        val (cw, ch) = CANVASES.minBy { kotlin.math.abs(it.first.toDouble() / it.second - w.toDouble() / h) }
        val (bw, bh) = bucket(w, h)
        return Prepared(B64.encode(Img.letterboxPng(bytes, cw, ch)), B64.encode(Img.coverPng(bytes, bw, bh)),
            B64.encode(Img.fitPng(bytes, 1536)), w, h)
    }

    private fun key(b64: String, info: Double, model: String): String =
        "${sha256Hex(b64.encodeToByteArray()).take(32)}_${round2(info)}_$model"
    private fun file(b64: String, info: Double, model: String) = cacheDir?.let { "$it/${key(b64, info, model)}.vibe".toPath() }
    fun isCached(b64: String, info: Double, model: String) = file(b64, info, model)?.let { fileSystem.exists(it) } ?: false

    suspend fun encodeVibe(token: String, b64: String, info: Double, model: String): String {
        val f = file(b64, info, model)
        if (f != null && fileSystem.exists(f)) return fileSystem.read(f) { readUtf8() }.trim()
        val body = buildJsonObject { put("image", b64); put("information_extracted", round2(info)); put("model", model) }
        val raw = Http.postJson("${NovelAI.imageBase}/ai/encode-vibe", token, body, "*/*").bytes
        if (raw.isEmpty() || raw[0] == '{'.code.toByte()) throw ApiError("NovelAI didn't return a vibe encoding.")
        val enc = B64.encode(raw)
        if (f != null) { f.parent?.let { fileSystem.createDirectories(it) }; fileSystem.write(f) { writeUtf8(enc) } }
        return enc
    }

    /** Precise: caption + secondary strength (1 − fidelity on V4.5, 0 on V5). Vibe: second = information extracted. */
    data class Item(val image: String, val type: String, val strength: Double, val second: Double)

    /** Returns the payload with reference fields added. Encodes vibes (network), so call off the main thread. */
    suspend fun attach(payload: JsonObject, mode: String, items: List<Item>, token: String, progress: (String) -> Unit): JsonObject {
        if (items.isEmpty()) return payload
        val model = payload.str("model") ?: ""
        val p = payload["parameters"]!!.jsonObject.toMutableMap()
        fun r2(d: Double) = JsonPrimitive(round2(d))
        if (mode == "precise") {
            p["director_reference_images"] = JsonArray(items.map { JsonPrimitive(it.image) })
            p["director_reference_descriptions"] = buildJsonArray {
                items.forEach { add(buildJsonObject {
                    putJsonObject("caption") { put("base_caption", it.type); putJsonArray("char_captions") {} }
                    put("legacy_uc", false)
                }) }
            }
            p["director_reference_information_extracted"] = JsonArray(items.map { JsonPrimitive(1.0) })
            p["director_reference_strength_values"] = JsonArray(items.map { r2(it.strength) })
            p["director_reference_secondary_strength_values"] = JsonArray(items.map { r2(it.second) })
        } else {
            val enc = items.mapIndexed { n, it ->
                if (!isCached(it.image, it.second, model)) progress("Encoding vibe ${n + 1} of ${items.size} (2 Anlas, once)…")
                JsonPrimitive(encodeVibe(token, it.image, it.second, model))
            }
            p["reference_image_multiple"] = JsonArray(enc)
            p["reference_strength_multiple"] = JsonArray(items.map { r2(it.strength) })
            p["normalize_reference_strength_multiple"] = JsonPrimitive(true)
        }
        return JsonObject(payload.toMutableMap().apply { put("parameters", JsonObject(p)) })
    }

    /** Adds what references cost to a NovelAI estimate. */
    fun adjust(e: NovelAI.Estimate, mode: String, count: Int, newVibes: Int, images: Int): NovelAI.Estimate {
        if (count == 0) return e
        val extra: Int; val why: String
        if (mode == "precise") {
            extra = PRECISE_COST * count * images
            why = "Precise Reference adds about $PRECISE_COST Anlas per image for each reference, even with Opus."
        } else {
            extra = VIBE_COST * newVibes
            why = if (extra > 0) "$newVibes new vibe(s) to encode at $VIBE_COST Anlas each, once." else "Vibes already encoded: no extra cost."
        }
        if (extra == 0) return e.copy(detail = e.detail + "\n\n" + why)
        val total = e.total + extra
        return NovelAI.Estimate(e.per, total, false, "$total Anlas", e.detail + "\n\n" + why)
    }
}

// ---------------------------------------------------------------------------- Local engine (ComfyUI)

object Comfy {
    const val PREFIX = "local:"
    const val DEFAULT_URL = "http://192.168.1.2:8188"
    const val QUALITY = "masterpiece, best quality, very aesthetic, absurdres"
    const val UC = "lowres, bad anatomy, bad hands, text, error, missing fingers, extra digit, fewer digits, " +
        "cropped, worst quality, low quality, jpeg artifacts, signature, watermark, blurry"
    private val SAMPLERS = mapOf("k_euler_ancestral" to "euler_ancestral", "k_euler" to "euler",
        "k_dpmpp_2s_ancestral" to "dpmpp_2s_ancestral", "k_dpmpp_2m" to "dpmpp_2m", "k_dpmpp_2m_sde" to "dpmpp_2m_sde",
        "k_dpmpp_sde" to "dpmpp_sde", "ddim_v3" to "ddim")
    private val SCHEDULES = mapOf("karras" to "karras", "native" to "normal", "exponential" to "exponential", "polyexponential" to "karras")

    fun isLocal(m: String?) = m?.startsWith(PREFIX) == true
    fun displayName(f: String) = f.replace('\\', '/').substringAfterLast('/').let { if ('.' in it) it.substringBeforeLast('.') else it }
    fun url(base: String): String = base.trim().trimEnd('/').ifEmpty { DEFAULT_URL }.let { if (it.startsWith("http")) it else "http://$it" }

    private suspend fun call(base: String, path: String, body: Any? = null): ByteArray {
        val r = try {
            Http.call(if (body != null) HttpMethod.Post else HttpMethod.Get, url(base) + path, accept = "*/*", body = body, raw = true)
        } catch (e: ApiError) {
            throw ApiError("Couldn't reach ComfyUI at ${url(base)} (${e.message?.removePrefix("Network error: ")}). " +
                "Is it running with --listen, and is this device on the same network?")
        }
        if (r.code !in 200..299) {
            val txt = r.text.take(500)
            val msg = try {
                val o = JSON.parseToJsonElement(txt)
                (o.obj("error")?.str("message") ?: txt) + (o.obj("node_errors")?.values?.flatMap { ne ->
                    (ne.arr("errors") ?: JsonArray(emptyList())).map { e -> "${e.str("message")} (${e.str("details")})" }
                }?.takeIf { l -> l.isNotEmpty() }?.joinToString("; ", " — ") ?: "")
            } catch (_: Exception) { txt }
            throw ApiError("ComfyUI: HTTP ${r.code} $msg".trim())
        }
        return r.bytes
    }
    private suspend fun json(base: String, path: String, body: JsonElement? = null): JsonElement =
        try { JSON.parseToJsonElement(call(base, path, body).decodeToString()) }
        catch (e: ApiError) { throw e } catch (e: Exception) { throw ApiError("ComfyUI returned something that isn't JSON — is that address really ComfyUI?") }

    data class Models(val checkpoints: List<String>, val loras: List<String>)

    suspend fun models(base: String): Models {
        suspend fun options(node: String, field: String): List<String> {
            val spec = json(base, "/object_info/$node").obj(node).obj("input").obj("required").arr(field) ?: return emptyList()
            val first = spec.getOrNull(0)
            if (first is JsonArray) return first.map { (it as JsonPrimitive).content }
            if (first is JsonPrimitive && spec.size > 1) return spec[1].arr("options")?.map { (it as JsonPrimitive).content } ?: emptyList()
            return emptyList()
        }
        return Models(options("CheckpointLoaderSimple", "ckpt_name"), options("LoraLoader", "lora_name"))
    }

    data class Lora(val name: String, val strength: Double)

    fun workflow(ckpt: String, loras: List<Lora>, prompt: String, negative: String, w: Int, h: Int, steps: Int, cfg: Double,
                 sampler: String, schedule: String, seed: Long, clipSkip: Int, baseName: String?, denoise: Double): JsonObject {
        fun ref(id: String, i: Int) = buildJsonArray { add(JsonPrimitive(id)); add(JsonPrimitive(i)) }
        fun r2(d: Double) = round2(d)
        val nodes = linkedMapOf<String, JsonElement>()
        nodes["1"] = buildJsonObject { put("class_type", "CheckpointLoaderSimple"); putJsonObject("inputs") { put("ckpt_name", ckpt) } }
        var model = ref("1", 0); var clip = ref("1", 1)
        loras.filter { it.name.isNotBlank() }.forEachIndexed { i, l ->
            val id = (100 + i).toString(); val m = model; val c = clip
            nodes[id] = buildJsonObject { put("class_type", "LoraLoader"); putJsonObject("inputs") {
                put("lora_name", l.name); put("strength_model", r2(l.strength)); put("strength_clip", r2(l.strength)); put("model", m); put("clip", c) } }
            model = ref(id, 0); clip = ref(id, 1)
        }
        val c = clip
        nodes["2"] = buildJsonObject { put("class_type", "CLIPSetLastLayer"); putJsonObject("inputs") { put("stop_at_clip_layer", -maxOf(1, clipSkip)); put("clip", c) } }
        nodes["3"] = buildJsonObject { put("class_type", "CLIPTextEncode"); putJsonObject("inputs") { put("text", prompt); put("clip", ref("2", 0)) } }
        nodes["4"] = buildJsonObject { put("class_type", "CLIPTextEncode"); putJsonObject("inputs") { put("text", negative); put("clip", ref("2", 0)) } }
        if (baseName != null) {
            nodes["5"] = buildJsonObject { put("class_type", "LoadImage"); putJsonObject("inputs") { put("image", baseName) } }
            nodes["6"] = buildJsonObject { put("class_type", "VAEEncode"); putJsonObject("inputs") { put("pixels", ref("5", 0)); put("vae", ref("1", 2)) } }
        } else nodes["6"] = buildJsonObject { put("class_type", "EmptyLatentImage"); putJsonObject("inputs") { put("width", w); put("height", h); put("batch_size", 1) } }
        val m = model
        nodes["7"] = buildJsonObject { put("class_type", "KSampler"); putJsonObject("inputs") {
            put("seed", seed); put("steps", steps); put("cfg", r2(cfg)); put("sampler_name", SAMPLERS[sampler] ?: sampler)
            put("scheduler", SCHEDULES[schedule] ?: schedule); put("denoise", if (baseName != null) r2(denoise) else 1.0)
            put("model", m); put("positive", ref("3", 0)); put("negative", ref("4", 0)); put("latent_image", ref("6", 0)) } }
        nodes["8"] = buildJsonObject { put("class_type", "VAEDecode"); putJsonObject("inputs") { put("samples", ref("7", 0)); put("vae", ref("1", 2)) } }
        nodes["9"] = buildJsonObject { put("class_type", "SaveImage"); putJsonObject("inputs") { put("filename_prefix", "Geraet"); put("images", ref("8", 0)) } }
        return JsonObject(nodes)
    }

    fun withBaseName(wf: JsonObject, name: String): JsonObject {
        val n5 = wf["5"]?.jsonObject ?: return wf
        val inputs = JsonObject(n5["inputs"]!!.jsonObject + ("image" to JsonPrimitive(name)))
        return JsonObject(wf + ("5" to JsonObject(n5 + ("inputs" to inputs))))
    }

    suspend fun upload(base: String, png: ByteArray): String {
        val body = MultiPartFormDataContent(formData {
            append("image", png, Headers.build {
                append(HttpHeaders.ContentType, "image/png"); append(HttpHeaders.ContentDisposition, "filename=\"geraet_base.png\"")
            })
            append("overwrite", "true")
        })
        val res = JSON.parseToJsonElement(call(base, "/upload/image", body).decodeToString())
        val name = res.str("name") ?: throw ApiError("ComfyUI didn't accept the base image.")
        val sub = res.str("subfolder") ?: ""
        return if (sub.isNotEmpty()) "$sub/$name" else name
    }

    private sealed class Ev { class Text(val s: String) : Ev(); class Bin(val b: ByteArray) : Ev(); object Closed : Ev() }

    /** Queues the job, streams previews over the websocket, returns the saved image(s). Empty if cancelled. */
    suspend fun run(base: String, wf: JsonObject, cancelled: () -> Boolean, onPreview: (ByteArray, Int, Int) -> Unit,
                    onProgress: (Int, Int) -> Unit): List<ByteArray> = coroutineScope {
        val clientId = hex(randomBytes(16))
        val events = Channel<Ev>(Channel.UNLIMITED)
        var wsOpen = true
        val wsJob = launch {
            try {
                Http.client.webSocket(url(base).replaceFirst("http", "ws") + "/ws?clientId=$clientId") {
                    for (frame in incoming) when (frame) {
                        is Frame.Text -> events.send(Ev.Text(frame.readText()))
                        is Frame.Binary -> events.send(Ev.Bin(frame.readBytes()))
                        else -> {}
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {}
            events.send(Ev.Closed)
        }
        try {
            delay(200)   // let the socket register before the job starts
            val res = json(base, "/prompt", buildJsonObject { put("prompt", wf); put("client_id", clientId) })
            val pid = res.str("prompt_id") ?: throw ApiError("ComfyUI didn't queue the job.")
            var total = wf.obj("7").obj("inputs")?.get("steps")?.toString()?.toIntOrNull() ?: 1
            var step = 0
            val deadline = nowMs() + 30 * 60_000
            loop@ while (nowMs() < deadline) {
                if (cancelled()) {
                    try { call(base, "/interrupt", "{}") } catch (_: ApiError) {}
                    return@coroutineScope emptyList()
                }
                val ev = if (wsOpen) withTimeoutOrNull(1000) { events.receive() } else { delay(1000); null }
                when (ev) {
                    is Ev.Bin -> if (ev.b.size > 8 && ev.b[3].toInt() == 1) onPreview(ev.b.copyOfRange(8, ev.b.size), maxOf(step, 1), total)
                    is Ev.Text -> {
                        val msg = try { JSON.parseToJsonElement(ev.s) } catch (_: Exception) { null } ?: continue@loop
                        val d = msg.obj("data")
                        val p = d.str("prompt_id")
                        if (p != null && p != pid) continue@loop
                        when (msg.str("type")) {
                            "progress" -> { step = d.num("value")?.toInt() ?: step; total = d.num("max")?.toInt() ?: total; onProgress(step, total) }
                            "execution_error" -> throw ApiError("ComfyUI: " + (d.str("exception_message") ?: "the job failed"))
                            "execution_interrupted" -> return@coroutineScope emptyList()
                            "execution_success" -> break@loop
                            "executing" -> if (d?.get("node") == null || d["node"] is kotlinx.serialization.json.JsonNull) break@loop
                        }
                        continue@loop
                    }
                    is Ev.Closed -> wsOpen = false
                    null -> {}
                }
                if (!wsOpen || ev == null) {
                    val h = json(base, "/history/$pid").obj(pid)
                    if (h != null && (h.obj("status")?.get("completed")?.toString() == "true" || h.obj("outputs")?.isNotEmpty() == true)) break
                }
            }
            val h = json(base, "/history/$pid").obj(pid) ?: throw ApiError("ComfyUI lost the job.")
            val out = mutableListOf<ByteArray>()
            h.obj("outputs")?.values?.forEach { node ->
                node.arr("images")?.forEach { im ->
                    if ((im.str("type") ?: "output") == "output") {
                        val q = "filename=" + (im.str("filename") ?: "").encodeURLParameter() + "&subfolder=" +
                            (im.str("subfolder") ?: "").encodeURLParameter() + "&type=output"
                        out += call(base, "/view?$q")
                    }
                }
            }
            if (out.isEmpty()) throw ApiError("ComfyUI finished without returning an image.")
            out
        } finally { wsJob.cancel() }
    }
}

class LocalEngine(private val app: AppState) {
    var enabled by mutableStateOf(app.prefs.bool("comfy_enabled", false))
    var url by mutableStateOf(app.prefs.str("comfy_url", Comfy.DEFAULT_URL))
    var checkpoints by mutableStateOf<List<String>>(emptyList())
    var loras by mutableStateOf<List<String>>(emptyList())
    var message by mutableStateOf("")

    fun save() { app.save("comfy_enabled", enabled); app.save("comfy_url", url.trim()) }

    fun refresh(quiet: Boolean = true) {
        if (!enabled) { checkpoints = emptyList(); return }
        if (!quiet) message = "Connecting…"
        app.run("Local engine", { Comfy.models(url) }, onOk = { m ->
            checkpoints = m.checkpoints; loras = m.loras
            message = "Connected — ${m.checkpoints.size} checkpoint(s), ${m.loras.size} LoRA(s)."
            if (!quiet) app.flash(message)
        }, onFail = { e -> message = "Not connected: $e"; if (!quiet) app.error("Local engine", e) })
    }
}

@Composable
fun LocalSettings(app: AppState) {
    val le = app.local
    Section("Local engine (ComfyUI)") {
        Dim("Use your own checkpoints with Civitai LoRAs, PixAI-style, through ComfyUI on your PC. Start ComfyUI with " +
            "--listen, then enter the PC's address here. Local checkpoints appear in the Images model list as “Local · …”. No Anlas used. " +
            "Download LoRAs with the desktop app's Browse Civitai, or put them in ComfyUI's models/loras folder.")
        CheckRow("Use the local engine", le.enabled) { le.enabled = it; le.save(); le.refresh(quiet = false) }
        Field(le.url, { le.url = it }, label = "ComfyUI address", placeholder = "http://192.168.1.20:8188",
            keyboard = androidx.compose.ui.text.input.KeyboardType.Uri)
        ButtonRow { GhostButton("Save & test", { le.save(); le.refresh(quiet = false) }, Modifier.weight(1f), enabled = le.enabled) }
        if (le.message.isNotEmpty()) Dim(le.message)
    }
}

/** A NovelAI reference image on Android. */
class RefItem(val bytes: ByteArray, val source: String) {
    val prepared = Refs.prepare(bytes)
    val thumb = Storage.imageBitmap(bytes)
    var type by mutableStateOf("character&style")
    var strength by mutableStateOf(1f)
    var second by mutableStateOf(1f)
    /** V5 "Prefer same outfit"; null = default (on for Character & Style, off for Character). */
    var preferOutfit by mutableStateOf<Boolean?>(null)
    var mode = ""
    fun applyMode(m: String) {
        if (m == mode) return
        mode = m; strength = if (m == "precise") 1f else 0.6f; second = 1f
    }
    fun prefer(): Boolean = preferOutfit ?: (type == "character&style")
    /** The reference for this model, or null if the model can't use it (Outfit on V4.5). */
    fun item(model: String): Refs.Item? {
        if (mode != "precise") return Refs.Item(prepared.vibe, type, strength.toDouble(), second.toDouble())
        val v5 = Refs.isV5(model)
        val cap = Refs.caption(type, prefer(), v5) ?: return null
        return Refs.Item(if (v5) prepared.v5 else prepared.precise, cap,
            if (v5) strength.toDouble() else minOf(1f, strength).toDouble(), if (v5) 0.0 else 1.0 - second)
    }
}

class LoraItem(name: String, strength: Float = 0.8f) {
    var name by mutableStateOf(name)
    var strength by mutableStateOf(strength)
}

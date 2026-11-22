package com.thequartzite.geraet

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------------------- NovelAI references

object Refs {
    val TYPES = listOf("Character" to "character", "Style" to "style", "Character & Style" to "character&style")
    private val CANVASES = listOf(1024 to 1536, 1536 to 1024, 1472 to 1472)
    const val PRECISE_COST = 5
    const val VIBE_COST = 2
    const val MAX = 4
    var cacheDir: File? = null

    fun supportsVibe(m: String) = m.startsWith("nai-diffusion-4")
    fun supportsPrecise(m: String) = m.startsWith("nai-diffusion-4-5")

    data class Prepared(val precise: String, val vibe: String, val w: Int, val h: Int)

    private fun b64png(b: Bitmap): String = Base64.encodeToString(
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Base64.NO_WRAP)

    /** Precise Reference letterboxed onto one of NovelAI's canvases; Vibe Transfer at most 1536 px. */
    fun prepare(bytes: ByteArray): Prepared {
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw ApiError("That file couldn't be read as an image.")
        val w = src.width; val h = src.height
        val (cw, ch) = CANVASES.minBy { Math.abs(it.first.toDouble() / it.second - w.toDouble() / h) }
        val f = minOf(cw.toFloat() / w, ch.toFloat() / h)
        val sw = maxOf(1, (w * f).toInt()); val sh = maxOf(1, (h * f).toInt())
        val canvas = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt()) }
        Canvas(canvas).drawBitmap(Bitmap.createScaledBitmap(src, sw, sh, true), ((cw - sw) / 2).toFloat(), ((ch - sh) / 2).toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.setHasAlpha(false)
        val vf = minOf(1f, 1536f / maxOf(w, h))
        val vibe = if (vf < 1f) Bitmap.createScaledBitmap(src, (w * vf).toInt(), (h * vf).toInt(), true) else src
        return Prepared(b64png(canvas), b64png(vibe), w, h)
    }

    private fun key(b64: String, info: Double, model: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest(b64.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        return "${h}_${Math.round(info * 100) / 100.0}_$model"
    }
    fun isCached(b64: String, info: Double, model: String) = cacheDir?.let { File(it, key(b64, info, model) + ".vibe").exists() } ?: false

    fun encodeVibe(token: String, b64: String, info: Double, model: String): String {
        val f = cacheDir?.let { File(it, key(b64, info, model) + ".vibe") }
        if (f != null && f.exists()) return f.readText().trim()
        val body = buildJsonObject { put("image", b64); put("information_extracted", Math.round(info * 100) / 100.0); put("model", model) }
        val raw = Http.postJson("${NovelAI.imageBase}/ai/encode-vibe", token, body, "*/*").use { it.body?.bytes() ?: ByteArray(0) }
        if (raw.isEmpty() || raw[0] == '{'.code.toByte()) throw ApiError("NovelAI didn't return a vibe encoding.")
        val enc = Base64.encodeToString(raw, Base64.NO_WRAP)
        f?.let { it.parentFile?.mkdirs(); it.writeText(enc) }
        return enc
    }

    data class Item(val image: String, val type: String, val strength: Double, val second: Double)

    /** Returns the payload with reference fields added. Encodes vibes (network), so call off the main thread. */
    fun attach(payload: JsonObject, mode: String, items: List<Item>, token: String, progress: (String) -> Unit): JsonObject {
        if (items.isEmpty()) return payload
        val model = payload.str("model") ?: ""
        val p = payload["parameters"]!!.jsonObject.toMutableMap()
        fun r2(d: Double) = JsonPrimitive(Math.round(d * 100) / 100.0)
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
            p["director_reference_secondary_strength_values"] = JsonArray(items.map { r2(1.0 - it.second) })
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

    private fun call(base: String, path: String, body: okhttp3.RequestBody? = null, timeout: Long = 30): ByteArray {
        val b = Request.Builder().url(url(base) + path).header("User-Agent", Http.userAgent())
        if (body != null) b.post(body)
        val client = Http.client.newBuilder().readTimeout(timeout, TimeUnit.SECONDS).build()
        val resp = try { client.newCall(b.build()).execute() } catch (e: java.io.IOException) {
            throw ApiError("Couldn't reach ComfyUI at ${url(base)} (${e.message}). Is it running with --listen, " +
                "and is this device on the same network?")
        }
        resp.use {
            val bytes = it.body?.bytes() ?: ByteArray(0)
            if (!it.isSuccessful) {
                val txt = String(bytes).take(500)
                val msg = try {
                    val o = JSON.parseToJsonElement(txt)
                    (o.obj("error")?.str("message") ?: txt) + (o.obj("node_errors")?.values?.flatMap { ne ->
                        (ne.arr("errors") ?: JsonArray(emptyList())).map { e -> "${e.str("message")} (${e.str("details")})" }
                    }?.takeIf { l -> l.isNotEmpty() }?.joinToString("; ", " — ") ?: "")
                } catch (_: Exception) { txt }
                throw ApiError("ComfyUI: HTTP ${it.code} $msg".trim())
            }
            return bytes
        }
    }
    private fun json(base: String, path: String, body: JsonElement? = null, timeout: Long = 30): JsonElement =
        try { JSON.parseToJsonElement(String(call(base, path, body?.toString()?.toRequestBody(JSON_MEDIA), timeout))) }
        catch (e: ApiError) { throw e } catch (e: Exception) { throw ApiError("ComfyUI returned something that isn't JSON — is that address really ComfyUI?") }

    data class Models(val checkpoints: List<String>, val loras: List<String>)

    fun models(base: String): Models {
        fun options(node: String, field: String): List<String> {
            val spec = json(base, "/object_info/$node", timeout = 15).obj(node).obj("input").obj("required").arr(field) ?: return emptyList()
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
        fun r2(d: Double) = Math.round(d * 100) / 100.0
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

    fun upload(base: String, png: ByteArray): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("image", "geraet_base.png", png.toRequestBody("image/png".toMediaType()))
            .addFormDataPart("overwrite", "true").build()
        val res = JSON.parseToJsonElement(String(call(base, "/upload/image", body, 120)))
        val name = res.str("name") ?: throw ApiError("ComfyUI didn't accept the base image.")
        val sub = res.str("subfolder") ?: ""
        return if (sub.isNotEmpty()) "$sub/$name" else name
    }

    private sealed class Ev { class Text(val s: String) : Ev(); class Bin(val b: ByteArray) : Ev(); object Closed : Ev() }

    /** Queues the job, streams previews over the websocket, returns the saved image(s). Empty if cancelled. */
    fun run(base: String, wf: JsonObject, cancelled: () -> Boolean, onPreview: (ByteArray, Int, Int) -> Unit,
            onProgress: (Int, Int) -> Unit): List<ByteArray> {
        val clientId = UUID.randomUUID().toString().replace("-", "")
        val events = LinkedBlockingQueue<Ev>()
        var ws: WebSocket? = try {
            Http.client.newWebSocket(Request.Builder().url(url(base).replaceFirst("http", "ws") + "/ws?clientId=$clientId").build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) { events.add(Ev.Text(text)) }
                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) { events.add(Ev.Bin(bytes.toByteArray())) }
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { events.add(Ev.Closed) }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { events.add(Ev.Closed) }
                })
        } catch (_: Exception) { null }
        try {
            Thread.sleep(150)   // let the socket register before the job starts
            val res = json(base, "/prompt", buildJsonObject { put("prompt", wf); put("client_id", clientId) })
            val pid = res.str("prompt_id") ?: throw ApiError("ComfyUI didn't queue the job.")
            var total = wf.obj("7").obj("inputs")?.get("steps")?.toString()?.toIntOrNull() ?: 1
            var step = 0
            val deadline = System.currentTimeMillis() + 30 * 60_000
            loop@ while (System.currentTimeMillis() < deadline) {
                if (cancelled()) {
                    try { call(base, "/interrupt", "{}".toRequestBody(JSON_MEDIA), 5) } catch (_: ApiError) {}
                    return emptyList()
                }
                val ev = if (ws != null) events.poll(1, TimeUnit.SECONDS) else { Thread.sleep(1000); null }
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
                            "execution_interrupted" -> return emptyList()
                            "execution_success" -> break@loop
                            "executing" -> if (d?.get("node") == null || d["node"] is kotlinx.serialization.json.JsonNull) break@loop
                        }
                        continue@loop
                    }
                    is Ev.Closed -> ws = null
                    null -> {}
                }
                if (ws == null || ev == null) {
                    val h = json(base, "/history/$pid", timeout = 15).obj(pid)
                    if (h != null && (h.obj("status")?.get("completed")?.toString() == "true" || h.obj("outputs")?.isNotEmpty() == true)) break
                }
            }
            val h = json(base, "/history/$pid").obj(pid) ?: throw ApiError("ComfyUI lost the job.")
            val out = mutableListOf<ByteArray>()
            h.obj("outputs")?.values?.forEach { node ->
                node.arr("images")?.forEach { im ->
                    if ((im.str("type") ?: "output") == "output") {
                        val q = "filename=" + URLEncoder.encode(im.str("filename"), "UTF-8") + "&subfolder=" +
                            URLEncoder.encode(im.str("subfolder") ?: "", "UTF-8") + "&type=output"
                        out += call(base, "/view?$q", timeout = 120)
                    }
                }
            }
            if (out.isEmpty()) throw ApiError("ComfyUI finished without returning an image.")
            return out
        } finally { ws?.close(1000, null) }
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
    var mode = ""
    fun applyMode(m: String) {
        if (m == mode) return
        mode = m; strength = if (m == "precise") 1f else 0.6f; second = 1f
    }
    fun item() = Refs.Item(if (mode == "precise") prepared.precise else prepared.vibe, type, strength.toDouble(), second.toDouble())
}

class LoraItem(name: String, strength: Float = 0.8f) {
    var name by mutableStateOf(name)
    var strength by mutableStateOf(strength)
}

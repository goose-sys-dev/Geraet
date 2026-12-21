package com.thequartzite.turncoat

import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

object NovelAI {
    var imageBase = "https://image.novelai.net"
    var textBase = "https://text.novelai.net"

    val imageModels = listOf(
        "NAI Diffusion V5 Curated" to "nai-diffusion-5-curated",
        "NAI Diffusion V5 Full" to "nai-diffusion-5-full",
        "NAI Diffusion V4.5 Full" to "nai-diffusion-4-5-full",
        "NAI Diffusion V4.5 Curated" to "nai-diffusion-4-5-curated",
        "NAI Diffusion V4 Full" to "nai-diffusion-4-full",
        "NAI Diffusion V4 Curated" to "nai-diffusion-4-curated-preview",
        "NAI Diffusion Anime V3" to "nai-diffusion-3",
        "NAI Diffusion Furry V3" to "nai-diffusion-furry-3",
    )
    val samplers = listOf(
        "Euler Ancestral" to "k_euler_ancestral", "Euler" to "k_euler",
        "DPM++ 2S Ancestral" to "k_dpmpp_2s_ancestral", "DPM++ 2M" to "k_dpmpp_2m",
        "DPM++ 2M SDE" to "k_dpmpp_2m_sde", "DPM++ SDE" to "k_dpmpp_sde", "DDIM (V3 only)" to "ddim_v3",
    )
    val schedules = listOf("karras", "native", "exponential", "polyexponential")
    val sizePresets = listOf(
        Triple("Portrait", 832, 1216), Triple("Landscape", 1216, 832), Triple("Square", 1024, 1024),
        Triple("Small portrait", 512, 768), Triple("Small landscape", 768, 512),
        Triple("Large portrait", 1024, 1536), Triple("Large landscape", 1536, 1024),
    )
    const val QUALITY_V4 = "very aesthetic, masterpiece, no text"
    const val QUALITY_V3 = "best quality, amazing quality, very aesthetic, absurdres"
    const val UC_V4 = "lowres, artistic error, film grain, scan artifacts, worst quality, bad quality, " +
        "jpeg artifacts, very displeasing, chromatic aberration, dithering, halftone, " +
        "screentone, multiple views, logo, too many watermarks, negative space, blank page"
    const val UC_V3 = "lowres, bad anatomy, bad hands, text, error, missing fingers, extra digit, " +
        "fewer digits, cropped, worst quality, low quality, normal quality, jpeg artifacts, " +
        "signature, watermark, username, blurry"
    val tiers = mapOf(0 to "Paper (free)", 1 to "Tablet", 2 to "Scroll", 3 to "Opus")
    val fallbackTextModels = listOf("glm-4-6", "glm-4-5")
    const val OPUS_FREE_PIXELS = 1024 * 1024
    const val OPUS_FREE_STEPS = 28

    fun isV4Plus(model: String) = model.startsWith("nai-diffusion-4") || model.startsWith("nai-diffusion-5")

    // ---- account ------------------------------------------------------------
    data class Account(val tier: Int, val active: Boolean, val anlas: Int, val v5Percent: Double?, val v5Negative: Boolean)

    suspend fun account(token: String): Account {
        val sub = Http.getJson("$imageBase/user/subscription", token)
        val steps = sub.obj("trainingStepsLeft")
        val anlas = (steps.num("fixedTrainingStepsLeft") ?: 0.0) + (steps.num("purchasedTrainingSteps") ?: 0.0)
        val usage = sub.obj("usage")
        return Account(
            tier = sub.num("tier")?.toInt() ?: 0,
            active = sub.str("active")?.toBooleanStrictOrNull() ?: true,
            anlas = anlas.toInt(),
            v5Percent = usage.num("percent"),
            v5Negative = usage.str("isNegative")?.toBooleanStrictOrNull() ?: false,
        )
    }

    suspend fun textModels(token: String): List<String> {
        val o = Http.getJson("$textBase/oa/v1/models", token)
        val ids = (o.arr("data") ?: JsonArray(emptyList())).mapNotNull { it.str("id") }
        return ids.ifEmpty { fallbackTextModels }
    }

    // ---- tags ---------------------------------------------------------------
    data class Tag(val tag: String, val count: Int? = null, val confidence: Double? = null)

    suspend fun suggestTags(token: String, model: String, prompt: String): List<Tag> {
        val q = "model=" + model.encodeURLParameter() + "&prompt=" + prompt.encodeURLParameter()
        val o = Http.getJson("$imageBase/ai/generate-image/suggest-tags?$q", token)
        return (o.arr("tags") ?: JsonArray(emptyList())).mapNotNull {
            val t = it.str("tag") ?: return@mapNotNull null
            Tag(t, it.num("count")?.toInt(), it.num("confidence"))
        }
    }

    // ---- cost ---------------------------------------------------------------
    fun anlasPerImage(model: String, w: Int, h: Int, steps: Int, strength: Double = 1.0): Int {
        val area = w.toDouble() * h
        val stepFactor = if (model.endsWith("-medium")) 1 / 1.06521739 else 1.0
        val base = ceil(2.951823174884865e-6 * area + 5.753298233447344e-7 * area * steps * stepFactor)
        return max(ceil(base * strength).toInt(), 2)
    }

    data class Estimate(val per: Int, val total: Int, val free: Boolean, val label: String, val detail: String)

    fun estimate(model: String, w: Int, h: Int, steps: Int, count: Int, acct: Account?, i2iStrength: Double?): Estimate {
        val i2i = i2iStrength != null
        val per = anlasPerImage(model, w, h, steps, i2iStrength ?: 1.0)
        val opus = acct != null && acct.tier == 3 && acct.active
        val within = w * h <= OPUS_FREE_PIXELS && steps <= OPUS_FREE_STEPS
        val v5 = model.startsWith("nai-diffusion-5")
        val v5Out = v5 && acct != null && (acct.v5Negative || (acct.v5Percent != null && acct.v5Percent <= 0))
        val free = opus && within && !v5Out && !i2i
        val total = if (free) 0 else per * count
        return if (free) {
            val pct = acct?.v5Percent
            val label = if (v5 && pct != null) "Free (${pct.toInt()}% of V5 left)" else "Free"
            Estimate(per, 0, true, label, "Free with Opus: ${w}×$h, $steps steps, one image per request.\n(Without Opus: $per Anlas per image.)")
        } else {
            val reasons = mutableListOf<String>()
            if (i2i) reasons += "img2img always costs Anlas (scales with strength)"
            if (acct == null) reasons += "account info not loaded yet"
            else if (!opus) reasons += "Opus free generation needs an active Opus subscription"
            if (opus && !within && !i2i) reasons += "over Opus free limits (1024×1024 pixels' worth, 28 steps)"
            if (opus && v5Out) reasons += "V5 Opus allowance used up for now"
            val label = if (count == 1) "$per Anlas" else "$count × $per = $total Anlas"
            Estimate(per, total, false, label, "About $per Anlas per image at ${w}×$h, $steps steps." +
                (if (reasons.isNotEmpty()) "\nNot free: " + reasons.joinToString("; ") + "." else ""))
        }
    }

    /** Width, height, steps actually sent (Opus free-limit caps applied when asked). */
    fun effective(w0: Int, h0: Int, steps0: Int, opusFree: Boolean): Triple<Int, Int, Int> {
        var w = w0 / 64 * 64
        var h = h0 / 64 * 64
        var steps = steps0
        if (opusFree) {
            if (w * h > OPUS_FREE_PIXELS) {
                val f = sqrt(OPUS_FREE_PIXELS.toDouble() / (w * h))
                w = max(64, (w * f).toInt() / 64 * 64)
                h = max(64, (h * f).toInt() / 64 * 64)
            }
            steps = minOf(steps, OPUS_FREE_STEPS)
        }
        return Triple(max(64, w), max(64, h), steps)
    }

    // ---- image request ------------------------------------------------------
    data class Character(val prompt: String, val uc: String)
    data class Base(val pngBase64: String, val strength: Double, val noise: Double)

    fun imagePayload(
        model: String, prompt: String, negative: String, width: Int, height: Int, steps: Int,
        scale: Double, cfgRescale: Double, sampler: String, schedule: String, seed: Long,
        varietyBoost: Boolean, characters: List<Character>, base: Base? = null,
    ): JsonObject {
        val chars = characters.filter { it.prompt.isNotBlank() }
        val v4 = isV4Plus(model)
        val params = buildJsonObject {
            put("params_version", if (model.startsWith("nai-diffusion-5")) 4 else 3)
            put("width", width); put("height", height); put("scale", scale); put("sampler", sampler)
            put("steps", steps); put("n_samples", 1); put("seed", seed); put("extra_noise_seed", seed)
            put("negative_prompt", negative); put("cfg_rescale", cfgRescale); put("noise_schedule", schedule)
            put("prefer_brownian", true); put("legacy", false); put("legacy_v3_extend", false)
            put("add_original_image", true); put("dynamic_thresholding", false); put("controlnet_strength", 1)
            if (varietyBoost) {
                if ("4-5" in model) put("skip_cfg_above_sigma", 58)
                else if (model.startsWith("nai-diffusion-4")) put("skip_cfg_above_sigma", 19)
            }
            if (v4) {
                put("legacy_uc", false); put("use_coords", false)
                putJsonArray("characterPrompts") {
                    chars.forEach { c -> addJsonObject {
                        put("prompt", c.prompt); put("uc", c.uc)
                        putJsonObject("center") { put("x", 0.5); put("y", 0.5) }; put("enabled", true)
                    } }
                }
                putJsonObject("v4_prompt") {
                    putJsonObject("caption") {
                        put("base_caption", prompt)
                        putJsonArray("char_captions") { chars.forEach { c -> addJsonObject {
                            put("char_caption", c.prompt)
                            putJsonArray("centers") { addJsonObject { put("x", 0.5); put("y", 0.5) } }
                        } } }
                    }
                    put("use_coords", false); put("use_order", true)
                }
                putJsonObject("v4_negative_prompt") {
                    putJsonObject("caption") {
                        put("base_caption", negative)
                        putJsonArray("char_captions") { chars.forEach { c -> addJsonObject {
                            put("char_caption", c.uc)
                            putJsonArray("centers") { addJsonObject { put("x", 0.5); put("y", 0.5) } }
                        } } }
                    }
                    put("legacy_uc", false)
                }
            } else {
                put("sm", false); put("sm_dyn", false)
            }
            if (base != null) {
                put("image", base.pngBase64)
                put("strength", round2(base.strength))
                put("noise", round2(base.noise))
            }
        }
        return buildJsonObject {
            put("input", prompt); put("model", model)
            put("action", if (base != null) "img2img" else "generate")
            put("parameters", params)
        }
    }

    /** Base images go inside the JSON; if NovelAI refuses that, switch to multipart for the session. */
    var multipartUploads = false

    private fun withParam(payload: JsonObject, key: String, value: JsonPrimitive): JsonObject {
        val params = payload["parameters"]!!.jsonObject
        return JsonObject(payload + ("parameters" to JsonObject(params + (key to value))))
    }

    private fun multipartBody(payload: JsonObject): MultiPartFormDataContent {
        val params = payload["parameters"]!!.jsonObject
        val img = B64.decode(params["image"]!!.jsonPrimitive.content)
        val sent = withParam(payload, "image", JsonPrimitive("image"))
        return MultiPartFormDataContent(formData {
            append("image", img, Headers.build {
                append(HttpHeaders.ContentType, "image/png"); append(HttpHeaders.ContentDisposition, "filename=\"blob\"")
            })
            append("request", sent.toString().encodeToByteArray(), Headers.build {
                append(HttpHeaders.ContentType, "application/json"); append(HttpHeaders.ContentDisposition, "filename=\"blob\"")
            })
        })
    }

    /** Sends a generation request (JSON; multipart if NovelAI won't take the base image inline) and hands the
     *  open response to [block]. */
    private suspend fun <T> openGeneration(url: String, token: String, payload: JsonObject, accept: String,
                                           block: suspend (io.ktor.client.statement.HttpResponse) -> T): T {
        val hasImage = payload["parameters"]?.jsonObject?.get("image") != null
        if (hasImage && multipartUploads) return Http.stream(HttpMethod.Post, url, token, accept, multipartBody(payload), block = block)
        return try {
            Http.stream(HttpMethod.Post, url, token, accept, payload, block = block)
        } catch (e: ApiError) {
            val m = e.message ?: ""
            if (hasImage && (m.startsWith("HTTP 400") || m.startsWith("HTTP 413") || m.startsWith("HTTP 415"))) {
                multipartUploads = true
                Http.stream(HttpMethod.Post, url, token, accept, multipartBody(payload), block = block)
            } else throw e
        }
    }

    fun extractImages(raw: ByteArray): List<ByteArray> {
        if (raw.size > 8 && raw[0] == 0x89.toByte() && raw[1] == 'P'.code.toByte()) return listOf(raw)
        val out = try { unzip(raw) } catch (e: Exception) { emptyList() }
            .filter { (n, _) -> n.lowercase().let { it.endsWith(".png") || it.endsWith(".webp") || it.endsWith(".jpg") } }
        if (out.isEmpty()) throw ApiError("NovelAI returned something that isn't an image: " + raw.take(200).toByteArray().decodeToString())
        return out.sortedBy { it.first }.map { it.second }
    }

    private val NO_STREAM = listOf("HTTP 400", "HTTP 404", "HTTP 405", "HTTP 415", "HTTP 501")
    var liveUnsupported = false

    /**
     * Generates one image. With live=true streams step previews (onPreview(bytes, step, total)).
     * Falls back to the normal endpoint if streaming isn't available. Returns the final image(s), null if cancelled.
     */
    suspend fun generate(token: String, payload: JsonObject, live: Boolean, cancelled: () -> Boolean,
                         onPreview: (ByteArray, Int, Int) -> Unit): List<ByteArray>? {
        if (!live || liveUnsupported) {
            return openGeneration("$imageBase/ai/generate-image", token, payload, "application/x-zip-compressed, image/png, */*") {
                extractImages(it.readRawBytesCompat())
            }
        }
        val body = withParam(payload, "stream", JsonPrimitive("sse"))
        val steps = payload["parameters"]!!.jsonObject["steps"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1
        return try {
            openGeneration("$imageBase/ai/generate-image-stream", token, body, "text/event-stream") { r ->
                if ("event-stream" !in r.ctype()) return@openGeneration extractImages(r.readRawBytesCompat())
                val src = r.channel()
                val finals = mutableListOf<ByteArray>()
                while (true) {
                    if (cancelled()) return@openGeneration null
                    val line = src.line() ?: break
                    if (!line.startsWith("data:")) continue
                    val ev = try { JSON.parseToJsonElement(line.substring(5).trim()) as? JsonObject } catch (_: Exception) { null } ?: continue
                    if (ev["error"] != null || ev.str("event_type") == "error") {
                        throw ApiError("NovelAI stopped the generation: " + (ev.str("error") ?: ev.str("message") ?: "unknown error"))
                    }
                    val data = ev.str("image") ?: continue
                    val img = try { B64.decode(data) } catch (_: Exception) { continue }
                    when (ev.str("event_type")) {
                        "intermediate" -> onPreview(img, (ev.num("step_ix")?.toInt() ?: -1) + 1, ev.num("steps")?.toInt() ?: steps)
                        "final" -> finals += img
                    }
                }
                if (finals.isEmpty()) throw ApiError("The stream ended before the finished image arrived. Try again, or turn off Live preview.")
                finals
            }
        } catch (e: ApiError) {
            if (NO_STREAM.any { (e.message ?: "").startsWith(it) }) {
                liveUnsupported = true
                generate(token, payload, false, cancelled, onPreview)
            } else throw e
        }
    }

    // ---- text -----------------------------------------------------------------
    /** Streams an OpenAI-style completion. chat=true reads choices[0].delta.content. */
    suspend fun streamText(token: String, chat: Boolean, body: JsonObject, cancelled: () -> Boolean,
                           onStatus: (String) -> Unit, onChunk: (String) -> Unit) {
        val url = if (chat) "$textBase/oa/v1/chat/completions" else "$textBase/oa/v1/completions"
        fun extract(o: JsonObject): String {
            val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return ""
            return if (chat) ((choice["delta"] ?: choice["message"]) as? JsonObject).str("content") ?: ""
                   else choice.str("text") ?: ""
        }
        Http.stream(HttpMethod.Post, url, token, "text/event-stream", body) { r ->
            if ("event-stream" !in r.ctype()) {
                val o = JSON.parseToJsonElement(r.readRawBytesCompat().decodeToString()) as? JsonObject ?: return@stream
                extract(o).takeIf { it.isNotEmpty() }?.let(onChunk)
                return@stream
            }
            val src = r.channel()
            var thinking = false
            while (true) {
                if (cancelled()) return@stream
                val line = src.line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substring(5).trim()
                if (data == "[DONE]") break
                val o = try { JSON.parseToJsonElement(data) as? JsonObject } catch (_: Exception) { null } ?: continue
                val err = o["error"]
                if (err != null) throw ApiError((err as? JsonObject).str("message") ?: err.toString())
                if (chat && !thinking) {
                    val delta = ((o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject).obj("delta")
                    if (delta.str("reasoning_content") != null && delta.str("content") == null) {
                        onStatus("Model is thinking…"); thinking = true
                    }
                }
                extract(o).takeIf { it.isNotEmpty() }?.let(onChunk)
            }
        }
    }
}

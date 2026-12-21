package com.thequartzite.turncoat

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


package com.thequartzite.geraet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okio.Path
import okio.Path.Companion.toPath
import kotlin.coroutines.coroutineContext

/** Meshy's REST API: AI 3D models. https://docs.meshy.ai */
object Meshy {
    var base = "https://api.meshy.ai"
    var pollMs = 3000L

    enum class Kind(val label: String, val create: String, val read: String) {
        IMAGE("Image to 3D", "/openapi/v1/image-to-3d", "/openapi/v1/image-to-3d"),
        MULTI("Multi-image to 3D", "/openapi/v1/multi-image-to-3d", "/openapi/v1/multi-image-to-3d"),
        TEXT("Text to 3D", "/openapi/v2/text-to-3d", "/openapi/v2/tasks"),
        RETEXTURE("Retexture", "/openapi/v1/retexture", "/openapi/v1/retexture"),
        REMESH("Remesh", "/openapi/v1/remesh", "/openapi/v1/remesh"),
        RIG("Rig", "/openapi/v1/rigging", "/openapi/v1/rigging"),
        ANIMATE("Animation", "/openapi/v1/animations", "/openapi/v1/animations"),
        MOTION("Text to motion", "/openapi/v1/text-to-motion", "/openapi/v1/text-to-motion"),
    }

    val MODELS_IMAGE = listOf("latest", "meshy-7.1", "meshy-6", "meshy-6-lite", "meshy-t2.5", "meshy-t2")
    val MODELS_TEXT = listOf("latest", "meshy-7.5", "meshy-7.1", "meshy-6", "meshy-6-lite", "meshy-t3-preview", "meshy-t2.5", "meshy-t2")
    val TEXTURE_MODELS = listOf("meshy-7", "meshy-n1", "meshy-6-lite")
    val RETEXTURE_MODELS = listOf("latest", "meshy-7", "meshy-n1", "meshy-6", "meshy-6-lite")
    val FORMATS = listOf("glb", "fbx", "obj", "usdz", "stl", "3mf")
    val REMESH_FORMATS = listOf("glb", "fbx", "obj", "usdz", "blend", "stl", "3mf")
    val SKELETONS = listOf("Meshy" to "meshyrig", "Mixamo" to "mixamo", "UE5 Mannequin" to "ue5_mannequin", "Unity Humanoid" to "unity_humanoid")

    class RateLimited : Exception()

    fun error(code: Int, body: String): String {
        val msg = messageFromBody(body)
        val hint = when (code) {
            401 -> "Meshy rejected the API key. Check it in Settings → Meshy (meshy.ai → API, needs Pro or higher)."
            402 -> "Meshy says you're out of credits, or this needs a paid plan."
            403 -> "Meshy refused this request for your plan."
            404 -> "Meshy couldn't find that task — its files may have expired (Meshy keeps them 3 days)."
            429 -> "Meshy is rate-limiting you. Wait a moment and try again."
            else -> ""
        }
        return listOf("Meshy: HTTP $code", msg, hint).filter { it.isNotBlank() }.joinToString(" — ")
    }

    suspend fun call(method: HttpMethod, path: String, key: String, body: JsonElement? = null): JsonElement {
        if (key.isBlank()) throw ApiError("Add your Meshy API key in Settings → Meshy first (meshy.ai → API; needs Pro or higher).")
        val r = Http.call(method, base + path, key, body = body, raw = true)
        if (r.code == 429) throw RateLimited()
        if (r.code !in 200..299) throw ApiError(error(r.code, r.text))
        if (r.bytes.isEmpty() || r.text.isBlank()) return JsonObject(emptyMap())
        return r.json()
    }

    suspend fun balance(key: String): Long {
        val b = call(HttpMethod.Get, "/openapi/v1/balance", key)
        return b.num("balance")?.toLong() ?: ((b.num("monthly_credits") ?: 0.0) + (b.num("permanent_credits") ?: 0.0)).toLong()
    }

    suspend fun create(kind: Kind, body: JsonObject, key: String): String =
        call(HttpMethod.Post, kind.create, key, body).str("result") ?: throw ApiError("Meshy didn't return a task id.")

    suspend fun get(kind: Kind, id: String, key: String): JsonObject = call(HttpMethod.Get, "${kind.read}/$id", key) as JsonObject

    suspend fun delete(kind: Kind, id: String, key: String) { call(HttpMethod.Delete, "${kind.read}/$id", key) }

    fun items(e: JsonElement): List<JsonObject> = when (e) {
        is JsonArray -> e.filterIsInstance<JsonObject>()
        is JsonObject -> listOf("result", "data", "items", "tasks").firstNotNullOfOrNull { e[it] as? JsonArray }?.filterIsInstance<JsonObject>() ?: emptyList()
        else -> emptyList()
    }

    suspend fun animationLibrary(key: String): List<JsonObject> = items(call(HttpMethod.Get, "/openapi/v1/animations/library", key))

    val DONE = setOf("SUCCEEDED", "FAILED", "CANCELED", "EXPIRED")

    /** Polls until the task finishes; [onUpdate] on each change. */
    suspend fun wait(kind: Kind, id: String, key: String, onUpdate: (JsonObject) -> Unit): JsonObject {
        var last = ""
        val start = nowMs()
        while (true) {
            coroutineContext.ensureActive()
            val t = try { get(kind, id, key) } catch (e: RateLimited) { delay(5000); continue }
            val sig = "${t.str("status")}/${t.num("progress")}"
            if (sig != last) { last = sig; onUpdate(t) }
            if (t.str("status") in DONE) return t
            if (nowMs() - start > 3_600_000) throw ApiError("Meshy is taking over an hour; check meshy.ai later.")
            delay(pollMs)
        }
    }

    fun taskError(t: JsonObject): String =
        (t["task_error"] as? JsonObject)?.str("message")?.takeIf { it.isNotBlank() } ?: "Meshy task ${t.str("status")?.lowercase() ?: "failed"}."

    /** name → URL of everything worth downloading from a finished task. */
    fun files(kind: Kind, t: JsonObject): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val res = t["result"] as? JsonObject
        fun add(name: String, url: String?) { if (!url.isNullOrBlank()) out[name] = url }
        when (kind) {
            Kind.RIG -> {
                add("model.glb", res.str("rigged_character_glb_url")); add("model.fbx", res.str("rigged_character_fbx_url"))
                (res?.get("basic_animations") as? JsonObject)?.forEach { (k, v) ->
                    val url = (v as? JsonPrimitive)?.contentOrNull ?: return@forEach
                    if (!url.startsWith("http")) return@forEach
                    val ext = if ("fbx" in k) "fbx" else "glb"
                    add(k.replace("_glb_url", "").replace("_fbx_url", "").replace("_url", "") + ".$ext", url)
                }
            }
            Kind.ANIMATE -> {
                add("model.glb", res.str("animation_glb_url")); add("model.fbx", res.str("animation_fbx_url"))
                add("model.usdz", res.str("processed_usdz_url")); add("armature.fbx", res.str("processed_armature_fbx_url"))
                add("model_fps.fbx", res.str("processed_animation_fps_fbx_url"))
            }
            Kind.MOTION -> add("motion.${(res.str("motion_format") ?: "fbx").lowercase()}", res.str("motion_url"))
            else -> {
                (t["model_urls"] as? JsonObject)?.forEach { (fmt, v) ->
                    if (fmt in setOf("glb", "fbx", "obj", "mtl", "usdz", "stl", "3mf", "blend")) add("model.$fmt", (v as? JsonPrimitive)?.contentOrNull)
                }
                (t["texture_urls"] as? JsonArray)?.forEachIndexed { i, tex ->
                    (tex as? JsonObject)?.forEach { (map, v) -> add("texture_${i}_$map.png", (v as? JsonPrimitive)?.contentOrNull) }
                }
            }
        }
        add("thumbnail.png", t.str("thumbnail_url"))
        return out
    }

    suspend fun download(url: String): ByteArray {
        if (url.startsWith("data:")) return B64.decode(url.substringAfter(","))
        val r = Http.call(HttpMethod.Get, url, null, accept = "*/*", raw = true)
        if (r.code !in 200..299) throw ApiError("Couldn't download from Meshy: HTTP ${r.code} (files expire after 3 days).")
        return r.bytes
    }

    fun dataUri(bytes: ByteArray, mime: String) = "data:$mime;base64," + B64.encode(bytes)
    fun imageUri(bytes: ByteArray): String {
        val b = if (bytes.size > 8 * 1024 * 1024) Img.fitPng(bytes, 2048) else bytes
        return dataUri(b, imageMime(b))
    }

    /** Credits Meshy charges (per their pricing page). */
    fun cost(kind: Kind, model: String = "latest", texture: Boolean = true, texRes: String = "2k", geoRes: String = "standard",
             lowPoly: Boolean = false, actions: Int = 1, motionMode: String = "prime"): Int = when (kind) {
        Kind.IMAGE, Kind.MULTI, Kind.TEXT -> {
            val t3 = model == "meshy-t3-preview"
            var c = when { !texture -> if (t3) 10 else 20; texRes == "8k" -> if (t3) 25 else 35; else -> if (t3) 20 else 30 }
            if (geoRes != "standard") c += 5
            if (lowPoly) c += 10
            c
        }
        Kind.RETEXTURE -> if (texRes == "8k") 15 else 10
        Kind.REMESH, Kind.RIG -> 5
        Kind.ANIMATE -> 3 * maxOf(1, actions)
        Kind.MOTION -> if (motionMode == "prime") 10 else 3
    }
}

/** One finished model on this device: <models>/<folder>/{info.json, model.glb, thumbnail.png, …}. */
class ModelEntry(val dir: Path, var title: String, val kind: String, val taskId: String, val created: Long,
                 val expires: Long, val credits: Int?, val files: List<String>, val animationType: String) {
    val thumb: Path get() = dir / "thumbnail.png"
    val glb: Path? get() = (dir / "model.glb").takeIf { fileSystem.exists(it) }
        ?: files.firstOrNull { it.endsWith(".glb") }?.let { dir / it }
    /** Meshy can chain from this task (input_task_id) only while its files haven't expired. */
    val alive: Boolean get() = taskId.isNotBlank() && nowMs() < expires - 600_000
    val kindLabel: String get() = Meshy.Kind.entries.firstOrNull { it.name.lowercase() == kind }?.label ?: "Imported"

    fun json(): JsonObject = buildJsonObject {
        put("title", title); put("kind", kind); put("task_id", taskId); put("created", created); put("expires", expires)
        credits?.let { put("credits", it) }; put("files", buildJsonArray { files.forEach { add(JsonPrimitive(it)) } })
        put("animation_type", animationType)
    }

    fun save() = fileSystem.write(dir / "info.json") { writeUtf8(json().toString()) }

    companion object {
        fun load(dir: Path): ModelEntry? = try {
            val o = JSON.parseToJsonElement(fileSystem.read(dir / "info.json") { readUtf8() }) as JsonObject
            ModelEntry(dir, o.str("title") ?: "model", o.str("kind") ?: "imported", o.str("task_id") ?: "",
                (o["created"] as? JsonPrimitive)?.longOrNull ?: (o.num("created")?.times(1000))?.toLong() ?: 0L,
                (o["expires"] as? JsonPrimitive)?.longOrNull ?: 0L, (o["credits"] as? JsonPrimitive)?.intOrNull,
                (o["files"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                o.str("animation_type") ?: "")
        } catch (e: Exception) { null }
    }
}

class ModelLibrary(val root: Path) {
    fun entries(): List<ModelEntry> {
        if (!fileSystem.exists(root)) return emptyList()
        return fileSystem.list(root).mapNotNull { if (fileSystem.exists(it / "info.json")) ModelEntry.load(it) else null }
            .sortedByDescending { it.created }
    }

    fun save(kind: String, task: JsonObject, title: String, files: Map<String, ByteArray>, animationType: String = ""): ModelEntry {
        val safe = title.map { if (it.isLetterOrDigit() || it in "-_") it else '_' }.joinToString("").trim('_').take(48).ifBlank { "model" }
        var dir = root / "${stamp()}_$safe"
        var n = 2
        while (fileSystem.exists(dir)) dir = root / "${stamp()}_${safe}_${n++}"
        fileSystem.createDirectories(dir)
        files.forEach { (name, data) -> fileSystem.write(dir / name) { write(data) } }
        val exp = (task["expires_at"] as? JsonPrimitive)?.longOrNull ?: (if (task.str("id") != null) nowMs() + 3 * 86_400_000L else 0L)
        val e = ModelEntry(dir, title, kind, task.str("id") ?: "", nowMs(), exp, task.num("consumed_credits")?.toInt(),
            files.keys.sorted(), animationType)
        e.save()
        return e
    }

    fun remove(e: ModelEntry) = fileSystem.deleteRecursively(e.dir)
}

/** A task being watched. */
class MeshyJob(val kind: Meshy.Kind, val title: String, var taskId: String?, val applyTo: String?, val applyTitle: String,
               val animationType: String) {
    var status by mutableStateOf("starting…")
    val started = nowMs()
    var job: Job? = null
}

class MeshyState(private val app: AppState) {
    private val prefs = app.prefs
    var key by mutableStateOf(prefs.str("meshy_key"))
    var credits by mutableStateOf<Long?>(null)
    val library = ModelLibrary(platform.modelsDir.toPath())
    val entries = mutableStateListOf<ModelEntry>()
    var selected by mutableStateOf<ModelEntry?>(null)
    var model by mutableStateOf<GltfModel?>(null)
    var modelNote by mutableStateOf("")
    val jobs = mutableStateListOf<MeshyJob>()

    var kind by mutableStateOf(Meshy.Kind.entries.firstOrNull { it.name == prefs.str("meshy_mode", "IMAGE") } ?: Meshy.Kind.IMAGE)
    var image by mutableStateOf<ByteArray?>(null)
    val views = mutableStateListOf<ByteArray>()
    var prompt by mutableStateOf("")
    var title by mutableStateOf("")
    var aiModel by mutableStateOf("latest")
    var topology by mutableStateOf("triangle")
    var polycount by mutableStateOf(prefs.int("meshy_polycount", 30000))
    var remesh by mutableStateOf(true)
    var geoRes by mutableStateOf("standard")
    var pose by mutableStateOf("")
    var lowPoly by mutableStateOf(false)
    var enhance by mutableStateOf(true)
    var texture by mutableStateOf(true)
    var texModel by mutableStateOf("meshy-7")
    var retexModel by mutableStateOf("latest")
    var texRes by mutableStateOf("2k")
    var pbr by mutableStateOf(false)
    var noLight by mutableStateOf(true)
    var origUv by mutableStateOf(true)
    var texPrompt by mutableStateOf("")
    var retexPrompt by mutableStateOf("")
    var styleImage by mutableStateOf<ByteArray?>(null)
    var rigType by mutableStateOf("biped")
    var height by mutableStateOf(1.7f)
    var skeleton by mutableStateOf("meshyrig")
    var fingers by mutableStateOf(false)
    var animLib by mutableStateOf<List<JsonObject>>(emptyList())
    var animLoading by mutableStateOf(false)
    val picked = mutableStateListOf<Int>()
    var animSearch by mutableStateOf("")
    var fps by mutableStateOf(0)
    var usdz by mutableStateOf(false)
    var motionMode by mutableStateOf("prime")
    var motionLen by mutableStateOf(4f)
    var motionApply by mutableStateOf(true)
    val formats = mutableStateListOf<String>().apply { addAll(prefs.str("meshy_formats", "glb").split(",").filter { it.isNotBlank() }) }

    init {
        if ("glb" !in formats) formats += "glb"
        reload()
    }

    fun saveKey(k: String) { key = k.trim(); prefs.put("meshy_key", key); refreshBalance() }
    fun chooseKind(k: Meshy.Kind) { kind = k; prefs.put("meshy_mode", k.name); if (k == Meshy.Kind.ANIMATE && animLib.isEmpty()) loadAnims() }

    fun cost(): Int {
        var c = Meshy.cost(kind, aiModel, texture, texRes, geoRes, lowPoly && kind == Meshy.Kind.TEXT, picked.size, motionMode)
        if (kind == Meshy.Kind.MOTION && motionApply) c += 3
        return c
    }

    fun refreshBalance() {
        if (key.isBlank()) { credits = null; return }
        app.run("Meshy", { Meshy.balance(key) }, onOk = { credits = it }, onFail = { credits = null })
    }

    fun loadAnims() {
        if (key.isBlank() || animLoading) return
        animLoading = true
        app.run("Meshy animations", { Meshy.animationLibrary(key) },
            onOk = { animLib = it; animLoading = false }, onFail = { m -> animLoading = false; app.error("Meshy", m) })
    }

    fun visibleAnims(): List<JsonObject> {
        val q = animSearch.trim().lowercase()
        val rig = selected?.animationType.orEmpty()
        return animLib.filter { a ->
            val name = (a.str("name") ?: a.str("key") ?: "").lowercase()
            (q.isEmpty() || q in name || q in (a.str("category") ?: "").lowercase() || q in (a.str("sub_category") ?: "").lowercase()) &&
                (rig.isEmpty() || a.str("rig_type").isNullOrBlank() || a.str("rig_type")!!.lowercase() == rig)
        }
    }

    fun togglePick(id: Int) {
        if (id in picked) picked.remove(id) else if (picked.size < 10) picked += id else app.flash("Meshy joins at most 10 animations per file.")
    }

    // ---- library
    fun reload(select: Path? = null) {
        val list = try { library.entries() } catch (e: Exception) { emptyList() }
        entries.clear(); entries.addAll(list)
        val want = select ?: selected?.dir
        show(list.firstOrNull { it.dir == want } ?: list.firstOrNull())
    }

    fun show(e: ModelEntry?) {
        selected = e
        model = null
        modelNote = ""
        val glb = e?.glb ?: run { if (e != null) modelNote = "No GLB to preview — ${e.files.joinToString()}"; return }
        app.run("Model", { withContext(IO) { GltfModel.parse(fileSystem.read(glb) { readByteArray() }) } },
            onOk = { m -> if (selected === e) { model = m; modelNote = "${grouped(m.triangles)} triangles" + if (m.clips.isNotEmpty()) " · ${m.clips.size} animation(s)" else "" } },
            onFail = { msg -> if (selected === e) modelNote = "Couldn't show this model: $msg" })
    }

    fun delete(e: ModelEntry) {
        try { library.remove(e) } catch (ex: Exception) { app.error("Delete", errText(ex)) }
        if (selected === e) selected = null
        reload()
    }

    fun rename(e: ModelEntry, name: String) { if (name.isNotBlank()) { e.title = name.trim(); e.save(); reload(e.dir) } }

    fun importGlb(bytes: ByteArray, name: String) {
        app.run("Open model", {
            GltfModel.parse(bytes)
            library.save("imported", JsonObject(emptyMap()), name.substringBeforeLast('.'), mapOf("model.glb" to bytes))
        }, onOk = { reload(it.dir) })
    }

    fun sendImage(bytes: ByteArray, name: String) { image = bytes; title = name; chooseKind(Meshy.Kind.IMAGE) }
    fun sendViews(list: List<ByteArray>, name: String) { views.clear(); views.addAll(list.take(4)); title = name; chooseKind(Meshy.Kind.MULTI) }

    // ---- requests
    private fun source(b: MutableMap<String, JsonElement>) {
        val e = selected ?: throw ApiError("Pick a model in “Your models” first.")
        if (e.alive && e.kind != "motion" && e.kind != "imported") { b["input_task_id"] = JsonPrimitive(e.taskId); return }
        val glb = e.glb ?: throw ApiError("That model's Meshy task has expired, so it can't be used for this.")
        val data = fileSystem.read(glb) { readByteArray() }
        if (data.size > 30 * 1024 * 1024) throw ApiError("That model is too big to upload again (over 30 MB).")
        b["model_url"] = JsonPrimitive(Meshy.dataUri(data, "model/gltf-binary"))
    }

    private fun rigEntry(): ModelEntry {
        val e = selected
        if (e == null || e.kind != "rig") throw ApiError("Pick a rigged character first (make one with “Rig a character”).")
        if (!e.alive) throw ApiError("That rig's Meshy task has expired (3 days). Rig the model again first.")
        return e
    }

    class Request(val kind: Meshy.Kind, val body: JsonObject, val title: String, val applyTo: String? = null,
                  val applyTitle: String = "", val animationType: String = "")

    fun build(): Request {
        val b = linkedMapOf<String, JsonElement>()
        fun p(k: String, v: Any?) { if (v != null) b[k] = when (v) { is JsonElement -> v; is Boolean -> JsonPrimitive(v); is Number -> JsonPrimitive(v); else -> JsonPrimitive(v.toString()) } }
        val fm = JsonArray(formats.filter { it in Meshy.FORMATS }.map { JsonPrimitive(it) })
        var name = title.trim()
        var applyTo: String? = null; var applyTitle = ""; var animType = ""
        when (kind) {
            Meshy.Kind.IMAGE, Meshy.Kind.MULTI, Meshy.Kind.TEXT -> {
                p("ai_model", aiModel); p("topology", topology); p("target_polycount", polycount); p("should_remesh", remesh)
                p("should_texture", texture); p("target_formats", fm)
                if (geoRes != "standard") p("geometry_resolution", geoRes)
                if (pose.isNotEmpty()) p("pose_mode", pose)
                if (texture) {
                    p("enable_pbr", pbr); p("texture_resolution", texRes)
                    if (texPrompt.isNotBlank()) p("texture_prompt", texPrompt.trim().take(800))
                    else styleImage?.let { p("texture_image_url", Meshy.imageUri(it)) }
                    if (kind != Meshy.Kind.IMAGE) p("texture_model", texModel)
                }
                when (kind) {
                    Meshy.Kind.IMAGE -> {
                        val img = image ?: throw ApiError("Add an image first (pick one, or send one from the Images tab).")
                        p("image_url", Meshy.imageUri(img)); p("image_enhancement", enhance); p("remove_lighting", noLight)
                        if (name.isEmpty()) name = "Image to 3D"
                    }
                    Meshy.Kind.MULTI -> {
                        if (views.isEmpty()) throw ApiError("Add at least one view (the first is the front).")
                        p("image_urls", JsonArray(views.map { JsonPrimitive(Meshy.imageUri(it)) }))
                        p("image_enhancement", enhance); p("remove_lighting", noLight)
                        if (name.isEmpty()) name = "Multi-view 3D"
                    }
                    else -> {
                        if (prompt.isBlank()) throw ApiError("Describe what to make first.")
                        p("prompt", prompt.trim().take(800))
                        if (lowPoly) p("add_low_poly", true)
                        if (name.isEmpty()) name = prompt.trim().take(40)
                    }
                }
            }
            Meshy.Kind.RETEXTURE -> {
                source(b)
                when {
                    retexPrompt.isNotBlank() -> p("text_style_prompt", retexPrompt.trim().take(800))
                    styleImage != null -> p("image_style_url", Meshy.imageUri(styleImage!!))
                    else -> throw ApiError("Describe the new look or add a style image.")
                }
                p("ai_model", retexModel); p("enable_original_uv", origUv); p("enable_pbr", pbr); p("texture_resolution", texRes)
                p("remove_lighting", noLight); p("target_formats", fm)
                if (name.isEmpty()) name = "${selected?.title} (retextured)"
            }
            Meshy.Kind.REMESH -> {
                source(b)
                p("target_formats", JsonArray(formats.map { JsonPrimitive(it) })); p("topology", topology); p("target_polycount", polycount)
                if (name.isEmpty()) name = "${selected?.title} (remeshed)"
            }
            Meshy.Kind.RIG -> {
                source(b)
                p("animation_type", rigType); p("height_meters", height.toDouble()); p("skeleton_template", skeleton); p("include_fingers", fingers)
                animType = rigType
                if (name.isEmpty()) name = "${selected?.title} (rigged)"
            }
            Meshy.Kind.ANIMATE -> {
                val e = rigEntry()
                if (picked.isEmpty()) throw ApiError("Pick at least one animation from the list.")
                p("rig_task_id", e.taskId)
                if (picked.size == 1) p("action_id", picked[0]) else p("action_ids", JsonArray(picked.map { JsonPrimitive(it) }))
                if (fps > 0) p("post_process", buildJsonObject { put("operation_type", "change_fps"); put("fps", fps) })
                else if (usdz) p("post_process", buildJsonObject { put("operation_type", "fbx2usdz") })
                animType = e.animationType
                val names = animLib.filter { (it["action_id"] as? JsonPrimitive)?.intOrNull in picked }.mapNotNull { it.str("name") }
                if (name.isEmpty()) name = "${e.title} – ${names.joinToString(", ").take(40)}"
            }
            Meshy.Kind.MOTION -> {
                if (prompt.isBlank()) throw ApiError("Describe the motion first.")
                p("prompt", prompt.trim().take(400)); p("mode", motionMode); p("duration", (kotlin.math.round(motionLen * 2) / 2).toDouble())
                if (motionApply) {
                    val e = rigEntry()
                    if (e.animationType.isNotEmpty() && e.animationType != "biped") throw ApiError("Meshy applies text motions to biped (humanoid) rigs only.")
                    applyTo = e.taskId; applyTitle = e.title
                }
                if (name.isEmpty()) name = "Motion – ${prompt.trim().take(36)}"
            }
        }
        return Request(kind, JsonObject(b), name, applyTo, applyTitle, animType)
    }

    fun start() {
        if (key.isBlank()) { app.error("Meshy", "Add your Meshy API key in Settings → Meshy first (needs a Meshy Pro plan or higher)."); return }
        val r = try { build() } catch (e: ApiError) { app.error("Meshy", e.message ?: ""); return }
        prefs.put("meshy_formats", formats.joinToString(",")); prefs.put("meshy_polycount", polycount)
        launch(r)
        title = ""
    }

    private fun launch(r: Request, resumeId: String? = null) {
        val job = MeshyJob(r.kind, r.title, resumeId, r.applyTo, r.applyTitle, r.animationType)
        jobs += job
        app.busy("meshy", true)
        app.flash("Meshy: ${r.kind.label} started…")
        val wanted = formats.toSet() + "glb"
        job.job = app.scope.launch {
            try {
                val entry = withContext(IO) {
                    val id = job.taskId ?: Meshy.create(r.kind, r.body, key).also { job.taskId = it; addPending(job) }
                    val t = Meshy.wait(r.kind, id, key) { t ->
                        val pct = t.num("progress")?.toInt()
                        job.status = (t.str("status") ?: "").replace('_', ' ').lowercase() + (pct?.let { " $it%" } ?: "") +
                            " · ${(nowMs() - job.started) / 1000} s"
                    }
                    if (t.str("status") != "SUCCEEDED") throw ApiError(Meshy.taskError(t))
                    job.status = "downloading…"
                    val files = Meshy.files(r.kind, t).filter { (n, _) ->
                        val ext = n.substringAfterLast('.')
                        n == "thumbnail.png" || n.startsWith("texture_") || r.kind in setOf(Meshy.Kind.RIG, Meshy.Kind.ANIMATE, Meshy.Kind.MOTION) ||
                            ext in wanted || (ext == "mtl" && "obj" in wanted)
                    }.mapValues { Meshy.download(it.value) }
                    if (files.isEmpty()) throw ApiError("Meshy finished but didn't give any files to download.")
                    library.save(r.kind.name.lowercase(), t, r.title, files, r.animationType)
                }
                dropPending(job.taskId)
                app.mascot(GooseState.DONE)
                app.flash("Meshy: “${entry.title}” is ready" + (entry.credits?.let { " ($it credits)" } ?: "") + ".")
                reload(entry.dir)
                refreshBalance()
                if (r.kind == Meshy.Kind.MOTION && r.applyTo != null) {
                    launch(Request(Meshy.Kind.ANIMATE, buildJsonObject { put("rig_task_id", r.applyTo); put("motion_task_id", entry.taskId) },
                        "${r.applyTitle} – ${r.title.removePrefix("Motion – ")}", animationType = "biped"))
                }
            } catch (e: CancellationException) {
                app.flash("Stopped watching “${r.title}” — it keeps running on Meshy.")
            } catch (e: Exception) {
                dropPending(job.taskId)
                app.error("Meshy", "${r.kind.label} “${r.title}” failed:\n${errText(e)}")
            } finally {
                jobs.remove(job)
                if (jobs.isEmpty()) app.busy("meshy", false)
            }
        }
    }

    fun cancel(job: MeshyJob, delete: Boolean) {
        job.job?.cancel()
        val id = job.taskId ?: return
        if (delete) {
            dropPending(id)
            app.run("Meshy", { Meshy.delete(job.kind, id, key) }, onFail = { m -> app.flash("Meshy wouldn't delete it: $m") })
        }
    }

    // ---- unfinished tasks survive a restart
    private fun pending(): List<JsonObject> = try {
        (JSON.parseToJsonElement(prefs.str("meshy_pending", "[]")) as JsonArray).filterIsInstance<JsonObject>()
    } catch (e: Exception) { emptyList() }

    private fun addPending(job: MeshyJob) {
        val o = buildJsonObject {
            put("kind", job.kind.name); put("task_id", job.taskId ?: ""); put("title", job.title); put("at", nowMs())
            job.applyTo?.let { put("apply_to", it) }; put("apply_title", job.applyTitle); put("animation_type", job.animationType)
        }
        prefs.put("meshy_pending", JsonArray(pending() + o).toString())
    }

    private fun dropPending(id: String?) {
        if (id == null) return
        prefs.put("meshy_pending", JsonArray(pending().filter { it.str("task_id") != id }).toString())
    }

    fun resume() {
        if (key.isBlank()) return
        val keep = pending().filter { nowMs() - ((it["at"] as? JsonPrimitive)?.longOrNull ?: 0L) < 3 * 86_400_000L }
        prefs.put("meshy_pending", JsonArray(keep).toString())
        for (p in keep) {
            val id = p.str("task_id") ?: continue
            if (jobs.any { it.taskId == id }) continue
            val kind = Meshy.Kind.entries.firstOrNull { it.name == p.str("kind") } ?: continue
            launch(Request(kind, JsonObject(emptyMap()), p.str("title") ?: "model", p.str("apply_to"), p.str("apply_title") ?: "",
                p.str("animation_type") ?: ""), resumeId = id)
        }
    }
}

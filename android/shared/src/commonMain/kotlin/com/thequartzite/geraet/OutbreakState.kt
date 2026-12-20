package com.thequartzite.geraet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import okio.Path
import okio.Path.Companion.toPath

/** Portraits and transformation stages, drawn with NovelAI and kept on the device. */
class OutbreakArt(private val app: AppState) {
    val dir: Path = (platform.modelsDir.toPath().parent ?: platform.modelsDir.toPath()) / "outbreak" / "art"
    val bitmaps = mutableStateMapOf<String, ImageBitmap>()
    val queued = mutableStateListOf<String>()
    var current by mutableStateOf<String?>(null)
    private val jobs = ArrayDeque<Job>()
    private var running = false
    private val loading = mutableSetOf<String>()

    /** strength: how strongly the reference holds the look (lower lets the change show through) */
    class Job(val key: String, val prompt: String, val refKey: String?, val seed: Long, val strength: Double = 0.8, val ucExtra: String = "")

    companion object {
        const val W = 832
        const val H = 1216
        const val BASE = "adult, solo, full body, standing, simple background, white background"
        const val UC_EXTRA = ", nsfw, nude, nipples, child, loli, shota, multiple views, text, speech bubble"

        fun stageKey(template: String, path: String, stage: Int) = if (stage == 0) "${template}_0" else "${template}_${path}_$stage"
        fun moodKey(template: String, path: String, stage: Int, mood: String) = stageKey(template, path, stage) + "_m_$mood"
        fun monsterKey(path: String) = "monster_$path"
        val MOODS = listOf("cool" to "Cool", "smug" to "Smug", "sweet" to "Sweet", "pout" to "Pout", "eyeroll" to "Eye roll",
            "scared" to "Scared", "glare" to "Glare")
        val MOOD_TAGS = mapOf("cool" to "expressionless, half-closed eyes, calm", "smug" to "smug, smirk, confident",
            "sweet" to "gentle smile, happy, closed mouth smile", "pout" to "pout, annoyed, puffed cheeks",
            "eyeroll" to "rolling eyes, unimpressed", "scared" to "scared, wide-eyed, sweat, open mouth",
            "glare" to "glaring, angry, furrowed brow, clenched teeth")
    }

    fun file(key: String) = dir / "$key.png"
    fun has(key: String) = fileSystem.exists(file(key))

    /** The picture if it's loaded; starts loading it in the background otherwise. */
    fun get(key: String): ImageBitmap? {
        bitmaps[key]?.let { return it }
        if (key !in loading && has(key)) {
            loading += key
            app.scope.launch {
                val bmp = withContext(IO) { try { Img.thumb(fileSystem.read(file(key)) { readByteArray() }, 640) } catch (e: Exception) { null } }
                if (bmp != null) bitmaps[key] = bmp
                loading -= key
            }
        }
        return null
    }

    fun model(): String {
        val m = app.images.model
        return if (!app.images.local() && Refs.supportsPrecise(m)) m else "nai-diffusion-4-5-full"
    }

    fun costEach(withRef: Boolean): Int {
        val m = model()
        val acct = app.account
        val opusFree = acct != null && acct.tier == 3 && acct.active && !withRef
        return (if (opusFree) 0 else NovelAI.anlasPerImage(m, W, H, 28)) + if (withRef) Refs.PRECISE_COST else 0
    }

    private fun seedFor(template: String) = (template.hashCode().toLong() and 0x7fffffff) + 1000

    private fun stagePrompt(t: Template, path: String, stage: Int): String {
        val tags = Stages.tags[path]!![stage]
        // the change gets more emphasis the further it goes, so the reference can't pull it back to human
        return if (stage == 0) "$BASE, ${t.looks}" else "$BASE, ${t.looks}, ${"{".repeat(stage.coerceAtMost(3))}$tags${"}".repeat(stage.coerceAtMost(3))}"
    }

    /** Draws stage 0 … stage for a character, each stage built on the one before (same seed), so they stay consistent. */
    fun survivor(template: String, path: String, stage: Int) {
        val t = Cast.byId[template] ?: return
        for (s in 0..stage.coerceIn(0, Stages.TURNED)) {
            val key = stageKey(template, path, s)
            if (has(key) || key in queued) continue
            val ref = if (s == 0) null else stageKey(template, path, s - 1)
            val uc = if (s >= 3) ", human ears, human face" else ""
            enqueue(Job(key, stagePrompt(t, path, s), ref, seedFor(template), (0.85 - 0.08 * s).coerceAtLeast(0.5), uc))
        }
    }

    /** The same stage with a different expression. */
    fun mood(template: String, path: String, stage: Int, mood: String) {
        val t = Cast.byId[template] ?: return
        survivor(template, path, stage)
        val key = moodKey(template, path, stage, mood)
        if (has(key) || key in queued) return
        enqueue(Job(key, stagePrompt(t, path, stage) + ", " + (MOOD_TAGS[mood] ?: mood), stageKey(template, path, stage),
            seedFor(template), 0.9, if (stage >= 3) ", human ears, human face" else ""))
    }

    /** Throws a picture away and draws it again (a new seed, so it comes out differently). */
    fun redraw(key: String, template: String, path: String, stage: Int, mood: String? = null) {
        try { fileSystem.delete(file(key)) } catch (_: Exception) {}
        bitmaps.remove(key)
        reseed[key] = (reseed[key] ?: 0) + 1
        if (mood != null) mood(template, path, stage, mood) else survivor(template, path, stage)
    }
    private val reseed = mutableMapOf<String, Int>()

    /** The newest stage ≤ stage that has been drawn (so the picture never jumps back to human while the next one draws). */
    fun best(template: String, path: String, stage: Int): ImageBitmap? {
        for (s in stage.coerceIn(0, Stages.TURNED) downTo 0) get(stageKey(template, path, s))?.let { return it }
        return null
    }

    fun bytes(key: String): ByteArray? = try { if (has(key)) fileSystem.read(file(key)) { readByteArray() } else null } catch (_: Exception) { null }

    fun monster(path: String) {
        val key = monsterKey(path)
        if (has(key) || key in queued) return
        val look = if (path == "dragon") "dragon, feral, red scales, horns, large wings, long tail, menacing, solo, full body, white background, simple background"
        else "werewolf, anthro wolf, grey fur, wolf head, claws, digitigrade, menacing, ripped trousers, solo, full body, white background, simple background"
        enqueue(Job(key, look, null, if (path == "dragon") 777L else 666L))
    }

    fun clear() {
        jobs.clear(); queued.clear()
    }

    private fun enqueue(j: Job) {
        jobs.addLast(j); queued += j.key
        if (!running) run()
    }

    private fun run() {
        running = true
        app.busy("outbreak", true)
        app.scope.launch {
            try {
                while (jobs.isNotEmpty()) {
                    val j = jobs.removeFirst()
                    current = j.key
                    if (app.token.isBlank()) { app.error("No API token", "Add your NovelAI token in Settings to draw the survivors."); break }
                    try {
                        val png = withContext(IO) {
                            val model = model()
                            val seed = j.seed + 7919L * (reseed[j.key] ?: 0)
                            var payload = NovelAI.imagePayload(model, "${j.prompt}, ${NovelAI.QUALITY_V4}", NovelAI.UC_V4 + UC_EXTRA + j.ucExtra,
                                W, H, 28, 5.0, 0.0, "k_euler_ancestral", "karras", seed, false, emptyList())
                            if (j.refKey != null && has(j.refKey)) {
                                val prep = Refs.prepare(fileSystem.read(file(j.refKey)) { readByteArray() })
                                val v5 = Refs.isV5(model)
                                payload = Refs.attach(payload, "precise",
                                    listOf(Refs.Item(if (v5) prep.v5 else prep.precise, Refs.caption("character", false, v5) ?: "character",
                                        if (v5) j.strength else 1.0, if (v5) 0.0 else (1.0 - j.strength).coerceIn(0.0, 0.6))), app.token) {}
                            }
                            val out = NovelAI.generate(app.token, payload, false, { false }) { _, _, _ -> }?.firstOrNull()
                                ?: throw ApiError("NovelAI didn't return a picture.")
                            fileSystem.createDirectories(dir)
                            fileSystem.write(file(j.key)) { write(out) }
                            out
                        }
                        Img.thumb(png, 640)?.let { bitmaps[j.key] = it }
                    } catch (e: Exception) {
                        app.error("Couldn't draw a survivor", errText(e))
                        jobs.clear(); queued.clear()
                        break
                    } finally {
                        queued.remove(j.key)
                    }
                }
            } finally {
                current = null; running = false
                app.busy("outbreak", false)
                app.refreshAccount()
            }
        }
    }
}

/** Everything the Outbreak screen remembers: set-up choices, the game in progress, its story. */
class OutbreakState(private val app: AppState) {
    private val prefs = app.prefs
    val art = OutbreakArt(app)
    var game by mutableStateOf<Outbreak?>(null)
    var version by mutableIntStateOf(0)                 // bumps after every change to the (mutable) game
    var chosen by mutableStateOf(prefs.str("ob_player", "marion"))
    var survivors by mutableIntStateOf(prefs.int("ob_survivors", 9))
    var werewolves by mutableIntStateOf(prefs.int("ob_wolves", 2))
    var dragons by mutableIntStateOf(prefs.int("ob_dragons", 1))
    var autoArt by mutableStateOf(prefs.str("ob_art", "true") == "true")
    var narrate by mutableStateOf(prefs.str("ob_narrate", "true") == "true")
    var showSetup by mutableStateOf(true)
    val story = mutableStateListOf<String>()
    var narrating by mutableStateOf(false)
    var banner by mutableStateOf<Pair<String, String>?>(null)

    private val saveFile: Path get() = (platform.modelsDir.toPath().parent ?: platform.modelsDir.toPath()) / "outbreak" / "save.json"
    val hasSave get() = game?.over == null && game != null

    private val castFile: Path get() = (platform.modelsDir.toPath().parent ?: platform.modelsDir.toPath()) / "outbreak" / "characters.json"
    /** bumps when your characters change */
    var castVersion by mutableIntStateOf(0)

    init { loadCast(); load() }

    private fun loadCast() {
        try {
            if (!fileSystem.exists(castFile)) return
            val arr = JSON.parseToJsonElement(fileSystem.read(castFile) { readUtf8() }) as JsonArray
            Cast.custom.clear()
            arr.forEach { (it as? JsonObject)?.let { o -> Template.from(o) }?.let { t -> Cast.custom += t } }
        } catch (_: Exception) {}
    }

    private fun saveCast() {
        try {
            castFile.parent?.let { fileSystem.createDirectories(it) }
            fileSystem.write(castFile) { writeUtf8(JsonArray(Cast.custom.map { it.json() }).toString()) }
        } catch (e: Exception) { app.error("Couldn't save the character", errText(e)) }
        castVersion++
    }

    /** Adds or replaces one of your characters. Changing the looks redraws their pictures. */
    fun saveCharacter(t: Template) {
        val old = Cast.custom.indexOfFirst { it.id == t.id }
        if (old >= 0) {
            if (Cast.custom[old].looks != t.looks) forgetPictures(t.id)
            Cast.custom[old] = t
        } else Cast.custom += t
        saveCast()
    }

    fun deleteCharacter(id: String) {
        Cast.custom.removeAll { it.id == id }
        forgetPictures(id)
        if (chosen == id) chosen = Cast.builtin[0].id
        saveCast()
    }

    private fun forgetPictures(id: String) {
        try {
            if (fileSystem.exists(art.dir)) fileSystem.list(art.dir).filter { it.name.startsWith("${id}_") }.forEach { fileSystem.delete(it) }
        } catch (_: Exception) {}
        art.bitmaps.keys.filter { it.startsWith("${id}_") }.forEach { art.bitmaps.remove(it) }
    }

    fun savePrefs() {
        prefs.put("ob_player", chosen); prefs.put("ob_survivors", survivors); prefs.put("ob_wolves", werewolves)
        prefs.put("ob_dragons", dragons); prefs.put("ob_art", autoArt.toString()); prefs.put("ob_narrate", narrate.toString())
    }

    fun start() {
        savePrefs()
        val g = Outbreak.new(chosen, survivors, werewolves, dragons)
        game = g; story.clear(); banner = null
        showSetup = false
        version++
        if (autoArt) drawNeeded()
        save()
    }

    fun drawCast() {
        Cast.templates.forEach { art.survivor(it.id, "werewolf", 0) }
        art.monster("werewolf"); art.monster("dragon")
    }

    /** Pictures the current game needs right now. */
    fun drawNeeded() {
        val g = game ?: return
        val p = g.player
        art.survivor(p.template!!, p.path, p.stage.coerceAtMost(Stages.TURNED))
        g.actors.filter { it.active && it.template != null && it.id != p.id }.forEach {
            if (it.isMonster) art.survivor(it.template!!, it.path, Stages.TURNED) else art.survivor(it.template!!, it.path, 0)
        }
        if (g.actors.any { it.isMonster && it.template == null && it.path == "werewolf" }) art.monster("werewolf")
        if (g.actors.any { it.isMonster && it.template == null && it.path == "dragon" }) art.monster("dragon")
    }

    /** The picture to show for an actor (null while it's still being drawn). */
    fun picture(a: Actor): ImageBitmap? = when {
        a.template == null -> art.get(OutbreakArt.monsterKey(a.path))
        a.isMonster -> art.get(OutbreakArt.stageKey(a.template, a.path, Stages.TURNED)) ?: art.best(a.template, a.path, Stages.TURNED)
        else -> art.best(a.template, a.path, a.stage)
    }

    fun play(action: Outbreak.Action) {
        val g = game ?: return
        val stageBefore = g.player.stage
        try { g.play(action) } catch (e: Exception) { app.error("Something went wrong", "That move couldn't be played: ${errText(e)}"); version++; return }
        g.banner?.let { banner = it }
        version++
        if (autoArt && (g.player.stage != stageBefore || g.actors.any { it.isMonster && it.template != null })) drawNeeded()
        save()
        if (narrate) narrateRound(g.roundLog.toList(), g)
    }

    fun abandon() { game = null; story.clear(); banner = null; showSetup = true; version++; try { fileSystem.delete(saveFile) } catch (_: Exception) {} }

    // ---- the story: the text AI narrates each round
    private fun narrateRound(lines: List<String>, g: Outbreak) {
        if (lines.isEmpty() || app.token.isBlank() || narrating) return
        val p = g.player
        val t = Cast.byId[p.template ?: return] ?: return
        val sys = "You narrate a tense survival-horror story about a werewolf and dragon infection in a small town. " +
            "The player is ${p.name}, a ${t.role.lowercase()}. Write 2 or 3 vivid sentences in the second person (\"you\") about " +
            "this round, using only the events given. Keep it PG-13: no sexual content. No headings, no lists."
        val user = "Round ${g.round - 1}. ${p.name} is at stage ${p.stage} (${Stages.name(p.path, p.stage)}), infection ${p.infection}/100, " +
            "in the ${Town.byId[p.room]!!.name}.\nWhat happened:\n" + lines.joinToString("\n")
        val body = buildJsonObject {
            put("model", app.chat.model); put("stream", true); put("max_tokens", 220); put("temperature", 0.8)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", sys) }
                addJsonObject { put("role", "user"); put("content", user) }
            }
        }
        narrating = true
        story += ""
        val idx = story.size - 1
        app.scope.launch {
            try {
                withContext(IO) {
                    NovelAI.streamText(app.token, true, body, { false }, {}) { chunk ->
                        app.scope.launch { if (idx < story.size) story[idx] = story[idx] + chunk }
                    }
                }
            } catch (e: Exception) {
                if (idx < story.size && story[idx].isBlank()) story.removeAt(idx)
                app.flash("Narration failed: ${errText(e)}")
            } finally {
                narrating = false
                if (idx < story.size) story[idx] = story[idx].trim()
                save()
            }
        }
    }

    fun openInStory() {
        val g = game
        val title = g?.let { "${it.player.name} — Outbreak" } ?: "Outbreak"
        val text = (listOf(title, "") + story.filter { it.isNotBlank() }).joinToString("\n\n")
        app.story.text = TextFieldValue(text, TextRange(text.length))
        app.story.mode = "story"
        app.story.showStart = false
        if (app.story.genre.isBlank()) app.story.genre = "survival horror"
        if (app.story.tags.isBlank()) app.story.tags = "werewolves, dragons, infection, transformation, small town"
        app.story.persist()
        app.goTo = Screen.STORY
    }

    // ---- saving
    fun save() {
        val g = game ?: return
        try {
            val o = buildJsonObject {
                put("game", g.json())
                put("story", JsonArray(story.map { JsonPrimitive(it) }))
            }
            saveFile.parent?.let { fileSystem.createDirectories(it) }
            fileSystem.write(saveFile) { writeUtf8(o.toString()) }
        } catch (_: Exception) {}
    }

    private fun load() {
        try {
            if (!fileSystem.exists(saveFile)) return
            val o = JSON.parseToJsonElement(fileSystem.read(saveFile) { readUtf8() }) as JsonObject
            game = Outbreak.fromJson(o["game"] as JsonObject)
            (o["story"] as? JsonArray)?.forEach { (it as? JsonPrimitive)?.contentOrNull?.let { s -> story += s } }
        } catch (_: Exception) { game = null }
    }
}

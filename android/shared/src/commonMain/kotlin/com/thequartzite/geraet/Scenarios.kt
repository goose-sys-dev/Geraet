package com.thequartzite.geraet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thequartzite.geraet.res.Res
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.ExperimentalResourceApi

/** A story starter: built in, or one of yours (NovelAI .scenario files can be imported). */
data class Scenario(
    val title: String, val author: String = "", val description: String = "", val mode: String = "story",
    val genre: String = "", val tags: List<String> = emptyList(), val memory: String = "", val authorsNote: String = "",
    val prompt: String = "", val placeholders: List<Placeholder> = emptyList(), val source: String = "builtin",
) {
    val adventure get() = mode == "adventure"
}

data class Placeholder(val key: String, val default: String, val title: String, val description: String, val order: Int)

object Scenarios {
    val GENRES = listOf("fantasy", "science fiction", "mystery", "horror", "romance", "thriller", "comedy", "cosy fantasy",
        "cyberpunk", "post-apocalyptic", "historical", "slice of life", "noir", "fairy tale", "space opera",
        "gothic", "adventure", "western", "superhero", "retro sci-fi")
    val TAGS = listOf("magic", "dragons", "found family", "slow-burn", "heist", "time travel", "robots", "small town",
        "court intrigue", "haunted house", "road trip", "secret identity", "detective", "pirates",
        "coming-of-age", "isolation", "rivals to friends", "monster hunting", "space station", "1950s",
        "atompunk", "gardening", "cooking", "trains", "lighthouse", "letters", "survival", "academia")

    private val PH = Regex("""\$\{(\d*)#?([^\[\]{}:$]+?)(?:\[([^\]]*)\]([^:{}]*))?(?::([^{}]*))?\}""")

    fun placeholders(sc: Scenario): List<Placeholder> {
        val found = LinkedHashMap<String, Placeholder>()
        val toc = sc.prompt.split("\n").filter { it.startsWith("%{") }.joinToString("\n") { it.replaceFirst("%{", "\${") }
        var n = 0
        for (t in listOf(toc, sc.prompt, sc.memory, sc.authorsNote)) for (m in PH.findAll(t)) {
            val (order, keyRaw, default, title, desc) = m.destructured
            val key = keyRaw.trim()
            n++
            val hasDefault = m.groups[3] != null
            val old = found[key]
            found[key] = Placeholder(key,
                old?.default?.takeIf { it.isNotEmpty() } ?: (if (hasDefault) default else ""),
                old?.title?.takeIf { it.isNotEmpty() } ?: title.trim(),
                old?.description?.takeIf { it.isNotEmpty() } ?: desc.trim(),
                if (old != null && old.order < 1000) old.order else order.toIntOrNull() ?: (1000 + n))
        }
        for (p in sc.placeholders) if (p.key !in found) found[p.key] = p
        return found.values.sortedBy { it.order }
    }

    fun fill(text: String, values: Map<String, String>): String {
        val lines = text.split("\n").toMutableList()
        while (lines.isNotEmpty() && lines[0].startsWith("%{")) lines.removeAt(0)
        return PH.replace(lines.joinToString("\n")) { m -> values[m.groupValues[2].trim()] ?: m.groups[3]?.value ?: "" }
    }

    /** Do / Say / Story input → a NovelAI text-adventure line starting with "> ". */
    fun action(kind: String, input: String): String {
        var t = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (t.isEmpty()) return ""
        if (kind == "story") return "> $t"
        if (kind == "say") {
            t = t.trim('"', '“', '”')
            if (t.isEmpty()) return ""
            val end = t.last()
            val verb = when (end) { '?' -> "ask"; '!' -> "yell"; else -> "say" }
            if (end !in ".?!") t += "."
            return "> You $verb, \"${t[0].uppercaseChar()}${t.substring(1)}\""
        }
        val low = t.lowercase()
        for (lead in listOf("you ", "i ")) if (low.startsWith(lead)) { t = t.substring(lead.length); break }
        if (t.isEmpty()) return ""
        if (t.last() !in ".?!") t += "."
        val first = if (t.length > 1 && t[0].isUpperCase() && t[1].isUpperCase()) t else t[0].lowercaseChar() + t.substring(1)
        return "> You $first"
    }

    fun attg(genre: String, tags: List<String>): String {
        val parts = mutableListOf<String>()
        if (tags.isNotEmpty()) parts += "Tags: " + tags.joinToString(", ")
        if (genre.isNotBlank()) parts += "Genre: " + genre.trim()
        return if (parts.isEmpty()) "" else "[ ${parts.joinToString("; ")} ]"
    }

    fun splitTags(text: String) = text.replace(";", ",").split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""

    fun fromJson(o: JsonObject, source: String): Scenario {
        val tagsAll = (o["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
        val ctx = o["context"] as? JsonArray
        val prefix = ((o["settings"] as? JsonObject)?.get("prefix") as? JsonPrimitive)?.contentOrNull ?: ""
        val novelai = ctx != null || o.containsKey("scenarioVersion")
        val isTa = { t: String -> t.lowercase() in setOf("text adventure", "textadventure") }
        val adventure = o.s("mode") == "adventure" || "textadventure" in prefix.replace("_", "") || tagsAll.any(isTa)
        val ph = (o["placeholders"] as? JsonArray)?.mapNotNull { p ->
            val po = p as? JsonObject ?: return@mapNotNull null
            val key = po.s("key").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Placeholder(key, po.s("defaultValue"), po.s("description"), po.s("longDescription"),
                (po["order"] as? JsonPrimitive)?.intOrNull ?: 1000)
        } ?: emptyList()
        return Scenario(
            title = o.s("title").ifBlank { "Imported scenario" }, author = o.s("author"), description = o.s("description"),
            mode = if (adventure) "adventure" else "story", genre = o.s("genre"), tags = tagsAll.filterNot(isTa),
            memory = if (novelai && !o.containsKey("memory")) (ctx?.getOrNull(0) as? JsonObject)?.s("text") ?: "" else o.s("memory"),
            authorsNote = if (novelai && !o.containsKey("authorsNote")) (ctx?.getOrNull(1) as? JsonObject)?.s("text") ?: "" else o.s("authorsNote"),
            prompt = o.s("prompt"), placeholders = ph, source = source)
    }

    fun parseFile(text: String, source: String): Scenario {
        val e = try { JSON.parseToJsonElement(text) } catch (ex: Exception) { throw ApiError("That file isn't a scenario.") }
        val o = (if (e is JsonArray) e.firstOrNull() else e) as? JsonObject ?: throw ApiError("That file isn't a scenario.")
        if (!o.containsKey("prompt")) throw ApiError("That file doesn't look like a scenario.")
        return fromJson(o, source)
    }

    fun toJson(sc: Scenario) = buildJsonObject {
        put("title", sc.title); put("author", sc.author); put("description", sc.description); put("mode", sc.mode)
        put("genre", sc.genre); put("tags", buildJsonArray { sc.tags.forEach { add(JsonPrimitive(it)) } })
        put("memory", sc.memory); put("authorsNote", sc.authorsNote); put("prompt", sc.prompt)
    }

    @OptIn(ExperimentalResourceApi::class)
    suspend fun builtin(): List<Scenario> = try {
        (JSON.parseToJsonElement(Res.readBytes("files/scenarios.json").decodeToString()) as JsonArray)
            .filterIsInstance<JsonObject>().map { fromJson(it, "builtin") }
    } catch (e: Exception) { emptyList() }

    val userDir: Path get() = (platform.modelsDir.toPath().parent ?: platform.modelsDir.toPath()) / "scenarios"

    fun user(): List<Scenario> = try {
        if (!fileSystem.exists(userDir)) emptyList()
        else fileSystem.list(userDir).filter { it.name.endsWith(".json") || it.name.endsWith(".scenario") }.mapNotNull {
            try { parseFile(fileSystem.read(it) { readUtf8() }, it.toString()) } catch (e: Exception) { null }
        }
    } catch (e: Exception) { emptyList() }

    fun saveUser(sc: Scenario, raw: String? = null): Scenario {
        fileSystem.createDirectories(userDir)
        val safe = sc.title.map { if (it.isLetterOrDigit() || it in "-_ ") it else '_' }.joinToString("").trim().replace(' ', '_').take(48).ifBlank { "scenario" }
        var path = userDir / "$safe.json"
        var n = 2
        while (fileSystem.exists(path)) path = userDir / "${safe}_${n++}.json"
        fileSystem.write(path) { writeUtf8(raw ?: toJson(sc).toString()) }
        return sc.copy(source = path.toString())
    }
}

// ---------------------------------------------------------------------------- UI

@Composable
private fun Card(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    val shape = if (p.square) RoundedCornerShape(0) else RoundedCornerShape(10.dp)
    Box(modifier.border(1.dp, if (p.retro) p.text.copy(alpha = 0.6f) else p.accent.copy(alpha = 0.7f), shape)
        .background(p.panel, shape).clickable { onClick() }.padding(14.dp)) { content() }
}

@Composable
fun ScenarioCard(sc: Scenario, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Card(modifier, onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sc.title, Modifier.weight(1f), color = p.bright, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text("▶", color = if (p.retro) p.text else p.accent)
            }
            Dim("by ${sc.author.ifBlank { "unknown" }}" + if (sc.source != "builtin") "  ·  yours" else "")
            val chips = listOf(if (sc.adventure) "Text adventure" else "Storyteller") + listOfNotNull(sc.genre.ifBlank { null }) + sc.tags.take(4)
            Text(chips.joinToString("  ") { if (p.retro) "[$it]" else it }, style = MaterialTheme.typography.labelSmall, color = p.dim)
            Text(sc.description.ifBlank { sc.prompt.take(200) }, style = MaterialTheme.typography.bodyMedium, color = p.text,
                maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun StoryStart(app: AppState, wide: Boolean) {
    val s = app.story
    val p = LocalPalette.current
    var all by remember { mutableStateOf<List<Scenario>>(emptyList()) }
    var shown by remember { mutableStateOf<List<Scenario>>(emptyList()) }
    var opened by remember { mutableStateOf<Scenario?>(null) }
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { all = Scenarios.builtin() + Scenarios.user(); shown = all.shuffled().take(3) }
    val acc = if (p.retro) p.text else p.accent
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (wide) 28.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(headingText("Let's start writing!", p), color = acc, fontWeight = FontWeight.Bold, fontSize = if (wide) 30.sp else 24.sp,
            style = MaterialTheme.typography.headlineMedium)
        Section("Genre and tags") {
            Dim("Give your story a genre and some tags. They go at the top of Memory as [ Tags: …; Genre: … ], so the AI knows what kind of story this is.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostButton("🎲", { s.genre = Scenarios.GENRES.random() })
                HGap(6)
                Field(s.genre, { s.genre = it }, Modifier.weight(1f), placeholder = "Genre, e.g. fantasy, thriller")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GhostButton("🎲", { s.tags = Scenarios.TAGS.shuffled().take(3).joinToString(", ") })
                HGap(6)
                Field(s.tags, { s.tags = it }, Modifier.weight(1f), placeholder = "Tags, e.g. magic, gardening")
            }
        }
        Heading("Next, what kind of experience do you want?")
        val modeCard = @Composable { mod: Modifier, icon: String, title: String, text: String, mode: String ->
            Card(mod, { s.beginBlank(mode) }) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(icon, fontSize = 24.sp, color = acc)
                    Text(headingText(title, p), color = acc, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(text, color = p.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            modeCard(Modifier.weight(1f), "✎", "Storyteller", "Write alongside the AI to flesh out your writing and ideas.", "story")
            modeCard(Modifier.weight(1f), "⚔", "Text Adventure", "Begin an AI-generated quest using words and actions: Do, Say, or add to the Story.", "adventure")
        } else {
            modeCard(Modifier.fillMaxWidth(), "✎", "Storyteller", "Write alongside the AI to flesh out your writing and ideas.", "story")
            modeCard(Modifier.fillMaxWidth(), "⚔", "Text Adventure", "Begin an AI-generated quest using words and actions: Do, Say, or add to the Story.", "adventure")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Can't think of any ideas?", color = acc, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text("Pick one of ours to get started.", color = p.text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            }
            GhostButton("Shuffle", { shown = all.shuffled().take(3) })
        }
        val cards = shown.map { sc -> @Composable { mod: Modifier -> ScenarioCard(sc, { opened = sc }, mod) } } +
            listOf(@Composable { mod: Modifier ->
                Card(mod, { browsing = true }) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(headingText("View all scenarios", p), color = acc, fontWeight = FontWeight.Bold)
                        Dim("Browse, search and import")
                    }
                }
            })
        if (wide) cards.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { row.forEach { it(Modifier.weight(1f).heightIn(min = 150.dp)) } }
        } else cards.forEach { it(Modifier.fillMaxWidth()) }
        Gap(12)
    }
    opened?.let { sc -> ScenarioDialog(sc, { opened = null }) { values -> opened = null; s.beginScenario(sc, values) } }
    if (browsing) ScenarioBrowser(app, all, { browsing = false }, { all = it }) { sc -> browsing = false; opened = sc }
}

/** Retro/soviet/vapor/metro heading treatment, like the desktop's heading_text. */
fun headingText(base: String, p: Palette): String = when {
    p.retro -> "> ${base.uppercase()}"
    p.style == "soviet" -> "★ ${base.uppercase()}"
    p.style == "metro" -> base.lowercase()
    else -> base
}

@Composable
fun ScenarioDialog(sc: Scenario, onDismiss: () -> Unit, onStart: (Map<String, String>) -> Unit) {
    val p = LocalPalette.current
    val ph = remember(sc) { Scenarios.placeholders(sc) }
    val values = remember(sc) { mutableStateMapOf<String, String>().apply { ph.forEach { put(it.key, it.default) } } }
    AlertDialog(onDismiss, containerColor = p.panel,
        title = { Text(sc.title, color = p.bright, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Dim((listOf(if (sc.adventure) "Text adventure" else "Storyteller") + listOfNotNull(sc.genre.ifBlank { null }) + sc.tags).joinToString(" · ") +
                    if (sc.author.isNotBlank()) "  — by ${sc.author}" else "")
                if (sc.description.isNotBlank()) Text(sc.description, color = p.text, style = MaterialTheme.typography.bodyMedium)
                ph.forEach { pl ->
                    Field(values[pl.key] ?: "", { values[pl.key] = it }, label = pl.title.ifBlank { pl.key },
                        placeholder = pl.description.ifBlank { null }, singleLine = pl.key != "opening", minLines = if (pl.key == "opening") 3 else 1)
                }
                Heading("Opening")
                Box(Modifier.fillMaxWidth().background(p.field).border(1.dp, p.faint).padding(10.dp)) {
                    Text(Scenarios.fill(sc.prompt, values), color = p.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { PrimaryButton("Start", { onStart(values.toMap()) }) },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = p.dim) } })
}

@Composable
fun ScenarioBrowser(app: AppState, all: List<Scenario>, onDismiss: () -> Unit, onChanged: (List<Scenario>) -> Unit, onPick: (Scenario) -> Unit) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("") }
    var list by remember { mutableStateOf(all) }
    val opener = rememberTextOpener { text ->
        try {
            val sc = Scenarios.parseFile(text, "imported")
            val saved = Scenarios.saveUser(sc, text)
            list = listOf(saved) + list
            onChanged(list)
            app.flash("Imported “${sc.title}”.")
        } catch (e: Exception) { app.error("Import", errText(e)) }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding().imePadding().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading("Scenarios", Modifier.weight(1f))
                GhostButton("Import…", { opener() })
                HGap(6)
                GhostButton("Close", onDismiss)
            }
            Field(query, { query = it }, placeholder = "Search titles, tags, genres…")
            Chooser(null, listOf("All" to "", "Storyteller" to "story", "Text adventure" to "adventure", "Yours" to "user"), kind, { kind = it })
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val q = query.trim().lowercase()
                val shown = list.filter { sc ->
                    (q.isEmpty() || q in (sc.title + " " + sc.description + " " + sc.genre + " " + sc.tags.joinToString(" ")).lowercase()) &&
                        when (kind) { "user" -> sc.source != "builtin"; "" -> true; else -> sc.mode == kind }
                }
                if (shown.isEmpty()) Dim("No scenarios match.")
                shown.forEach { sc -> ScenarioCard(sc, { onPick(sc) }, Modifier.fillMaxWidth()) }
            }
        }
    }
}

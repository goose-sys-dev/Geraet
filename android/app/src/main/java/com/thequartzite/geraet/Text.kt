package com.thequartzite.geraet

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.add

/** Generation knobs shared by Story and Chat. */
class GenSettings(private val app: AppState, private val prefix: String, maxTokens: Int, temperature: Float, minP: Float) {
    var maxTokens by mutableIntStateOf(app.prefs.int("${prefix}_max", maxTokens))
    var temperature by mutableFloatStateOf(app.prefs.float("${prefix}_temp", temperature))
    var topP by mutableFloatStateOf(app.prefs.float("${prefix}_topp", 0.95f))
    var topK by mutableIntStateOf(app.prefs.int("${prefix}_topk", 0))
    var minP by mutableFloatStateOf(app.prefs.float("${prefix}_minp", minP))
    var freq by mutableFloatStateOf(app.prefs.float("${prefix}_freq", 0f))
    var pres by mutableFloatStateOf(app.prefs.float("${prefix}_pres", 0f))

    fun save() {
        app.save("${prefix}_max", maxTokens); app.save("${prefix}_temp", temperature); app.save("${prefix}_topp", topP)
        app.save("${prefix}_topk", topK); app.save("${prefix}_minp", minP); app.save("${prefix}_freq", freq); app.save("${prefix}_pres", pres)
    }

    fun r3(f: Float) = Math.round(f * 1000) / 1000.0
    fun fill(b: kotlinx.serialization.json.JsonObjectBuilder) {
        b.put("max_tokens", maxTokens); b.put("temperature", r3(temperature)); b.put("top_p", r3(topP))
        b.put("min_p", r3(minP)); b.put("frequency_penalty", r3(freq)); b.put("presence_penalty", r3(pres))
        if (topK > 0) b.put("top_k", topK)
    }
}

@Composable
fun GenSettingsPanel(g: GenSettings) {
    Section("Generation") {
        SliderRow("Max tokens", g.maxTokens.toFloat(), 1f..2048f, { g.maxTokens = it.toInt() }, decimals = 0)
        SliderRow("Temperature", g.temperature, 0f..2f, { g.temperature = it })
        SliderRow("Top-p", g.topP, 0f..1f, { g.topP = it })
        SliderRow("Top-k (0 = off)", g.topK.toFloat(), 0f..500f, { g.topK = it.toInt() }, decimals = 0)
        SliderRow("Min-p", g.minP, 0f..1f, { g.minP = it }, decimals = 3)
        SliderRow("Frequency penalty", g.freq, -2f..2f, { g.freq = it })
        SliderRow("Presence penalty", g.pres, -2f..2f, { g.pres = it })
    }
}

/** Text model picker with a refresh-from-NovelAI button. */
@Composable
fun ModelPicker(app: AppState, value: String, onChange: (String) -> Unit) {
    var models by remember { mutableStateOf(app.prefs.str("text_models", NovelAI.fallbackTextModels.joinToString(",")).split(",")) }
    Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
        Chooser("Model", (models + value).distinct().filter { it.isNotBlank() }.map { it to it }, value, onChange, Modifier.weight(1f))
        HGap(8)
        GhostButton("⟳", {
            app.run("Couldn't load text models", { NovelAI.textModels(app.token) }, onOk = { list ->
                models = list; app.save("text_models", list.joinToString(","))
                if (value !in list) onChange(list.first())
                app.flash("Loaded ${list.size} text model(s).")
            })
        })
    }
}

// ---------------------------------------------------------------------------- Story

class StoryState(private val app: AppState) {
    var text by mutableStateOf(TextFieldValue(app.prefs.str("story_text")))
    var memory by mutableStateOf(app.prefs.str("story_memory"))
    var note by mutableStateOf(app.prefs.str("story_note"))
    var stops by mutableStateOf(app.prefs.str("story_stops"))
    var model by mutableStateOf(app.prefs.str("story_model", "glm-4-6"))
    val gen = GenSettings(app, "story", 150, 1.0f, 0.05f)
    var running by mutableStateOf(false)
    var genStart by mutableIntStateOf(-1)
    var genLen by mutableIntStateOf(0)
    private var cancelled = false
    private var job: Job? = null

    fun persist() {
        app.save("story_text", text.text); app.save("story_memory", memory); app.save("story_note", note)
        app.save("story_stops", stops); app.save("story_model", model); gen.save()
    }

    private fun buildPrompt(): String {
        var story = text.text
        val n = note.trim()
        if (n.isNotEmpty()) {
            val lines = story.split("\n").toMutableList()
            lines.add(maxOf(0, lines.size - 3), "[ Author's note: $n ]")
            story = lines.joinToString("\n")
        }
        val m = memory.trim()
        return if (m.isNotEmpty()) "$m\n\n$story" else story
    }

    fun send() {
        if (running) return
        if (app.token.isBlank()) return app.error("No API token", "Add your NovelAI token in Settings first.")
        val prompt = buildPrompt()
        if (prompt.isBlank()) return app.flash("Write the start of a story first.")
        val stopList = stops.split(",").map { it.replace("\\n", "\n").replace("\\t", "\t") }.filter { it.trim().isNotEmpty() }.take(4)
        val body: JsonObject = buildJsonObject {
            put("model", model.trim()); put("prompt", prompt); put("stream", true); gen.fill(this)
            if (stopList.isNotEmpty()) putJsonArray("stop") { stopList.forEach { add(it) } }
        }
        persist()
        genStart = text.text.length; genLen = 0
        running = true; cancelled = false
        app.busy("story", true); app.status = "Writing…"
        val token = app.token
        job = app.scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    NovelAI.streamText(token, false, body, { cancelled }, { st -> app.scope.launch { app.status = st } }) { chunk ->
                        app.scope.launch {
                            val t = text.text + chunk
                            genLen += chunk.length
                            text = TextFieldValue(t, TextRange(t.length))
                        }
                    }
                }
                if (genLen > 0) app.mascot(GooseState.DONE, 4000)
                app.status = if (genLen > 0) "Ready." else "Finished (no text returned)."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { app.error("Text generation failed", e.message ?: e.toString())
            } finally { running = false; app.busy("story", false); persist() }
        }
    }

    fun stop() { cancelled = true }

    private fun removeLast(): Boolean {
        if (genStart < 0 || genLen <= 0 || genStart + genLen > text.text.length) { genStart = -1; genLen = 0; return false }
        val t = text.text.removeRange(genStart, genStart + genLen)
        text = TextFieldValue(t, TextRange(t.length))
        genStart = -1; genLen = 0
        return true
    }
    fun undo() { removeLast(); persist() }
    fun retry() { if (removeLast()) send() }
    fun clear() { text = TextFieldValue(""); memory = ""; note = ""; genStart = -1; genLen = 0; persist() }
}

/** Tints the latest AI continuation so you can see what the model wrote. */
private class AiTint(val start: Int, val len: Int, val color: androidx.compose.ui.graphics.Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (start < 0 || len <= 0 || start + len > text.length) return TransformedText(text, OffsetMapping.Identity)
        val out = buildAnnotatedString {
            append(text.subSequence(0, start))
            withStyle(SpanStyle(color = color)) { append(text.subSequence(start, start + len)) }
            append(text.subSequence(start + len, text.length))
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}

@Composable
fun StoryScreen(app: AppState, wide: Boolean) {
    val s = app.story
    val p = LocalPalette.current
    val ctx = app.context
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) app.run("Couldn't save", {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(s.text.text.toByteArray()) } }, onOk = { app.flash("Story saved.") })
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.run("Couldn't open", { String(Storage.read(ctx, uri)) }, onOk = {
            s.text = TextFieldValue(it); s.genStart = -1; s.genLen = 0; s.persist() })
    }
    val editor = @Composable { mod: Modifier ->
        Box(mod.background(p.field).border(1.dp, p.faint).padding(10.dp)) {
            BasicTextField(
                s.text, { s.text = it }, Modifier.fillMaxSize(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text, fontSize = if (p.retro) 16.sp else 17.sp),
                cursorBrush = SolidColor(p.text),
                visualTransformation = AiTint(s.genStart, s.genLen, p.ai),
                decorationBox = { inner ->
                    if (s.text.text.isEmpty()) Dim("Start writing your story. Press Send and the AI continues it.")
                    inner()
                },
            )
        }
    }
    val actions = @Composable {
        ButtonRow {
            if (s.running) { PrimaryButton("Writing…", {}, Modifier.weight(1f), enabled = false); GhostButton("Stop", { s.stop() }) }
            else {
                PrimaryButton("Send", { s.send() }, Modifier.weight(1f))
                GhostButton("Retry", { s.retry() }, enabled = s.genLen > 0)
                GhostButton("Undo", { s.undo() }, enabled = s.genLen > 0)
            }
        }
    }
    val side = @Composable {
        ModelPicker(app, s.model) { s.model = it }
        Heading("Memory"); Field(s.memory, { s.memory = it }, singleLine = false, minLines = 3, placeholder = "Always sent at the top: setting, characters, style…")
        Heading("Author's note"); Field(s.note, { s.note = it }, singleLine = false, minLines = 2, placeholder = "e.g. Style: gothic, slow-burn.")
        Heading("Stop sequences"); Field(s.stops, { s.stops = it }, placeholder = "comma separated, \\n for newline")
        GenSettingsPanel(s.gen)
        ButtonRow {
            GhostButton("Open…", { opener.launch(arrayOf("text/*")) }, Modifier.weight(1f))
            GhostButton("Save…", { saver.launch("story.txt") }, Modifier.weight(1f))
            GhostButton("New", { s.clear() }, Modifier.weight(1f))
        }
        Dim("${s.text.text.split(Regex("\\s+")).count { it.isNotBlank() }} words")
    }
    if (wide) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                editor(Modifier.weight(1f).fillMaxWidth()); actions()
            }
            Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { side() }
        }
    } else {
        var showSide by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSide) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { side() }
            } else editor(Modifier.weight(1f).fillMaxWidth())
            actions()
            GhostButton(if (showSide) "◂ Back to story" else "Memory, note & settings ▸", { showSide = !showSide }, Modifier.fillMaxWidth())
        }
    }
}

// ---------------------------------------------------------------------------- Chat

data class ChatMsg(val role: String, val content: String)

class ChatState(private val app: AppState) {
    val messages = mutableStateListOf<ChatMsg>().apply {
        val saved = app.prefs.str("chat_messages")
        if (saved.isNotBlank()) try {
            (JSON.parseToJsonElement(saved) as kotlinx.serialization.json.JsonArray).forEach {
                add(ChatMsg(it.str("role") ?: "user", it.str("content") ?: ""))
            }
        } catch (_: Exception) {}
    }
    var input by mutableStateOf("")
    var system by mutableStateOf(app.prefs.str("chat_system"))
    var model by mutableStateOf(app.prefs.str("chat_model", "glm-4-6"))
    val gen = GenSettings(app, "chat", 1024, 0.8f, 0f)
    var running by mutableStateOf(false)
    private var cancelled = false

    fun persist() {
        val arr = kotlinx.serialization.json.buildJsonArray {
            messages.takeLast(200).forEach { m -> addJsonObject { put("role", m.role); put("content", m.content) } }
        }
        app.save("chat_messages", arr.toString()); app.save("chat_system", system); app.save("chat_model", model); gen.save()
    }

    fun send() {
        val t = input.trim()
        if (running || t.isEmpty()) return
        if (app.token.isBlank()) return app.error("No API token", "Add your NovelAI token in Settings first.")
        messages += ChatMsg("user", t); input = ""
        start()
    }

    fun regenerate() {
        if (running || messages.lastOrNull()?.role != "assistant") return
        messages.removeAt(messages.lastIndex); start()
    }

    private fun start() {
        val body = buildJsonObject {
            put("model", model.trim()); put("stream", true); gen.fill(this)
            putJsonArray("messages") {
                if (system.isNotBlank()) addJsonObject { put("role", "system"); put("content", system.trim()) }
                messages.forEach { m -> addJsonObject { put("role", m.role); put("content", m.content) } }
            }
        }
        messages += ChatMsg("assistant", "")
        running = true; cancelled = false
        app.busy("chat", true); app.status = "Waiting for reply…"
        persist()
        val token = app.token
        app.scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    NovelAI.streamText(token, true, body, { cancelled }, { st -> app.scope.launch { app.status = st } }) { chunk ->
                        app.scope.launch {
                            val last = messages.last()
                            messages[messages.lastIndex] = last.copy(content = last.content + chunk)
                        }
                    }
                }
                app.status = "Ready."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { app.error("Chat failed", e.message ?: e.toString())
            } finally {
                if (messages.lastOrNull()?.let { it.role == "assistant" && it.content.isEmpty() } == true) messages.removeAt(messages.lastIndex)
                running = false; app.busy("chat", false); persist()
            }
        }
    }

    fun stop() { cancelled = true }
    fun clear() { messages.clear(); persist() }
}

@Composable
fun ChatScreen(app: AppState, wide: Boolean) {
    val s = app.chat
    val p = LocalPalette.current
    val list = rememberLazyListState()
    LaunchedEffect(s.messages.size, s.messages.lastOrNull()?.content?.length) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(s.messages.lastIndex)
    }
    val conversation = @Composable { mod: Modifier ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().background(p.field).border(1.dp, p.faint).padding(10.dp),
                state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.messages.isEmpty()) item { Dim("Start a conversation below.") }
                itemsIndexed(s.messages) { _, m ->
                    Column {
                        Text(if (m.role == "user") "You" else "AI", style = MaterialTheme.typography.titleSmall,
                            color = if (m.role == "user") p.text else p.ai)
                        Text(m.content.ifEmpty { "…" }, style = MaterialTheme.typography.bodyLarge, color = p.text)
                    }
                }
            }
            Field(s.input, { s.input = it }, singleLine = false, minLines = 2, placeholder = "Message…")
            ButtonRow {
                if (s.running) { PrimaryButton("Replying…", {}, Modifier.weight(1f), enabled = false); GhostButton("Stop", { s.stop() }) }
                else {
                    PrimaryButton("Send", { s.send() }, Modifier.weight(1f))
                    GhostButton("Regenerate", { s.regenerate() }, enabled = s.messages.lastOrNull()?.role == "assistant")
                    GhostButton("Clear", { s.clear() })
                }
            }
        }
    }
    val side = @Composable {
        ModelPicker(app, s.model) { s.model = it }
        Heading("System prompt")
        Field(s.system, { s.system = it }, singleLine = false, minLines = 3, placeholder = "Optional: who the assistant should be…")
        GenSettingsPanel(s.gen)
    }
    if (wide) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            conversation(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) { side() }
        }
    } else {
        var showSide by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSide) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { side() }
            else conversation(Modifier.weight(1f))
            GhostButton(if (showSide) "◂ Back to chat" else "Model & settings ▸", { showSide = !showSide }, Modifier.fillMaxWidth())
        }
    }
}

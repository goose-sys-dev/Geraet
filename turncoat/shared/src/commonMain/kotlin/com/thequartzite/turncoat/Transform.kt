package com.thequartzite.turncoat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.PI
import kotlin.math.sin

/** The Transform tab: view a character's change stage by stage, like a little stage show. */
class TransformState(private val app: AppState) {
    private val prefs = app.prefs
    var chosen by mutableStateOf(prefs.str("tf_char", "marion"))
    var path by mutableStateOf(prefs.str("tf_path", "werewolf"))
    var stage by mutableIntStateOf(0)
    var mood by mutableStateOf<String?>(null)
    var event by mutableStateOf("calm")
    /** speech lines per character|path|stage */
    private val lines = mutableMapOf<String, List<String>>()
    var linesVersion by mutableIntStateOf(0)
    var drafting by mutableStateOf(false)

    init {
        try {
            (JSON.parseToJsonElement(prefs.str("tf_lines", "{}")) as JsonObject).forEach { (k, v) ->
                lines[k] = (v as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            }
        } catch (_: Exception) {}
    }

    fun choose(id: String) { chosen = id; stage = 0; mood = null; prefs.put("tf_char", id) }
    fun choosePath(p: String) { path = p; mood = null; prefs.put("tf_path", p) }

    private fun lineKey(stage: Int) = "$chosen|$path|$stage"
    fun linesFor(stage: Int): List<String> = lines[lineKey(stage)] ?: emptyList()
    fun setLines(stage: Int, l: List<String>) {
        lines[lineKey(stage)] = l.map { it.trim() }.filter { it.isNotEmpty() }
        prefs.put("tf_lines", JsonObject(lines.mapValues { e -> JsonArray(e.value.map { JsonPrimitive(it) }) }).toString())
        linesVersion++
    }

    /** Has the story AI write a few things this character might say at this stage. */
    fun draftLines(stage: Int) {
        val t = Cast.byId[chosen] ?: return
        if (app.token.isBlank()) { app.error("No API token", "Add your NovelAI token in Settings first."); return }
        val stageName = Stages.name(path, stage)
        val body = buildJsonObject {
            put("model", app.textModel); put("stream", true); put("max_tokens", 200); put("temperature", 0.9)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content",
                    "You write short in-character spoken lines for a character in a transformation story. Output 6 lines, " +
                    "one per line, each under 12 words, no numbering, no quotation marks, no stage directions. PG-13, nothing sexual.") }
                addJsonObject { put("role", "user"); put("content",
                    "${t.name}, an adult ${t.role.lowercase()} (${t.looks}). They're turning into a $path and are now at the " +
                    "'$stageName' stage (stage $stage of 4). What might they say?") }
            }
        }
        drafting = true
        val sb = StringBuilder()
        app.scope.launch {
            try {
                withContext(IO) { NovelAI.streamText(app.token, true, body, { false }, {}) { sb.append(it) } }
                val got = sb.toString().split("\n").map { it.trim().trim('"', '“', '”', '-', '•', ' ').replace(Regex("^\\d+[.)]\\s*"), "") }
                    .filter { it.isNotEmpty() }.take(8)
                if (got.isNotEmpty()) setLines(stage, linesFor(stage) + got)
            } catch (e: Exception) { app.error("Couldn't write lines", errText(e)) }
            finally { drafting = false }
        }
    }
}

// ---------------------------------------------------------------------------- the stage view

/** One running effect in the viewer. */
private class Fx {
    val fade = Animatable(1f)
    val flash = Animatable(0f)
    val shake = Animatable(0f)
    val act = Animatable(0f)
    var action by mutableStateOf("")
    var speech by mutableStateOf<String?>(null)
}

@Composable
private fun StageView(app: AppState, fx: Fx, modifier: Modifier, onTap: () -> Unit) {
    val tf = app.tf
    val art = app.outbreak.art
    val t = Cast.byId[tf.chosen] ?: return
    val key = tf.mood?.let { OutbreakArt.moodKey(t.id, tf.path, tf.stage, it) } ?: OutbreakArt.stageKey(t.id, tf.path, tf.stage)
    val bmp = art.get(key) ?: art.best(t.id, tf.path, tf.stage)
    var wobble by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tf.event) {
        while (tf.event == "heat") { wobble += 0.15f; delay(40) }
        wobble = 0f
    }
    val a = fx.act.value
    val (dx, dy, sc) = when (fx.action) {
        "lunge" -> Triple(0f, -10f * sin(a * PI.toFloat()), 1f + 0.16f * sin(a * PI.toFloat()))
        "dodge" -> Triple(-90f * sin(a * PI.toFloat()), 0f, 1f)
        "blow" -> Triple(0f, 0f, 1f + 0.05f * sin(a * PI.toFloat() * 2))
        else -> Triple(0f, 0f, 1f)
    }
    val sh = fx.shake.value
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFF7F7F5)).pointerInput(Unit) { detectTapGestures { onTap() } }) {
        if (bmp != null) Image(bmp, t.name, Modifier.fillMaxSize().graphicsLayer {
            translationX = dx * density / 2 + sh * 14f * sin(sh * 40f) + (if (tf.event == "heat") 3f * sin(wobble * 6f) else 0f)
            translationY = dy * density / 2
            scaleX = sc; scaleY = sc
            alpha = fx.fade.value
        }, contentScale = ContentScale.Fit)
        else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Goose(if (art.current != null) GooseState.WORK else GooseState.IDLE, 72.dp, Color(0xFFF7F7F5))
            Text(if (OutbreakArt.stageKey(t.id, tf.path, tf.stage) in art.queued) "Drawing…" else "Not drawn yet — press Draw",
                color = Color(0xFF555555), style = MaterialTheme.typography.bodySmall)
        }
        // events
        when (tf.event) {
            "heat" -> Box(Modifier.fillMaxSize().background(Color(0x40FF7A1A)))
            "moon" -> {
                Box(Modifier.fillMaxSize().background(Color(0x66B0001E)))
                Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Transparent, Color(0xAA1A0005)), radius = 900f)))
                Box(Modifier.align(Alignment.TopEnd).padding(14.dp).size(46.dp).clip(RoundedCornerShape(50))
                    .background(Brush.radialGradient(listOf(Color(0xFFFFD6D6), Color(0xFFE0303A)))))
            }
        }
        if (fx.action == "blow" && a > 0f) Box(Modifier.align(Alignment.Center).size((40 + 220 * a).dp).clip(RoundedCornerShape(50))
            .border(3.dp, Color.White.copy(alpha = (1f - a) * 0.8f), RoundedCornerShape(50)))
        if (fx.flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = fx.flash.value)))
        Text("Stage ${tf.stage}", Modifier.align(Alignment.TopStart).padding(8.dp), color = Color(0xFF333333), style = MaterialTheme.typography.labelMedium)
        fx.speech?.let { line ->
            Column(Modifier.align(Alignment.TopCenter).padding(top = 28.dp, start = 16.dp, end = 16.dp)
                .background(Color.White, RoundedCornerShape(10.dp)).border(1.dp, Color(0xFFBBBBBB), RoundedCornerShape(10.dp)).padding(10.dp)) {
                Text(t.name, color = Color(0xFF6A3FD0), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                Text(line, color = Color.Black, style = MaterialTheme.typography.bodyMedium)
            }
        }
        // progress and name plate
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF1E1A24))) {
                Box(Modifier.fillMaxWidth(tf.stage / Stages.TURNED.toFloat()).height(6.dp).background(Color(0xFFE45FC4)))
            }
            Text(t.name, Modifier.fillMaxWidth().background(Color(0xFFB9A5F5)).padding(3.dp), color = Color.Black,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------------------- the tab

@Composable
fun TransformScreen(app: AppState, wide: Boolean) {
    val tf = app.tf
    val o = app.outbreak
    val art = o.art
    val p = LocalPalette.current
    @Suppress("UNUSED_VARIABLE") val cv = o.castVersion
    @Suppress("UNUSED_VARIABLE") val lv = tf.linesVersion
    val t = Cast.byId[tf.chosen] ?: Cast.builtin[0].also { tf.choose(it.id) }
    val fx = remember { Fx() }
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Template?>(null) }
    var creating by remember { mutableStateOf(false) }
    var editLines by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }

    fun say(line: String) {
        scope.launch { fx.speech = line; delay(3200); if (fx.speech == line) fx.speech = null }
    }
    fun goTo(s: Int, flash: Boolean = true) {
        scope.launch {
            if (flash) {
                launch { fx.flash.snapTo(0.9f); fx.flash.animateTo(0f, tween(600)) }
                launch { fx.shake.snapTo(1f); fx.shake.animateTo(0f, tween(500)) }
            }
            fx.fade.snapTo(0.25f)
            tf.stage = s; tf.mood = null
            fx.fade.animateTo(1f, tween(450))
            tf.linesFor(s).randomOrNull()?.let { say(it) }
        }
    }
    fun action(name: String) {
        scope.launch { fx.action = name; fx.act.snapTo(0f); fx.act.animateTo(1f, tween(if (name == "blow") 700 else 450, easing = FastOutSlowInEasing)); fx.act.snapTo(0f); fx.action = "" }
    }

    val roster = @Composable {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Cast.templates, key = { it.id }) { c ->
                val sel = c.id == tf.chosen
                Column(Modifier.width(76.dp).border(if (sel) 2.dp else 1.dp, if (sel) Color(0xFFF7C332) else p.faint).clickable { tf.choose(c.id) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.72f).background(Color(0xFFF4F4F2)), contentAlignment = Alignment.Center) {
                        art.get(OutbreakArt.stageKey(c.id, tf.path, 0))?.let { Image(it, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            ?: Text(c.name.take(2), color = Color(0xFF777777), fontWeight = FontWeight.Bold)
                    }
                    Text(c.name, Modifier.fillMaxWidth().padding(2.dp), color = p.text, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, textAlign = TextAlign.Center)
                }
            }
            item {
                Box(Modifier.width(76.dp).aspectRatio(0.6f).border(1.dp, p.faint).clickable { creating = true }, contentAlignment = Alignment.Center) {
                    Text("+\nNew", color = p.accent, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    val controls = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.name + if (t.custom) " (yours)" else "", Modifier.weight(1f), color = p.bright, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            GhostButton(if (t.custom) "Edit" else "Copy & edit", { editing = t })
        }
        Chooser(null, listOf("Werewolf" to "werewolf", "Dragon" to "dragon"), tf.path, { tf.choosePath(it) })
        Text(Stages.name(tf.path, tf.stage), color = p.text, fontWeight = FontWeight.Bold)
        // stage strip
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (s in 0..Stages.TURNED) {
                val k = OutbreakArt.stageKey(t.id, tf.path, s)
                val b = art.get(k)
                Column(Modifier.weight(1f).border(if (s == tf.stage) 2.dp else 1.dp, if (s == tf.stage) Color(0xFFF7C332) else p.faint)
                    .clickable { goTo(s) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.72f).background(Color(0xFFF4F4F2)), contentAlignment = Alignment.Center) {
                        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Text(if (k in art.queued) "…" else "$s", color = Color(0xFF888888))
                    }
                    Text("$s", color = p.text, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val missing = (0..Stages.TURNED).count { !art.has(OutbreakArt.stageKey(t.id, tf.path, it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PrimaryButton(if (playing) "Playing…" else "Play the whole change", {
                if (!playing) scope.launch {
                    playing = true
                    goTo(0, flash = false); delay(1600)
                    for (s in 1..Stages.TURNED) { goTo(s); delay(1700) }
                    playing = false
                }
            }, Modifier.weight(1f))
            GhostButton("Next stage", { goTo((tf.stage + 1) % (Stages.TURNED + 1)) })
        }
        if (missing > 0) GhostButton("Draw ${if (missing == Stages.TURNED + 1) "all 5 stages" else "the $missing missing stage${if (missing > 1) "s" else ""}"} " +
            "(≈${art.costEach(false) + (missing - (if (art.has(OutbreakArt.stageKey(t.id, tf.path, 0))) 0 else 1)) * art.costEach(true)} Anlas)",
            { art.survivor(t.id, tf.path, Stages.TURNED) }, Modifier.fillMaxWidth())
        art.current?.let { Dim("Drawing ${it.replace('_', ' ')}… (${art.queued.size} to go)") }
        Heading("Actions")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("blow" to "Blow", "lunge" to "Lunge", "dodge" to "Dodge").forEach { (k, n) -> GhostButton(n, { action(k) }, Modifier.weight(1f)) }
            GhostButton("Reset", { tf.event = "calm"; tf.mood = null; goTo(0, flash = false) }, Modifier.weight(1f))
        }
        Heading("Events")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("calm" to "Calm", "heat" to "Heat Wave", "moon" to "Blood Moon").forEach { (k, n) ->
                if (tf.event == k) PrimaryButton(n, { tf.event = k }, Modifier.weight(1f)) else GhostButton(n, { tf.event = k }, Modifier.weight(1f))
            }
            GhostButton("Relief", { tf.event = "calm"; fx.flash.let { f -> scope.launch { f.snapTo(0.5f); f.animateTo(0f, tween(500)) } } }, Modifier.weight(1f))
        }
        Heading("Mood")
        Dim("Each mood is drawn once for this stage (≈${art.costEach(true)} Anlas), then kept.")
        val moods = listOf(null to "Auto") + OutbreakArt.MOODS
        moods.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { (k, n) ->
                    val on = tf.mood == k
                    val drawn = k == null || art.has(OutbreakArt.moodKey(t.id, tf.path, tf.stage, k))
                    val click = { tf.mood = k; if (k != null && !drawn) art.mood(t.id, tf.path, tf.stage, k) }
                    if (on) PrimaryButton(n, click, Modifier.weight(1f)) else GhostButton(if (drawn) n else "$n +", click, Modifier.weight(1f))
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        Heading("Speech")
        val ls = tf.linesFor(tf.stage)
        if (ls.isEmpty()) Dim("No lines for this stage yet. Write some, or have the story AI draft them.")
        ls.forEach { line -> Text("“$line”", Modifier.fillMaxWidth().clickable { say(line) }.padding(vertical = 4.dp), color = p.text,
            style = MaterialTheme.typography.bodyMedium) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GhostButton("Say", { ls.randomOrNull()?.let { say(it) } }, Modifier.weight(1f))
            GhostButton("Edit lines", { editLines = true }, Modifier.weight(1f))
            GhostButton(if (tf.drafting) "Writing…" else "Draft with AI", { if (!tf.drafting) tf.draftLines(tf.stage) }, Modifier.weight(1f))
        }
        Dim("Tap the picture to see it full size, save it, or send it to Stitch.")
        Gap(12)
    }
    // side by side only when there's room for a decent picture next to the controls (not an upright iPad)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val roomy = wide && maxWidth >= 900.dp
    if (roomy) Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            val w = minOf(maxWidth, maxHeight * 0.68f)
            StageView(app, fx, Modifier.width(w).height(w / 0.68f)) { zoom = true }
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            roster(); controls()
        }
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        roster()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            StageView(app, fx, Modifier.heightIn(max = if (wide) 640.dp else 460.dp).aspectRatio(0.68f)) { zoom = true }
        }
        controls()
    }
    }
    if (zoom) StageZoom(app, t.id, tf.path, tf.stage, tf.mood) { zoom = false }
    if (creating) CharacterEditor(app, null) { creating = false }
    editing?.let { e -> CharacterEditor(app, e) { saved -> editing = null; saved?.let { tf.choose(it) } } }
    if (editLines) {
        var text by remember { mutableStateOf(tf.linesFor(tf.stage).joinToString("\n")) }
        androidx.compose.material3.AlertDialog({ editLines = false }, containerColor = p.panel,
            title = { Text("Lines for ${Stages.name(tf.path, tf.stage)}", color = p.text) },
            text = { Column { Dim("One line per row."); Field(text, { text = it }, singleLine = false, minLines = 6) } },
            confirmButton = { PrimaryButton("Save", { tf.setLines(tf.stage, text.split("\n")); editLines = false }) },
            dismissButton = { GhostButton("Cancel", { editLines = false }) })
    }
}

// ---------------------------------------------------------------------------- full-size view

/** A character's stages full screen: swipe/arrows between stages, pinch to zoom, save, send to Stitch, redraw. */
@Composable
fun StageZoom(app: AppState, template: String, path: String, startStage: Int, mood: String? = null, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val art = app.outbreak.art
    var stage by remember { mutableIntStateOf(startStage.coerceIn(0, Stages.TURNED)) }
    var showMood by remember { mutableStateOf(mood) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val key = showMood?.let { OutbreakArt.moodKey(template, path, stage, it) } ?: OutbreakArt.stageKey(template, path, stage)
    val bmp = art.get(key)
    val name = Cast.byId[template]?.name ?: template
    val fileName = "${name}_${Stages.name(path, stage)}${showMood?.let { "_$it" } ?: ""}".replace(' ', '_')
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xF0101010)).systemBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$name · stage $stage · ${Stages.name(path, stage)}" + (showMood?.let { " · $it" } ?: ""), Modifier.weight(1f),
                    color = Color.White, fontWeight = FontWeight.Bold)
                GhostButton("Close", onDismiss)
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Color(0xFFF7F7F5))
                .pointerInput(key) {
                    detectTransformGestures { _, pan, z, _ ->
                        scale = (scale * z).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(key) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero }) },
                contentAlignment = Alignment.Center) {
                if (bmp != null) Image(bmp, name, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                }, contentScale = ContentScale.Fit)
                else Text(if (key in art.queued) "Drawing…" else "This stage hasn't been drawn yet.", color = Color(0xFF555555))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (s in 0..Stages.TURNED) {
                    val on = s == stage && showMood == null
                    val click = { stage = s; showMood = null; scale = 1f; offset = Offset.Zero }
                    if (on) PrimaryButton("$s", click, Modifier.weight(1f)) else GhostButton("$s", click, Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GhostButton("Save", {
                    val bytes = art.bytes(key) ?: return@GhostButton
                    app.run("Couldn't save", { platform.saveImage(bytes, fileName) }, onOk = { app.flash("Saved to ${platform.galleryName}.") })
                }, Modifier.weight(1f))
                GhostButton("To Stitch", {
                    val bytes = art.bytes(key) ?: return@GhostButton
                    app.stitch.add(bytes, fileName.replace('_', ' ')); app.flash("Added to Stitch (${app.stitch.items.size}).")
                }, Modifier.weight(1f))
                GhostButton("All to Stitch", {
                    var n = 0
                    for (s in 0..Stages.TURNED) art.bytes(OutbreakArt.stageKey(template, path, s))?.let { app.stitch.add(it, "$name stage $s"); n++ }
                    app.flash("Added $n stage${if (n == 1) "" else "s"} to Stitch.")
                }, Modifier.weight(1f))
                GhostButton(if (bmp == null) "Draw" else "Redraw", {
                    if (bmp == null) { if (showMood != null) art.mood(template, path, stage, showMood!!) else art.survivor(template, path, stage) }
                    else art.redraw(key, template, path, stage, showMood)
                }, Modifier.weight(1f))
            }
            Dim("Pinch or double-tap to zoom. Redraw tries again with a new seed.")
        }
    }
}

// ---------------------------------------------------------------------------- your own characters

@Composable
fun CharacterEditor(app: AppState, from: Template?, onDone: (String?) -> Unit) {
    val p = LocalPalette.current
    val o = app.outbreak
    val editingOwn = from?.custom == true
    var name by remember { mutableStateOf(if (editingOwn) from!!.name else from?.let { "${it.name} (copy)" } ?: "") }
    var role by remember { mutableStateOf(from?.role ?: "") }
    var looks by remember { mutableStateOf(from?.looks ?: "adult woman, 30s, ") }
    var path by remember { mutableStateOf(from?.path ?: "") }
    var ability by remember { mutableStateOf(from?.ability ?: "none") }
    var attack by remember { mutableIntStateOf(from?.attack ?: 2) }
    var dodge by remember { mutableIntStateOf(from?.dodge ?: 2) }
    var speed by remember { mutableIntStateOf(from?.speed ?: 2) }
    var charisma by remember { mutableIntStateOf(from?.charisma ?: 2) }
    var confirmDelete by remember { mutableStateOf(false) }
    val budget = 10
    val used = attack + dodge + speed + charisma
    Dialog({ onDone(null) }, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding().imePadding().padding(14.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading(if (editingOwn) "Edit character" else "New character", Modifier.weight(1f))
                GhostButton("Cancel", { onDone(null) })
            }
            Field(name, { name = it.take(24) }, label = "Name")
            Field(role, { role = it.take(30) }, label = "Role", placeholder = "e.g. Firefighter, Librarian, Paramedic")
            Field(looks, { looks = it }, label = "Looks (NovelAI tags)", singleLine = false, minLines = 3,
                placeholder = "adult man, 40s, red beard, flannel shirt, jeans, work boots")
            Dim("Describe an adult: start with “adult man” or “adult woman” and an age. Clothes and colours help keep every stage recognisable.")
            Chooser("Turns into", listOf("Random each game" to "", "Werewolf" to "werewolf", "Dragon" to "dragon"), path, { path = it })
            Chooser("Ability", Cast.abilities.map { (id, text) -> "${id.replaceFirstChar { it.uppercase() }}: $text" to id }, ability, { ability = it })
            Text("Stats: $used of $budget points", color = if (used > budget) p.bad else p.text, fontWeight = FontWeight.Bold)
            @Composable fun stat(label: String, v: Int, set: (Int) -> Unit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.width(90.dp), color = p.text)
                    GhostButton("−", { set((v - 1).coerceAtLeast(1)) })
                    Row(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        for (i in 1..5) Box(Modifier.weight(1f).padding(end = 3.dp).height(12.dp)
                            .background(if (i <= v) Color(0xFFF7C332) else p.faint))
                    }
                    GhostButton("+", { if (used < budget) set((v + 1).coerceAtMost(5)) })
                }
            }
            stat("Attack", attack) { attack = it }; stat("Dodge", dodge) { dodge = it }
            stat("Speed", speed) { speed = it }; stat("Charisma", charisma) { charisma = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editingOwn) GhostButton("Delete", { confirmDelete = true }, Modifier.weight(1f))
                PrimaryButton("Save", {
                    if (name.isBlank() || looks.isBlank()) { app.flash("Give them a name and some looks."); return@PrimaryButton }
                    val ab = Cast.abilities.first { it.first == ability }
                    val id = if (editingOwn) from!!.id else "c" + nowMs().toString(36)
                    val looksFixed = looks.trim().trimEnd(',').let { if (it.contains("adult")) it else "adult, $it" }
                    o.saveCharacter(Template(id, name.trim(), role.trim().ifBlank { "Survivor" }, ab.first, ab.second,
                        attack, dodge, speed, charisma, looksFixed, Cast.startItems(ab.first), true, path))
                    onDone(id)
                }, Modifier.weight(1f))
            }
            Gap(12)
        }
    }
    if (confirmDelete) androidx.compose.material3.AlertDialog({ confirmDelete = false }, containerColor = p.panel,
        title = { Text("Delete ${from?.name}?", color = p.text) },
        text = { Text("Their pictures are deleted too.", color = p.text) },
        confirmButton = { PrimaryButton("Delete", { o.deleteCharacter(from!!.id); confirmDelete = false; onDone(null) }) },
        dismissButton = { GhostButton("Cancel", { confirmDelete = false }) })
}

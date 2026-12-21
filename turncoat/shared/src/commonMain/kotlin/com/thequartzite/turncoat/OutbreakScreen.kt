package com.thequartzite.turncoat

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OutbreakScreen(app: AppState, wide: Boolean) {
    val o = app.outbreak
    @Suppress("UNUSED_VARIABLE") val v = o.version
    val g = o.game
    if (g == null || o.showSetup) OutbreakSetup(app, wide) else OutbreakGame(app, g, wide)
}

// ---------------------------------------------------------------------------- set-up

@Composable
private fun StatBar(label: String, value: Int, max: Int = 5) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(84.dp), color = p.text, style = MaterialTheme.typography.bodyMedium)
        for (i in 1..max) {
            Box(Modifier.padding(end = 3.dp).width(26.dp).height(12.dp)
                .background(if (i <= value) (if (p.retro) p.text else Color(0xFFF7C332)) else p.faint))
        }
    }
}

@Composable
private fun Portrait(bmp: ImageBitmap?, label: String, modifier: Modifier, drawing: Boolean = false) {
    val p = LocalPalette.current
    Box(modifier.background(Color(0xFFF4F4F2)).border(1.dp, p.faint), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Goose(if (drawing) GooseState.WORK else GooseState.IDLE, 56.dp, Color(0xFFF4F4F2))
            Text(if (drawing) "Drawing…" else label, color = Color(0xFF555555), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = p.text)
        GhostButton("−", { onChange((value - 1).coerceIn(range)) })
        Text("$value", Modifier.width(36.dp), color = p.bright, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        GhostButton("+", { onChange((value + 1).coerceIn(range)) })
    }
}

@Composable
private fun OutbreakSetup(app: AppState, wide: Boolean) {
    val o = app.outbreak
    val p = LocalPalette.current
    @Suppress("UNUSED_VARIABLE") val cv = o.castVersion
    val t = Cast.byId[o.chosen] ?: Cast.templates[0]
    var editing by remember { mutableStateOf<Template?>(null) }
    var creating by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    if (creating) CharacterEditor(app, null) { id -> creating = false; id?.let { o.chosen = it; o.savePrefs() } }
    editing?.let { e -> CharacterEditor(app, e) { id -> editing = null; id?.let { o.chosen = it; o.savePrefs() } } }
    if (zoom) StageZoom(app, t.id, t.path.ifBlank { "werewolf" }, 0) { zoom = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(headingText("Choose your survivor", p), color = if (p.retro) p.text else p.accent, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Dim("Werewolves and dragons are loose in town and their bite is catching. Open the 5 bus locks at the Bus Depot and escape " +
            "before the infection turns you. Each hit fills your infection bar; when it fills, you change.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Cast.templates, key = { it.id }) { c ->
                val sel = c.id == o.chosen
                Column(Modifier.width(118.dp).border(if (sel) 3.dp else 1.dp, if (sel) Color(0xFFF7C332) else p.faint)
                    .clickable { o.chosen = c.id; o.savePrefs() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val key = OutbreakArt.stageKey(c.id, "werewolf", 0)
                    Portrait(o.art.get(key), c.name, Modifier.fillMaxWidth().aspectRatio(0.7f), key in o.art.queued)
                    Text(c.name, Modifier.fillMaxWidth().background(Color(0x99000000)).padding(4.dp), color = Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                }
            }
            item {
                Box(Modifier.width(118.dp).aspectRatio(0.62f).border(1.dp, p.faint).clickable { creating = true },
                    contentAlignment = Alignment.Center) {
                    Text("+\nNew character", color = p.accent, fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("View stages", { zoom = true }, Modifier.weight(1f))
            GhostButton(if (t.custom) "Edit" else "Copy & edit", { editing = t }, Modifier.weight(1f))
        }
        Text(t.name, color = p.bright, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Text(t.role, color = Color(0xFFF7C332), style = MaterialTheme.typography.titleMedium)
        StatBar("Attack", t.attack); StatBar("Dodge", t.dodge); StatBar("Speed", t.speed); StatBar("Charisma", t.charisma)
        Text("Ability: ${t.abilityText}" + if (t.start.isNotEmpty()) " Starts with: ${t.start.joinToString { Items.name(it).lowercase() }}." else "",
            color = p.text, style = MaterialTheme.typography.bodyMedium)
        Section("Game") {
            Stepper("Survivors (including you)", o.survivors, 2..9) { o.survivors = it }
            Stepper("Werewolves", o.werewolves, 0..6) { o.werewolves = it }
            Stepper("Dragons", o.dragons, 0..4) { o.dragons = it }
            CheckRow("Narrate each round with the story AI", o.narrate) { o.narrate = it; o.savePrefs() }
        }
        Section("Pictures") {
            CheckRow("Draw survivors and their changes as they happen", o.autoArt) { o.autoArt = it; o.savePrefs() }
            Dim("Pictures are drawn with NovelAI using the picture model in Settings and kept for next time. Each portrait costs about " +
                "${o.art.costEach(false)} Anlas; each transformation stage about ${o.art.costEach(true)} (Precise Reference keeps them looking like themselves).")
            GhostButton("Draw the whole cast now", { o.drawCast() }, Modifier.fillMaxWidth())
            o.art.current?.let { Dim("Drawing ${it.replace('_', ' ')}… (${o.art.queued.size} to go)") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (o.hasSave) GhostButton("Continue (round ${o.game!!.round})", { o.showSetup = false }, Modifier.weight(1f))
            PrimaryButton(if (o.hasSave) "New game" else "Start", { o.start() }, Modifier.weight(1f))
        }
        Gap(12)
    }
}

// ---------------------------------------------------------------------------- the game

@Composable
private fun OutbreakGame(app: AppState, g: Outbreak, wide: Boolean) {
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val o = app.outbreak
    val p = LocalPalette.current
    val me = g.player
    var panel by remember { mutableStateOf("actions") }
    var picked by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        // status line
        val events = buildList {
            if (g.gasSource != null && !g.gasShut) add("Gas spreading — shut the valve in the Garage")
            if (g.fullMoon > 0) add("Full moon ${g.fullMoon}")
            if (g.blackout > 0) add("Blackout ${g.blackout}")
        }
        Text("${me.name} · ${Stages.name(me.path, me.stage)} · Bus locks ${g.locksOpen}/${Outbreak.BUS_LOCKS} · Round ${g.round}" +
            (if (events.isNotEmpty()) " · " + events.joinToString(" · ") else ""),
            Modifier.fillMaxWidth().background(p.panel).padding(horizontal = 12.dp, vertical = 6.dp), color = p.text,
            style = MaterialTheme.typography.labelLarge, maxLines = 2)
        val map = @Composable { mod: Modifier ->
            Box(mod) {
                TownMap(o, g, picked) { picked = it }
                o.banner?.let { (title, text) ->
                    Column(Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth()
                        .background(Color(0xEE1B1530), RoundedCornerShape(10.dp)).border(2.dp, Color(0xFFB58CFF), RoundedCornerShape(10.dp))
                        .clickable { o.banner = null }.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(title, color = Color(0xFFC9A6FF), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text("tap to close", color = Color(0xFF9E9E9E), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        val side = @Composable { mod: Modifier ->
            Column(mod.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                YouCard(o, g, wide)
                if (g.over != null) GameOver(o, g)
                else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("actions" to "Actions", "log" to "Log", "story" to "Story").forEach { (k, n) ->
                            if (panel == k) PrimaryButton(n, { panel = k }, Modifier.weight(1f)) else GhostButton(n, { panel = k }, Modifier.weight(1f))
                        }
                    }
                }
                when (if (g.over != null && panel == "actions") "log" else panel) {
                    "actions" -> g.actions().forEach { a ->
                        val color = when (a.kind) {
                            "attack" -> Color(0xFF6B1F2A); "search", "take" -> Color(0xFF5A4A12); "bus", "escape", "valve" -> Color(0xFF1F5A2A)
                            "use" -> Color(0xFF2A3F6B); "wait" -> p.panel; else -> Color(0xFF1C2D52)
                        }
                        Text(a.label, Modifier.fillMaxWidth().background(color, RoundedCornerShape(8.dp))
                            .border(1.dp, color.copy(alpha = 1f).let { Color(0x55FFFFFF) }, RoundedCornerShape(8.dp))
                            .clickable { o.play(a) }.padding(horizontal = 12.dp, vertical = 10.dp), color = Color.White,
                            style = MaterialTheme.typography.bodyLarge)
                    }
                    "log" -> Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                        g.log.takeLast(80).forEach { line ->
                            if (line.startsWith("Round ")) Text(line, color = p.accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            else Text(line, color = p.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    else -> {
                        if (!o.narrate) Dim("Narration is off. Turn it on in New game ▸ Game to have the story AI write up each round.")
                        o.story.forEach { s -> if (s.isNotBlank()) Text(s, color = p.text, style = MaterialTheme.typography.bodyLarge) }
                        if (o.narrating) Dim("The story AI is writing…")
                        if (o.story.any { it.isNotBlank() }) GhostButton("Copy the story", { clip.setText(androidx.compose.ui.text.AnnotatedString(o.storyText())); app.flash("Story copied.") }, Modifier.fillMaxWidth())
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GhostButton("Menu", { o.showSetup = true }, Modifier.weight(1f))
                    if (o.art.current != null) Dim("Drawing…", Modifier.weight(1f))
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize()) {
            map(Modifier.weight(1.3f).fillMaxHeight())
            side(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            map(Modifier.fillMaxWidth().height(320.dp))
            side(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun YouCard(o: OutbreakState, g: Outbreak, wide: Boolean) {
    val p = LocalPalette.current
    val me = g.player
    val key = OutbreakArt.stageKey(me.template!!, me.path, me.stage.coerceAtMost(Stages.TURNED))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(if (wide) 170.dp else 120.dp)) {
            Text("Stage ${me.stage}", color = p.dim, style = MaterialTheme.typography.labelSmall)
            var zoom by remember { mutableStateOf(false) }
            Portrait(o.picture(me), me.name, Modifier.fillMaxWidth().aspectRatio(0.68f).clickable { zoom = true }, key in o.art.queued)
            if (zoom) StageZoom(AppState.get(), me.template!!, me.path, me.stage) { zoom = false }
            // infection bar
            Box(Modifier.fillMaxWidth().height(10.dp).background(Color(0xFF221B2A))) {
                Box(Modifier.fillMaxWidth(me.infection.coerceIn(0, 100) / 100f).height(10.dp).background(Color(0xFFE45FC4)))
            }
            Text(me.name + " (you)", Modifier.fillMaxWidth().background(Color(0xFFB4E65A)).padding(2.dp), color = Color.Black,
                fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("${Stages.name(me.path, me.stage)} · infection ${me.infection}/100", color = p.bright, fontWeight = FontWeight.Bold)
            Text("Attack ${me.attack + me.weaponBonus()}  Dodge ${me.dodge}  Speed ${me.speed}  Charisma ${me.charisma}",
                color = p.text, style = MaterialTheme.typography.bodyMedium)
            Text("In: ${Town.byId[me.room]!!.name}", color = p.text, style = MaterialTheme.typography.bodyMedium)
            Text(if (me.items.isEmpty()) "Carrying nothing. Search rooms to find things."
                else "Carrying: " + me.items.joinToString { Items.name(it).lowercase() }, color = p.dim, style = MaterialTheme.typography.bodySmall)
            val f = g.followers(me)
            Text(if (f.isEmpty()) "Followers: none yet (recruit survivors in your room)"
                else "Followers: " + f.joinToString { "${it.name} (${it.infection}%)" }, color = Color(0xFF8FB6FF), style = MaterialTheme.typography.bodySmall)
            if (me.pinned > 0) Text("Pinned!", color = p.bad, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GameOver(o: OutbreakState, g: Outbreak) {
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val app = AppState.get()
    val p = LocalPalette.current
    val win = g.over == "escaped"
    Column(Modifier.fillMaxWidth().border(2.dp, if (win) Color(0xFFB4E65A) else p.bad).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (win) "You escaped!" else "You've turned.", color = if (win) Color(0xFFB4E65A) else p.bad, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(if (win) "Round ${g.round - 1}, with ${g.followers(g.player).size} follower(s) aboard the bus." else
            "The ${Stages.name(g.player.path, Stages.TURNED).lowercase()} that was ${g.player.name} roams the town now.", color = p.text)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PrimaryButton("New game", { o.showSetup = true }, Modifier.weight(1f))
            if (o.story.any { it.isNotBlank() }) GhostButton("Copy story", { clip.setText(androidx.compose.ui.text.AnnotatedString(o.storyText())); app.flash("Story copied.") }, Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------- the map

private val CELL = 150f

private fun roomRect(r: Room, cell: Float): Rect {
    val gap = cell * 0.06f
    return Rect(r.col * cell + gap, r.row * cell + gap, (r.col + r.w) * cell - gap, (r.row + r.h) * cell - gap)
}

/** The whole town centred in the view. */
private fun centred(g: Outbreak, cell: Float, w: Float, h: Float): Offset =
    Offset((w - Town.COLS * cell) / 2, (h - Town.ROWS * cell) / 2)

/** Centred on the player's room. */
private fun onPlayer(g: Outbreak, cell: Float, w: Float, h: Float): Offset {
    val r = roomRect(Town.byId[g.player.room]!!, cell)
    return Offset(w / 2 - r.center.x, h / 2 - r.center.y)
}

@Composable
private fun TownMap(o: OutbreakState, g: Outbreak, picked: String?, onPick: (String?) -> Unit) {
    val p = LocalPalette.current
    val measurer = rememberTextMeasurer()
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf<Offset?>(null) }
    var viewSize by remember { mutableStateOf(Size.Zero) }
    var density by remember { mutableStateOf(1f) }
    @Suppress("UNUSED_VARIABLE") val v = o.version
    val gasRooms = g.gasSource?.takeIf { !g.gasShut }?.let { g.roomsWithin(it, g.gasRadius) } ?: emptySet()
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)).background(Color(0xFF3A3A3A))) {
        Canvas(Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, dp, z, _ ->
                    val cell = CELL * zoom * density / 2.2f
                    zoom = (zoom * z).coerceIn(0.5f, 3f)
                    pan = (pan ?: centred(g, cell, size.width.toFloat(), size.height.toFloat())) + dp
                }
            }
            .pointerInput(g) {
                detectTapGestures { pos ->
                    val cell = CELL * zoom * density / 2.2f
                    val off = pan ?: centred(g, cell, size.width.toFloat(), size.height.toFloat())
                    val local = pos - off
                    onPick(Town.rooms.firstOrNull { roomRect(it, cell).contains(local) }?.id)
                }
            }) {
            val cell = CELL * zoom * this.density / 2.2f
            viewSize = size; density = this.density
            val off = pan ?: centred(g, cell, size.width, size.height)   // start with the whole town in view
            translate(off.x, off.y) {
                // rooms
                for (r in Town.rooms) {
                    val rr = roomRect(r, cell)
                    drawRoundRect(Color(r.tint), rr.topLeft, rr.size, CornerRadius(8f))
                    if (r.id in gasRooms) drawRoundRect(Color(0x66A35BFF), rr.topLeft, rr.size, CornerRadius(8f))
                    if (r.id == g.player.room) drawRoundRect(Color(0xFFB4E65A), rr.topLeft, rr.size, CornerRadius(8f), style = Stroke(5f))
                    else if (r.id == picked) drawRoundRect(Color.White, rr.topLeft, rr.size, CornerRadius(8f), style = Stroke(3f))
                    drawText(measurer, r.name, rr.topLeft + Offset(8f, 6f),
                        TextStyle(color = Color(0xFF2B2B2B), fontSize = (11 * zoom).coerceIn(8f, 18f).sp, fontWeight = FontWeight.Bold))
                    if (r.id == "depot") drawText(measurer, "Locks ${g.locksOpen}/${Outbreak.BUS_LOCKS}", rr.bottomLeft + Offset(8f, -22f * zoom.coerceAtLeast(0.8f)),
                        TextStyle(color = Color(0xFF3A5A12), fontSize = (10 * zoom).coerceIn(7f, 16f).sp, fontWeight = FontWeight.Bold))
                }
                // doors
                for (d in Town.doors) {
                    val a = roomRect(Town.byId[d.a]!!, cell); val b = roomRect(Town.byId[d.b]!!, cell)
                    val locked = g.isLocked(d.a, d.b)
                    val col = if (locked) Color(0xFFD23C3C) else Color(0xFF8FD45A)
                    val horiz = kotlin.math.abs(a.right - b.left) < cell * 0.2f || kotlin.math.abs(b.right - a.left) < cell * 0.2f
                    if (horiz) {
                        val x = if (a.right < b.left + 1f) (a.right + b.left) / 2 else (b.right + a.left) / 2
                        val y = (maxOf(a.top, b.top) + minOf(a.bottom, b.bottom)) / 2
                        drawRect(col, Offset(x - 4f, y - cell * 0.12f), Size(8f, cell * 0.24f))
                    } else {
                        val y = if (a.bottom < b.top + 1f) (a.bottom + b.top) / 2 else (b.bottom + a.top) / 2
                        val x = (maxOf(a.left, b.left) + minOf(a.right, b.right)) / 2
                        drawRect(col, Offset(x - cell * 0.12f, y - 4f), Size(cell * 0.24f, 8f))
                    }
                }
                // people and monsters
                for (r in Town.rooms) {
                    val rr = roomRect(r, cell)
                    val here = g.inRoom(r.id).sortedBy { if (it.id == g.playerId) 0 else if (it.isMonster) 2 else 1 }
                    val rad = (cell * 0.13f)
                    here.forEachIndexed { i, a ->
                        val perRow = ((rr.width - 16f) / (rad * 2.3f)).toInt().coerceAtLeast(1)
                        val cx = rr.left + 12f + rad + (i % perRow) * rad * 2.3f
                        val cy = rr.top + cell * 0.36f + rad + (i / perRow) * rad * 2.3f
                        val fill = when {
                            a.id == g.playerId -> Color(0xFFB4E65A)
                            a.isMonster -> Color(0xFFE45FC4)
                            a.leader == g.playerId -> Color(0xFFD7F2A8)
                            else -> Color(0xFF8FB6FF)
                        }
                        drawCircle(fill, rad, Offset(cx, cy))
                        if (a.stunned > 0) drawCircle(Color.White, rad, Offset(cx, cy), style = Stroke(3f))
                        val initials = if (a.isMonster && a.template == null) (if (a.path == "dragon") "D" else "W") else a.name.take(2)
                        val layout = measurer.measure(initials, TextStyle(color = Color.Black, fontSize = (rad / density * 0.9f).sp, fontWeight = FontWeight.Bold))
                        drawText(layout, topLeft = Offset(cx - layout.size.width / 2, cy - layout.size.height / 2))
                    }
                }
            }
        }
        // what's in the tapped room
        picked?.let { id ->
            val r = Town.byId[id]!!
            val who = g.inRoom(id)
            Text("${r.name}: " + (if (who.isEmpty()) "empty" else who.joinToString { it.name + (if (it.isMonster) " (monster)" else "") }) +
                (g.floor[id]?.takeIf { it.isNotEmpty() }?.let { " · on the floor: " + it.joinToString { i -> Items.name(i).lowercase() } } ?: ""),
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xCC000000)).padding(8.dp),
                color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GhostButton("Me", { pan = onPlayer(g, CELL * zoom * density / 2.2f, viewSize.width, viewSize.height) })
            GhostButton("All", { zoom = 1f; pan = null })
        }
    }
}

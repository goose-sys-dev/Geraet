package com.thequartzite.geraet

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private val MODES = listOf(
    Meshy.Kind.IMAGE to "Image → 3D", Meshy.Kind.MULTI to "Several views → 3D", Meshy.Kind.TEXT to "Text → 3D",
    Meshy.Kind.RETEXTURE to "Retexture a model", Meshy.Kind.REMESH to "Remesh / convert a model",
    Meshy.Kind.RIG to "Rig a character", Meshy.Kind.ANIMATE to "Animate a rigged character",
    Meshy.Kind.MOTION to "Text → motion (custom animation)",
)

@Composable
fun ThreeDScreen(app: AppState, wide: Boolean) {
    val m = app.meshy
    LaunchedEffect(Unit) { if (m.credits == null) m.refreshBalance() }
    val opener = rememberFileOpener { f -> m.importGlb(f.bytes, f.name) }
    val viewer = @Composable { mod: Modifier -> ViewerPanel(app, mod) }
    val library = @Composable { LibraryPanel(app) { opener() } }
    val controls = @Composable { Controls(app) }
    if (wide) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.width(400.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                controls()
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                viewer(Modifier.weight(1f).fillMaxWidth())
                library()
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            viewer(Modifier.fillMaxWidth().aspectRatio(1f))
            library()
            controls()
        }
    }
}

@Composable
private fun ViewerPanel(app: AppState, modifier: Modifier) {
    val m = app.meshy
    val p = LocalPalette.current
    var clip by remember(m.model) { mutableIntStateOf(0) }
    var playing by remember(m.model) { mutableStateOf(true) }
    var reset by remember { mutableIntStateOf(0) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().border(1.dp, p.faint, if (p.square) RoundedCornerShape(0) else RoundedCornerShape(10.dp))) {
            val model = m.model
            if (model != null) ModelViewer(model, clip, playing, reset, p.field, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(p.field), contentAlignment = Alignment.Center) {
                EmptyViewer(m.modelNote.ifBlank {
                    if (m.selected != null) "Loading the model…" else "Your 3D models show up here.\nDrag to spin · pinch to zoom · double-tap to reset."
                })
            }
        }
        val sel = m.selected
        if (sel != null) Dim("${sel.title} · ${m.modelNote}", maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            val clips = m.model?.clips.orEmpty()
            if (clips.isNotEmpty()) {
                Chooser(null, clips.mapIndexed { i, c -> c.name to i }, clip, { clip = it }, Modifier.width(150.dp))
                HGap(6)
                GhostButton(if (playing) "Pause" else "Play", { playing = !playing })
                HGap(6)
            }
            GhostButton("Reset", { reset++ })
        }
    }
}

@Composable
private fun LibraryPanel(app: AppState, onOpen: () -> Unit) {
    val m = app.meshy
    val p = LocalPalette.current
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap?>() }
    var menuFor by remember { mutableStateOf<ModelEntry?>(null) }
    var renaming by remember { mutableStateOf<ModelEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<ModelEntry?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("Your models", Modifier.weight(1f))
        GhostButton("Open .glb…", onOpen)
    }
    if (m.jobs.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        m.jobs.forEach { j ->
            Row(Modifier.fillMaxWidth().border(1.dp, p.faint).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Goose(GooseState.WORK, 28.dp, p.bg)
                HGap(6)
                Text("${j.kind.label}: ${j.title} — ${j.status}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = p.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                GhostButton("Stop", { m.cancel(j, delete = false) })
            }
        }
    }
    if (m.entries.isEmpty()) Dim("Nothing yet. Models you make are downloaded here straight away (Meshy deletes its copies after 3 days).")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(m.entries, key = { it.dir.toString() }) { e ->
            val key = e.dir.toString()
            LaunchedEffect(key) {
                if (key !in thumbs) thumbs[key] = withContext(IO) {
                    try { if (fileSystem.exists(e.thumb)) Img.thumb(fileSystem.read(e.thumb) { readByteArray() }, 192) else null } catch (_: Exception) { null }
                }
            }
            val sel = e === m.selected
            Box {
                Column(Modifier.width(96.dp).border(2.dp, if (sel) (if (p.retro) p.text else p.accent) else p.faint,
                    if (p.square) RoundedCornerShape(0) else RoundedCornerShape(8.dp))
                    .clickable { if (sel) menuFor = e else m.show(e) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val t = thumbs[key]
                    if (t != null) Image(t, null, Modifier.size(84.dp), contentScale = ContentScale.Crop)
                    else Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) { Goose(GooseState.IDLE, 56.dp, p.bg) }
                    Text(e.title, style = MaterialTheme.typography.labelSmall, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(menuFor === e, { menuFor = null }, Modifier.background(p.panel)) {
                    val close = { menuFor = null }
                    MenuItem("Retexture…", close) { m.chooseKind(Meshy.Kind.RETEXTURE) }
                    MenuItem("Remesh / convert…", close) { m.chooseKind(Meshy.Kind.REMESH) }
                    MenuItem("Rig…", close) { m.chooseKind(Meshy.Kind.RIG) }
                    if (e.kind == "rig") {
                        MenuItem("Animate…", close) { m.chooseKind(Meshy.Kind.ANIMATE) }
                        MenuItem("Text → motion…", close) { m.chooseKind(Meshy.Kind.MOTION) }
                    }
                    val shareable = e.files.filter { !it.startsWith("texture_") && it != "thumbnail.png" }.map { (e.dir / it).toString() }
                    MenuItem("Share…", close) { platform.shareFiles(shareable) }
                    MenuItem("Send to PC", close) { if (!platform.shareFiles(shareable, toPc = true)) app.flash("KDE Connect isn't installed — pick another way to send it.") }
                    MenuItem("Save a copy (${platform.modelsName})", close) {
                        val glb = e.glb ?: return@MenuItem
                        app.run("Couldn't save", { platform.saveCopy(glb.toString(), e.title.replace('/', '_') + ".glb") },
                            onOk = { if (it != null) app.flash("Saved a copy of “${e.title}”.") })
                    }
                    MenuItem("Rename…", close) { renaming = e }
                    MenuItem("Delete", close) { confirmDelete = e }
                }
            }
        }
    }
    renaming?.let { e ->
        var name by remember(e) { mutableStateOf(e.title) }
        AlertDialog({ renaming = null }, containerColor = p.panel,
            confirmButton = { TextButton({ m.rename(e, name); renaming = null }) { Text("Rename", color = p.text) } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel", color = p.dim) } },
            title = { Text("Rename model", color = p.text) }, text = { Field(name, { name = it }) })
    }
    confirmDelete?.let { e ->
        AlertDialog({ confirmDelete = null }, containerColor = p.panel,
            confirmButton = { TextButton({ m.delete(e); confirmDelete = null }) { Text("Delete", color = p.bad) } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel", color = p.dim) } },
            title = { Text("Delete “${e.title}”?", color = p.text) }, text = { Text("Its files on this device are removed.", color = p.text) })
    }
}

@Composable
private fun MenuItem(text: String, close: () -> Unit, action: () -> Unit) {
    DropdownMenuItem({ Text(text, color = LocalPalette.current.text) }, { close(); action() })
}

@Composable
private fun ImageBox(bytes: ByteArray?, label: String, size: Int, onPick: () -> Unit, onClear: () -> Unit) {
    val p = LocalPalette.current
    val bmp = remember(bytes) { bytes?.let { Img.thumb(it, 256) } }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size.dp).border(1.dp, p.dim).clickable { onPick() }, contentAlignment = Alignment.Center) {
            if (bmp != null) Image(bmp, null, Modifier.fillMaxSize().padding(3.dp), contentScale = ContentScale.Fit)
            else Dim(label, Modifier.padding(6.dp))
        }
        if (bytes != null) Text("Clear", Modifier.clickable { onClear() }.padding(4.dp), style = MaterialTheme.typography.labelSmall, color = p.dim)
    }
}

@Composable
private fun Controls(app: AppState) {
    val m = app.meshy
    val p = LocalPalette.current
    val k = m.kind
    val gen = k in setOf(Meshy.Kind.IMAGE, Meshy.Kind.MULTI, Meshy.Kind.TEXT)
    val pickOne = rememberImagePicker(false) { f -> f.firstOrNull()?.let { m.image = it.bytes } }
    val pickViews = rememberImagePicker(true) { f -> f.forEach { if (m.views.size < 4) m.views += it.bytes } }
    val pickStyle = rememberImagePicker(false) { f -> f.firstOrNull()?.let { m.styleImage = it.bytes } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Heading("Make with Meshy", Modifier.weight(1f))
        Dim(m.credits?.let { "${grouped(it)} credits" } ?: if (m.key.isBlank()) "no Meshy key" else "")
        HGap(4)
        GhostButton("↻", { m.refreshBalance() })
    }
    if (m.key.isBlank()) Dim("Add your Meshy API key in Settings → Meshy (needs a Meshy Pro plan or higher).")
    Chooser(null, MODES.map { it.second to it.first }, k, { m.chooseKind(it) })

    Section("Input") {
        when (k) {
            Meshy.Kind.IMAGE -> {
                ImageBox(m.image, "Tap to pick an image — or use More ▾ → Make 3D model on the Images tab", 160, { pickOne() }, { m.image = null })
            }
            Meshy.Kind.MULTI -> {
                Dim("1–4 views of the same thing. The first is the front.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until 4) {
                        val b = m.views.getOrNull(i)
                        ImageBox(b, if (i == 0) "Front" else "View ${i + 1}", 76, { pickViews() }, { if (i < m.views.size) m.views.removeAt(i) })
                    }
                }
            }
            Meshy.Kind.TEXT -> Field(m.prompt, { m.prompt = it.take(800) }, label = "Describe the object",
                placeholder = "a brass desk lamp shaped like a goose, 1950s atomic style", singleLine = false, minLines = 2)
            Meshy.Kind.MOTION -> {
                Field(m.prompt, { m.prompt = it.take(400) }, label = "Describe the motion", placeholder = "a cheerful wave, then a little bow",
                    singleLine = false, minLines = 2)
                SourceNote(m)
            }
            else -> SourceNote(m)
        }
    }

    if (gen || k == Meshy.Kind.REMESH) Section("Model") {
        if (gen) Chooser("AI model", (if (k == Meshy.Kind.TEXT) Meshy.MODELS_TEXT else Meshy.MODELS_IMAGE).map { it to it }, m.aiModel, { m.aiModel = it })
        Chooser("Topology", listOf("Triangles" to "triangle", "Quads" to "quad"), m.topology, { m.topology = it })
        SliderRow("Polycount", m.polycount.toFloat(), 100f..300000f, { m.polycount = (it / 100).toInt() * 100 }, decimals = 0)
        if (gen) {
            CheckRow("Remesh (clean topology at that polycount)", m.remesh) { m.remesh = it }
            Chooser("Geometry", listOf("Standard" to "standard", "Ultra 2K (+5 credits)" to "2k", "Ultra 4K (+5 credits)" to "4k"), m.geoRes, { m.geoRes = it })
            Chooser("Pose", listOf("As drawn" to "", "A-pose (for rigging)" to "a-pose", "T-pose (for rigging)" to "t-pose"), m.pose, { m.pose = it })
            if (k == Meshy.Kind.TEXT) CheckRow("Also make a low-poly version (+10, Meshy 7.5)", m.lowPoly) { m.lowPoly = it }
            if (k != Meshy.Kind.TEXT) CheckRow("Enhance the input image", m.enhance) { m.enhance = it }
        }
    }

    if (gen || k == Meshy.Kind.RETEXTURE) Section("Texture") {
        if (gen) CheckRow("Texture the model", m.texture) { m.texture = it }
        if (k == Meshy.Kind.RETEXTURE || m.texture) {
            if (k == Meshy.Kind.RETEXTURE) Chooser("AI model", Meshy.RETEXTURE_MODELS.map { it to it }, m.retexModel, { m.retexModel = it })
            else if (k != Meshy.Kind.IMAGE) Chooser("Texture model", Meshy.TEXTURE_MODELS.map { it to it }, m.texModel, { m.texModel = it })
            Chooser("Resolution", listOf("2K" to "2k", "4K" to "4k", "8K (+5 credits)" to "8k"), m.texRes, { m.texRes = it })
            CheckRow("PBR maps (metallic, roughness, normal)", m.pbr) { m.pbr = it }
            CheckRow("Remove baked-in lighting", m.noLight) { m.noLight = it }
            if (k == Meshy.Kind.RETEXTURE) {
                CheckRow("Keep the model's own UVs", m.origUv) { m.origUv = it }
                Field(m.retexPrompt, { m.retexPrompt = it.take(800) }, label = "New look", placeholder = "rusty sci-fi armour with glowing blue seams")
            } else Field(m.texPrompt, { m.texPrompt = it.take(800) }, label = "Texture prompt (optional)", placeholder = "weathered red paint, chrome trim")
            Row(verticalAlignment = Alignment.CenterVertically) {
                ImageBox(m.styleImage, "Style image (optional)", 84, { pickStyle() }, { m.styleImage = null })
            }
        }
    }

    if (k == Meshy.Kind.RIG) Section("Rig") {
        Chooser("Body", listOf("Biped (humanoid)" to "biped", "Quadruped (four legs)" to "quadruped"), m.rigType, { m.rigType = it })
        SliderRow("Height (m)", m.height, 0.2f..10f, { m.height = (it * 10).toInt() / 10f }, decimals = 1)
        Chooser("Skeleton", Meshy.SKELETONS, m.skeleton, { m.skeleton = it })
        CheckRow("Include finger bones", m.fingers) { m.fingers = it }
    }

    if (k == Meshy.Kind.ANIMATE) Section("Animations (up to 10, joined into one file)") {
        Field(m.animSearch, { m.animSearch = it }, placeholder = "Search: walk, dance, punch, sit…")
        if (m.animLoading) Dim("Loading Meshy's animation library…")
        else if (m.animLib.isEmpty()) GhostButton("Load the animation library", { m.loadAnims() })
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
            m.visibleAnims().take(200).forEach { a ->
                val id = (a["action_id"] as? JsonPrimitive)?.intOrNull ?: return@forEach
                CheckRow("${a.str("name") ?: a.str("key") ?: id}  ·  ${a.str("sub_category") ?: a.str("category") ?: ""}", id in m.picked) { m.togglePick(id) }
            }
        }
        Dim("${m.picked.size} picked")
        Chooser("Frame rate", listOf("Original" to 0, "24 fps" to 24, "25 fps" to 25, "30 fps" to 30, "60 fps" to 60), m.fps, { m.fps = it })
        if (m.fps == 0) CheckRow("Also make a USDZ (Apple AR)", m.usdz) { m.usdz = it }
    }

    if (k == Meshy.Kind.MOTION) Section("Motion") {
        Chooser("Mode", listOf("Prime — best quality, FBX (10 credits)" to "prime", "Swift — quick, BVH (3 credits)" to "swift"), m.motionMode, { m.motionMode = it })
        SliderRow("Length (s)", m.motionLen, 2f..10f, { m.motionLen = kotlin.math.round(it * 2) / 2 }, decimals = 1)
        CheckRow("Apply it to the selected rigged character (+3)", m.motionApply) { m.motionApply = it }
    }

    if (k != Meshy.Kind.MOTION) Section("Download") {
        val all = if (k == Meshy.Kind.REMESH) Meshy.REMESH_FORMATS else Meshy.FORMATS
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            all.chunked(4).forEach { col ->
                Column(Modifier.weight(1f)) {
                    col.forEach { f ->
                        CheckRow(f.uppercase(), f in m.formats) { on -> if (f != "glb") { if (on) m.formats += f else m.formats.remove(f) } }
                    }
                }
            }
        }
        Field(m.title, { m.title = it }, placeholder = "Name in your library (optional)")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dim("≈ ${m.cost()} Meshy credits", Modifier.weight(1f))
        PrimaryButton(when (k) {
            Meshy.Kind.RETEXTURE -> "Retexture"; Meshy.Kind.REMESH -> "Remesh"; Meshy.Kind.RIG -> "Rig it"
            Meshy.Kind.ANIMATE -> "Animate"; Meshy.Kind.MOTION -> "Make motion"; else -> "Make 3D model"
        }, { m.start() })
    }
    Gap(12)
}

@Composable
private fun ColumnScope.SourceNote(m: MeshyState) {
    val p = LocalPalette.current
    val e = m.selected
    val text = when {
        m.kind == Meshy.Kind.MOTION && !m.motionApply -> "The motion will be saved on its own."
        e == null -> "Pick a model in “Your models” first."
        m.kind in setOf(Meshy.Kind.ANIMATE, Meshy.Kind.MOTION) && e.kind != "rig" ->
            "“${e.title}” isn't rigged. Use “Rig a character” first, then pick the rigged copy."
        m.kind in setOf(Meshy.Kind.ANIMATE, Meshy.Kind.MOTION) && !e.alive -> "“${e.title}”'s Meshy task has expired (3 days); rig it again."
        else -> "Using: ${e.title}"
    }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (text.startsWith("Using") || text.startsWith("The motion")) p.text else p.bad)
}

@Composable
fun MeshySettings(app: AppState) {
    val p = LocalPalette.current
    Section("Meshy (3D models)") {
        var key by remember { mutableStateOf(app.meshy.key) }
        var result by remember { mutableStateOf("") }
        Dim("Meshy turns images and text into 3D models, and retextures, rigs and animates them (the 3D tab). API access needs a " +
            "Meshy Pro plan or higher: meshy.ai → your avatar → API → Create API key. Models are kept on this device (${platform.modelsName}).")
        Field(key, { key = it }, label = "Meshy API key", placeholder = "msy_…", password = true)
        ButtonRow {
            PrimaryButton("Save", { app.meshy.saveKey(key); result = "Saved." })
            GhostButton("Test", {
                result = "Checking…"
                app.run("Meshy", { Meshy.balance(key.trim()) }, onOk = { result = "✓ Works — ${grouped(it)} credits." }, onFail = { result = "✗ $it" })
            })
        }
        if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium, color = p.text)
    }
}

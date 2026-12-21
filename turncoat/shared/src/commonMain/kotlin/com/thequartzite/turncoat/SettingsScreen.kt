package com.thequartzite.turncoat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(app: AppState) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(maxContent().fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UnitLogo(56.dp)
                HGap(12)
                Column {
                    Text(if (p.retro) "TURNCOAT" else "Turncoat", style = MaterialTheme.typography.headlineMedium, color = p.text)
                    Dim("v$APP_VERSION · transformations and survival, drawn with NovelAI")
                }
            }

            Section("NovelAI") {
                var tok by remember { mutableStateOf(app.token) }
                var result by remember { mutableStateOf("") }
                Dim("Paste your persistent API token: novelai.net → User Settings → Account → Get Persistent API Token (starts with pst-). It stays on this device.")
                Field(tok, { tok = it }, label = "API token", placeholder = "pst-…", password = true)
                ButtonRow {
                    PrimaryButton("Save", { app.saveToken(tok); result = "Saved." })
                    GhostButton("Test", {
                        result = "Checking…"
                        app.run("Token check", { NovelAI.account(tok.trim()) },
                            onOk = { a -> result = "✓ Works. Tier: ${NovelAI.tiers[a.tier]} · Anlas: ${grouped(a.anlas)}" },
                            onFail = { m -> result = "✗ $m" })
                    })
                }
                if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium, color = p.text)
            }

            Section("Models") {
                Chooser("Picture model", NovelAI.imageModels.filter { Refs.supportsPrecise(it.second) }, app.imageModel,
                    { app.imageModel = it; app.save("img_model", it) })
                Dim("Characters are drawn with Precise Reference so every stage looks like the same person, which needs V4.5 or V5.")
                var models by remember { mutableStateOf(app.prefs.str("text_models", NovelAI.fallbackTextModels.joinToString(",")).split(",")) }
                Row(verticalAlignment = Alignment.Bottom) {
                    Chooser("Story model (narration, speech lines)", (models + app.textModel).distinct().filter { it.isNotBlank() }.map { it to it },
                        app.textModel, { app.textModel = it; app.save("chat_model", it) }, Modifier.weight(1f))
                    HGap(8)
                    GhostButton("⟳", {
                        app.run("Couldn't load text models", { NovelAI.textModels(app.token) }, onOk = { list ->
                            models = list; app.save("text_models", list.joinToString(","))
                            if (app.textModel !in list) { app.textModel = list.first(); app.save("chat_model", list.first()) }
                            app.flash("Loaded ${list.size} text model(s).")
                        })
                    })
                }
            }

            Section("Look") {
                Chooser("Theme", PALETTES.map { it.name to it.key }, app.themeKey, { app.setTheme(it) })
                CheckRow("CRT scanlines (retro themes)", app.scanlines) { app.scanlines = it; app.save("scanlines", it) }
                CheckRow("Boot-up screen on launch (retro themes)", app.bootAnim) { app.bootAnim = it; app.save("boot_anim", it) }
            }

            UpdateSettings(app)

            Section("About") {
                Dim("Turncoat v$APP_VERSION — a survival game and transformation viewer, a spin-off of Gerät. " +
                    "Uses your NovelAI account. Not affiliated with Anlatan/NovelAI. Mascot: GOOSE.SYS.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Goose(GooseState.IDLE, 64.dp, p.panel); Goose(GooseState.WORK, 64.dp, p.panel)
                    Goose(GooseState.ERROR, 64.dp, p.panel); Goose(GooseState.DONE, 64.dp, p.panel)
                }
            }
        }
    }
}

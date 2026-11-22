package com.thequartzite.geraet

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
                    Text(if (p.retro) "GERÄT" else "Gerät", style = MaterialTheme.typography.headlineMedium, color = p.text)
                    Dim("v${BuildConfig.VERSION_NAME} · unofficial NovelAI client")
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
                            onOk = { a -> result = "✓ Works. Tier: ${NovelAI.tiers[a.tier]} · Anlas: %,d".format(a.anlas) },
                            onFail = { m -> result = "✗ $m" })
                    })
                }
                if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium, color = p.text)
            }

            Section("Look") {
                Chooser("Theme", PALETTES.map { it.name to it.key }, app.themeKey, { app.setTheme(it) })
                CheckRow("CRT scanlines (retro themes)", app.scanlines) { app.scanlines = it; app.save("scanlines", it) }
                CheckRow("Boot-up screen on launch (retro themes)", app.bootAnim) { app.bootAnim = it; app.save("boot_anim", it) }
                CheckRow("CRT static when switching images in a batch", app.crtStatic) { app.crtStatic = it; app.save("crt_static", it) }
                CheckRow("Suggest tags while typing prompts", app.tagSuggest) { app.tagSuggest = it; app.save("tag_suggest", it) }
            }

            ExtraSettings(app)

            Section("About") {
                Dim("Gerät v${BuildConfig.VERSION_NAME} — an unofficial client for NovelAI image and text generation. " +
                    "Not affiliated with Anlatan/NovelAI. Mascot: GOOSE.SYS.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Goose(GooseState.IDLE, 64.dp, p.panel); Goose(GooseState.WORK, 64.dp, p.panel)
                    Goose(GooseState.ERROR, 64.dp, p.panel); Goose(GooseState.DONE, 64.dp, p.panel)
                }
            }
        }
    }
}

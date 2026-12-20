package com.thequartzite.geraet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidPlatform.install(this)
        val app = AppState.get()
        startApp(app, savedInstanceState == null)
        val start = intent?.getStringExtra("screen")?.let { n -> Screen.entries.firstOrNull { it.name == n } }
        val skipBoot = intent?.getBooleanExtra("noboot", false) == true
        intent?.getStringExtra("theme")?.let { t -> if (PALETTES.any { it.key == t }) app.setTheme(t) }
        if (intent?.getBooleanExtra("obdemo", false) == true) {     // smoke tests: a game a few rounds in, no pictures
            val o = app.outbreak
            o.autoArt = false; o.narrate = false
            o.start()
            repeat(6) { n -> o.game?.actions()?.let { a -> o.play(a.firstOrNull { it.kind == (if (n % 2 == 0) "move" else "search") } ?: a.last()) } }
        }
        setContent { GeraetApp(app, start, skipBoot) }
    }
}

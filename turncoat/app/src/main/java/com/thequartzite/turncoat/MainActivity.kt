package com.thequartzite.turncoat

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
            val kinds = (intent.getStringExtra("obsteps") ?: "move,search,move,search,move,search").split(",")
            kinds.forEach { k -> o.game?.actions()?.let { a -> o.play(a.firstOrNull { it.kind == k } ?: a.last()) } }
        }
        setContent { GeraetApp(app, start, skipBoot) }
    }
}

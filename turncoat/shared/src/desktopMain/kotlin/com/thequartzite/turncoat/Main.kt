package com.thequartzite.turncoat

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.compose.resources.painterResource
import com.thequartzite.turncoat.res.Res
import com.thequartzite.turncoat.res.icon

/** The PC app. Arguments --screen OUTBREAK --theme aero --noboot are for testing. */
fun main(args: Array<String>) {
    DesktopPlatform.install()
    val app = AppState.get()
    fun arg(n: String) = args.indexOf("--$n").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    arg("theme")?.let { t -> if (PALETTES.any { it.key == t }) app.setTheme(t) }
    val start = arg("screen")?.let { n -> Screen.entries.firstOrNull { it.name == n } }
    val skipBoot = "--noboot" in args
    if ("--obdemo" in args) {      // smoke tests: a game a few rounds in, no pictures
        val o = app.outbreak
        o.autoArt = false; o.narrate = false
        o.start()
        (arg("obsteps") ?: "move,search,move,search,move,search").split(",").forEach { k ->
            o.game?.actions()?.let { a -> o.play(a.firstOrNull { it.kind == k } ?: a.last()) }
        }
    }
    application {
        val state = rememberWindowState(size = DpSize(1280.dp, 860.dp), position = WindowPosition.PlatformDefault)
        Window(onCloseRequest = { app.outbreak.save(); exitApplication() }, state = state, title = "Turncoat",
            icon = painterResource(Res.drawable.icon)) {
            androidx.compose.runtime.LaunchedEffect(Unit) { startApp(app, true) }
            GeraetApp(app, start, skipBoot)
        }
    }
}

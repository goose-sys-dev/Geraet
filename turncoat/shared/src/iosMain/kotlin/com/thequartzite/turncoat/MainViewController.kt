package com.thequartzite.turncoat

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController

/** The iPad app's single screen; launch arguments (-screen IMAGES -theme aero -noboot true) are for testing. */
fun MainViewController(): UIViewController {
    IosPlatform.install()
    val app = AppState.get()
    val args = NSProcessInfo.processInfo.arguments.map { it.toString() }
    fun arg(n: String) = args.indexOf("-$n").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    arg("theme")?.let { t -> if (PALETTES.any { it.key == t }) app.setTheme(t) }
    startApp(app, true)
    val start = arg("screen")?.let { n -> Screen.entries.firstOrNull { it.name == n } }
    val skipBoot = arg("noboot") == "true"
    return ComposeUIViewController(configure = { enforceStrictPlistSanityCheck = false }) { GeraetApp(app, start, skipBoot) }
}

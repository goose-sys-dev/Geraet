package com.thequartzite.geraet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Outbreak is Android-only for now (the PC and iPad versions come later). */
fun visibleScreens() = Screen.entries.filter { (it != Screen.OUTBREAK && it != Screen.TRANSFORM) || platform.name == "Android" }

enum class Screen(val title: String, val key: String, val short: String = title) {
    IMAGES("Images", "F1"), STORY("Story", "F2"), CHAT("Chat", "F3"), STITCH("Stitch", "F4"), THREE_D("3D", "F5"), OUTBREAK("Outbreak", "F6", "Game"), TRANSFORM("Transform", "F7", "TF"), SETTINGS("Settings", "⚙", "More")
}

/** First things to do when the app opens (both platforms). */
fun startApp(app: AppState, fresh: Boolean) {
    app.refreshAccount()
    if (app.local.enabled) app.local.refresh()
    if (fresh && app.updater.autoCheck) app.updater.check(manual = false)
    if (app.meshy.key.isNotBlank()) { app.meshy.refreshBalance(); app.meshy.resume() }
}

@Composable
fun GeraetApp(app: AppState, start: Screen? = null, skipBoot: Boolean = false) {
    val p = palette(app.themeKey)
    GeraetTheme(p) {
        var screen by rememberSaveable { mutableStateOf(start ?: Screen.IMAGES) }
        var booting by rememberSaveable { mutableStateOf(p.retro && app.bootAnim && !skipBoot) }
        LaunchedEffect(Unit) { if (app.token.isBlank() && start == null) screen = Screen.SETTINGS }
        LaunchedEffect(app.goTo) { app.goTo?.let { screen = it; app.goTo = null } }
        Box(Modifier.fillMaxSize().background(p.bgBrush).scanlines(p.retro && app.scanlines)) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth >= 600.dp
                Column(Modifier.fillMaxSize()) {
                    StatusStrip(app, screen)
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        if (wide) Rail(screen) { screen = it }
                        Box(Modifier.weight(1f).fillMaxHeight().imePadding()) {
                            when (screen) {
                                Screen.IMAGES -> ImagesScreen(app, wide)
                                Screen.STORY -> StoryScreen(app, wide)
                                Screen.CHAT -> ChatScreen(app, wide)
                                Screen.STITCH -> StitchScreen(app, wide)
                                Screen.THREE_D -> ThreeDScreen(app, wide)
                                Screen.OUTBREAK -> if (platform.name == "Android") OutbreakScreen(app, wide) else ThreeDScreen(app, wide)
                                Screen.TRANSFORM -> if (platform.name == "Android") TransformScreen(app, wide) else ThreeDScreen(app, wide)
                                Screen.SETTINGS -> SettingsScreen(app)
                            }
                        }
                    }
                    if (!wide) BottomNav(screen) { screen = it }
                }
            }
            app.daUpload?.let { DaUploadDialog(app, it) { app.daUpload = null } }
            app.dialog?.let { GooseDialog(it) { app.dialog = null } }
            if (booting) BootScreen { booting = false }
        }
    }
}

@Composable
private fun StatusStrip(app: AppState, screen: Screen) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(p.panel).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Goose(app.goose, 24.dp, p.panel)
        Spacer(Modifier.width(6.dp))
        Text((if (p.retro) "C:\\NOVELAI> " + app.status.uppercase() else app.status), Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = if (p.retro) 17.sp else 13.sp),
            color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (p.retro) BlinkCursor()
        val right = if (screen == Screen.THREE_D) {
            val m = app.meshy
            "  Meshy · " + (m.credits?.let { "${grouped(it)} credits" } ?: if (m.key.isBlank()) "no key" else "credits: ?")
        } else app.account?.let { a -> "  " + (NovelAI.tiers[a.tier] ?: "?") + " · ${grouped(a.anlas)} Anlas" }
        if (right != null) Text(right,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = if (p.retro) 17.sp else 13.sp), color = p.dim, maxLines = 1)
    }
}

@Composable
private fun BlinkCursor() {
    val p = LocalPalette.current
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { delay(530); on = !on } }
    Box(Modifier.size(8.dp, 16.dp).alpha(if (on) 1f else 0f).background(p.text))
}

@Composable
private fun Rail(current: Screen, onPick: (Screen) -> Unit) {
    val p = LocalPalette.current
    NavigationRail(containerColor = p.panel) {
        visibleScreens().forEach { s ->
            NavigationRailItem(
                selected = s == current, onClick = { onPick(s) },
                icon = { Text(if (p.retro) "[${s.key}]" else s.key, style = MaterialTheme.typography.labelLarge) },
                label = { Text(p.tab(s.title), style = MaterialTheme.typography.labelMedium) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = if (p.retro) p.bg else p.text, selectedTextColor = p.text,
                    indicatorColor = if (p.retro) p.text else p.faint,
                    unselectedIconColor = p.dim, unselectedTextColor = p.dim),
            )
        }
    }
}

@Composable
private fun BottomNav(current: Screen, onPick: (Screen) -> Unit) {
    val p = LocalPalette.current
    NavigationBar(containerColor = p.panel, tonalElevation = 0.dp, modifier = Modifier.height(64.dp)) {
        visibleScreens().forEach { s ->
            NavigationBarItem(
                selected = s == current, onClick = { onPick(s) },
                icon = { Text(p.tab(s.short),
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = if (p.retro) 15.sp else 11.sp, letterSpacing = 0.sp),
                    maxLines = 1, softWrap = false) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = if (p.retro) p.bg else p.text, indicatorColor = if (p.retro) p.text else p.faint,
                    unselectedIconColor = p.dim),
            )
        }
    }
}

/** The short retro power-on sequence. Tap to skip. */
@Composable
private fun BootScreen(onDone: () -> Unit) {
    val p = LocalPalette.current
    val lines = listOf(
        "GERÄT  ROM BIOS  v$APP_VERSION", "(C) 1987 GOOSEWORKS TERMINAL SYSTEMS", "",
        "MEMORY TEST ........ 640K OK", "PHOSPHOR WARM-UP ... OK", "LINK  NOVELAI ...... READY",
        "LOADING GOOSE.SYS .. OK", "", "READY.",
    )
    val total = lines.sumOf { it.length }
    var chars by remember { mutableIntStateOf(0) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        while (chars < total) { delay(12); chars += 5 }
        delay(250)
        fade.animateTo(0f, tween(300))
        onDone()
    }
    Box(Modifier.fillMaxSize().alpha(fade.value).background(p.bg)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() }
        .padding(24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            var left = chars
            for (l in lines) {
                if (left <= 0) break
                Text(l.take(left), fontFamily = Vt323, fontSize = 22.sp, color = p.text, maxLines = 1)
                left -= l.length
            }
        }
        UnitLogo(84.dp, Modifier.align(Alignment.TopEnd))
        if (chars >= total) Goose(GooseState.IDLE, 120.dp, p.bg, Modifier.align(Alignment.BottomEnd))
    }
}

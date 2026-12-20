package com.thequartzite.geraet

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Dialog(val title: String, val message: String, val goose: GooseState = GooseState.ERROR)

class AppState private constructor() {
    val prefs: Prefs = platform.prefs
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var themeKey by mutableStateOf(prefs.str("theme", "green"))
    var scanlines by mutableStateOf(prefs.bool("scanlines", true))
    var bootAnim by mutableStateOf(prefs.bool("boot_anim", true))
    var crtStatic by mutableStateOf(prefs.bool("crt_static", true))
    var tagSuggest by mutableStateOf(prefs.bool("tag_suggest", true))
    var token by mutableStateOf(prefs.str("token"))

    val images by lazy { ImagesState(this) }
    val stitch by lazy { StitchState(this) }
    val story by lazy { StoryState(this) }
    val chat by lazy { ChatState(this) }
    val da by lazy { DaAccount(this) }
    val updater by lazy { Updater(this) }
    val local by lazy { LocalEngine(this) }
    val meshy by lazy { MeshyState(this) }
    val outbreak by lazy { OutbreakState(this) }
    val tf by lazy { TransformState(this) }
    /** Another screen asks to switch tabs (e.g. Images → 3D). */
    var goTo by mutableStateOf<Screen?>(null)

    init { Refs.cacheDir = platform.cacheDir.trimEnd('/') + "/vibes" }
    var daUpload by mutableStateOf<DaUploadRequest?>(null)

    var account by mutableStateOf<NovelAI.Account?>(null)
    var status by mutableStateOf("Ready.")
    var dialog by mutableStateOf<Dialog?>(null)

    private val busyJobs = mutableStateListOf<String>()
    private var held by mutableStateOf<GooseState?>(null)
    private var holdJob: Job? = null
    val goose by derivedStateOf {
        held ?: if ("image_wait" in busyJobs) GooseState.PECK else if (busyJobs.isNotEmpty()) GooseState.WORK else GooseState.IDLE
    }

    fun save(k: String, v: Any?) = prefs.put(k, v)

    fun setTheme(key: String) { themeKey = key; save("theme", key) }
    fun saveToken(t: String) { token = t.trim(); save("token", token); refreshAccount() }

    fun busy(key: String, on: Boolean) {
        if (on) { if (key !in busyJobs) busyJobs += key; holdJob?.cancel(); held = null } else busyJobs.remove(key)
    }

    /** Show 'done' or 'error' for a while, then go back to working/idle. */
    fun mascot(state: GooseState, holdMs: Long = 6000) {
        holdJob?.cancel()
        held = state
        holdJob = scope.launch { delay(holdMs); held = null }
    }

    fun error(title: String, message: String) {
        status = "Error — see message."
        mascot(GooseState.ERROR, 10000)
        dialog = Dialog(title, message, GooseState.ERROR)
    }

    fun flash(msg: String) { status = msg }

    fun refreshAccount(quiet: Boolean = true) {
        val t = token
        if (t.isBlank()) { account = null; return }
        scope.launch {
            try { account = withContext(IO) { NovelAI.account(t) } }
            catch (e: Exception) { if (!quiet) error("Couldn't load account info", e.message ?: e.toString()) }
        }
    }

    /** Runs blocking work off the main thread; errors become the goose error dialog. */
    fun <T> run(title: String, work: suspend () -> T, onOk: (T) -> Unit = {}, onFail: ((String) -> Unit)? = null): Job =
        scope.launch {
            try {
                val r = withContext(IO) { work() }
                onOk(r)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errText(e)
                if (onFail != null) onFail(msg) else error(title, msg)
            }
        }

    companion object {
        private var inst: AppState? = null
        /** The one app state; [platform] must be set first. */
        fun get(): AppState = inst ?: AppState().also { inst = it }
    }
}

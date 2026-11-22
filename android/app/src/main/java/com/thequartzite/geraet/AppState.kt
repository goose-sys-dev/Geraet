package com.thequartzite.geraet

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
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

/** Private app preferences (stored in the app's own sandbox; other apps can't read them). */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("geraet", Context.MODE_PRIVATE)
    fun str(k: String, d: String = ""): String = sp.getString(k, d) ?: d
    fun bool(k: String, d: Boolean): Boolean = sp.getBoolean(k, d)
    fun int(k: String, d: Int): Int = sp.getInt(k, d)
    fun float(k: String, d: Float): Float = sp.getFloat(k, d)
    fun long(k: String, d: Long): Long = sp.getLong(k, d)
    fun put(k: String, v: Any?) {
        val e = sp.edit()
        when (v) {
            null -> e.remove(k)
            is String -> e.putString(k, v)
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Float -> e.putFloat(k, v)
            is Double -> e.putFloat(k, v.toFloat())
            is Long -> e.putLong(k, v)
            else -> e.putString(k, v.toString())
        }
        e.apply()
    }
}

data class Dialog(val title: String, val message: String, val goose: GooseState = GooseState.ERROR)

class AppState private constructor(ctx: Context) {
    val context: Context = ctx.applicationContext
    val prefs = Prefs(context)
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

    init { Refs.cacheDir = java.io.File(context.cacheDir, "vibes") }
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
            try { account = withContext(Dispatchers.IO) { NovelAI.account(t) } }
            catch (e: Exception) { if (!quiet) error("Couldn't load account info", e.message ?: e.toString()) }
        }
    }

    /** Runs blocking work off the main thread; errors become the goose error dialog. */
    fun <T> run(title: String, work: () -> T, onOk: (T) -> Unit = {}, onFail: ((String) -> Unit)? = null): Job =
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { work() }
                onOk(r)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = if (e is ApiError) e.message ?: "" else "${e.javaClass.simpleName}: ${e.message}"
                if (onFail != null) onFail(msg) else error(title, msg)
            }
        }

    companion object {
        @SuppressLint("StaticFieldLeak") @Volatile private var inst: AppState? = null
        fun get(ctx: Context): AppState = inst ?: synchronized(this) { inst ?: AppState(ctx).also { inst = it } }
    }
}

package com.thequartzite.geraet

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

object GitHub {
    var api = "https://api.github.com"
    const val APK = "Geraet.apk"

    data class Release(val version: String, val url: String, val shaUrl: String?, val notes: String, val page: String)

    fun parseVersion(t: String): Triple<Int, Int, Int> {
        val m = Regex("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").find(t) ?: return Triple(0, 0, 0)
        return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt())
    }
    fun newer(a: String, b: String): Boolean {
        val x = parseVersion(a); val y = parseVersion(b)
        return compareValuesBy(x, y, { it.first }, { it.second }, { it.third }) > 0
    }

    private fun req(url: String, token: String, accept: String) = okhttp3.Request.Builder().url(url)
        .header("User-Agent", Http.userAgent()).header("Accept", accept).header("X-GitHub-Api-Version", "2022-11-28")
        .apply { if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}") }.build()

    fun normalise(repo: String): String {
        val r = repo.trim().removePrefix("https://github.com/").trim('/')
        if (r.count { it == '/' } != 1) throw ApiError("GitHub repo should look like owner/name.")
        return r
    }

    /** Latest release that has an Android build. OkHttp drops the token when GitHub redirects to its storage host. */
    fun latest(repo: String, token: String): Release? {
        val r = normalise(repo)
        val resp = try { Http.client.newCall(req("$api/repos/$r/releases/latest", token, "application/vnd.github+json")).execute() }
            catch (e: java.io.IOException) { throw ApiError("Couldn't check GitHub: ${e.message}") }
        resp.use {
            when (it.code) {
                200 -> {}
                404 -> throw ApiError("No published release found for $r" +
                    (if (token.isBlank()) " (it's private — add a token below)." else " — or the token can't see that repo."))
                401 -> throw ApiError("GitHub rejected the token (expired or mistyped?). Update it in Settings.")
                else -> throw ApiError("GitHub: HTTP ${it.code}")
            }
            val rel = JSON.parseToJsonElement(it.body?.string() ?: "{}")
            val assets = rel.arr("assets")?.associate { a -> (a.str("name") ?: "") to (a.str("url") ?: a.str("browser_download_url") ?: "") } ?: emptyMap()
            val url = assets[APK]?.takeIf { u -> u.isNotEmpty() } ?: return null
            return Release((rel.str("tag_name") ?: "").removePrefix("v"), url, assets["$APK.sha256"], rel.str("body") ?: "", rel.str("html_url") ?: "")
        }
    }

    fun fetchText(url: String, token: String): String =
        Http.client.newCall(req(url, token, "application/octet-stream")).execute().use {
            if (!it.isSuccessful) throw ApiError("GitHub: HTTP ${it.code}"); it.body?.string() ?: ""
        }

    fun download(url: String, token: String, dest: File, sha: String?, progress: (Long, Long) -> Unit) {
        val md = MessageDigest.getInstance("SHA-256")
        val tmp = File(dest.path + ".part")
        try {
            Http.client.newCall(req(url, token, "application/octet-stream")).execute().use { r ->
                if (!r.isSuccessful) throw ApiError("Download failed: HTTP ${r.code}")
                val body = r.body ?: throw ApiError("Download failed: empty response")
                val total = body.contentLength()
                body.byteStream().use { input -> tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16); var done = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); md.update(buf, 0, n); done += n; progress(done, total) }
                } }
            }
        } catch (e: java.io.IOException) { tmp.delete(); throw ApiError("Download failed: ${e.message}") }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (sha != null && !hex.equals(sha, true)) { tmp.delete(); throw ApiError("The download didn't match its checksum, so it wasn't installed. Try again.") }
        if (!tmp.renameTo(dest)) { dest.delete(); tmp.renameTo(dest) }
    }
}

class Updater(private val app: AppState) {
    var repo by mutableStateOf(app.prefs.str("github_repo", "TheQuartzite/Gert"))
    var token by mutableStateOf(app.prefs.str("github_token"))
    var autoCheck by mutableStateOf(app.prefs.bool("update_auto", true))
    var busy by mutableStateOf(false)
    var progress by mutableFloatStateOf(-1f)
    var found by mutableStateOf<GitHub.Release?>(null)
    var message by mutableStateOf("")

    fun save() { app.save("github_repo", repo.trim()); app.save("github_token", token.trim()); app.save("update_auto", autoCheck) }

    fun check(manual: Boolean) {
        if (busy || repo.isBlank()) return
        busy = true; if (manual) message = "Checking…"
        app.scope.launch {
            try {
                val rel = withContext(Dispatchers.IO) { GitHub.latest(repo, token) }
                val cur = BuildConfig.VERSION_NAME
                when {
                    rel == null -> message = "The latest release has no Android build yet."
                    GitHub.newer(rel.version, cur) -> {
                        found = rel; message = "Gerät ${rel.version} is available (you have $cur)."
                        app.status = "Update available: Gerät ${rel.version} — see Settings."
                    }
                    else -> { found = null; message = "You're up to date (Gerät $cur)." }
                }
            } catch (e: Exception) {
                message = e.message ?: e.toString()
                if (manual) app.error("Update check failed", message)
            } finally { busy = false }
        }
    }

    fun install() {
        val rel = found ?: return
        val ctx = app.context
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            app.dialog = Dialog("One more step", "Android needs your permission for Gerät to install updates. " +
                "Turn on “Allow from this source”, come back, and press Install again.", GooseState.IDLE)
            try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
            return
        }
        busy = true; progress = 0f; message = "Downloading Gerät ${rel.version}…"
        app.busy("update", true)
        app.scope.launch {
            try {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
                val apk = File(dir, GitHub.APK)
                withContext(Dispatchers.IO) {
                    val sha = rel.shaUrl?.let { GitHub.fetchText(it, token).trim().split(Regex("\\s+")).firstOrNull() }
                    GitHub.download(rel.url, token, apk, sha) { d, t -> if (t > 0) app.scope.launch { progress = d.toFloat() / t } }
                }
                message = "Downloaded — Android will ask you to confirm the update."
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                message = ""; app.error("Update failed", e.message ?: e.toString())
            } finally { busy = false; progress = -1f; app.busy("update", false) }
        }
    }
}

@Composable
fun UpdateSettings(app: AppState) {
    val u = app.updater
    Section("Updates") {
        Dim("Gerät ${BuildConfig.VERSION_NAME}. New versions come from the GitHub releases of this repo.")
        Field(u.repo, { u.repo = it; u.save() }, label = "GitHub repo", placeholder = "owner/name")
        Field(u.token, { u.token = it; u.save() }, label = "GitHub token (for a private repo)", password = true)
        CheckRow("Check for updates when the app starts", u.autoCheck) { u.autoCheck = it; u.save() }
        if (u.progress >= 0f) androidx.compose.material3.LinearProgressIndicator(progress = { u.progress }, Modifier.fillMaxWidth())
        if (u.message.isNotEmpty()) Dim(u.message)
        ButtonRow {
            GhostButton("Check now", { u.check(manual = true) }, Modifier.weight(1f), enabled = !u.busy)
            if (u.found != null) PrimaryButton("Install ${u.found!!.version}", { u.install() }, Modifier.weight(1f), enabled = !u.busy)
        }
        u.found?.notes?.takeIf { it.isNotBlank() }?.let { Dim(it.take(1200)) }
    }
}

private fun Modifier.fillMaxWidth() = this.then(androidx.compose.foundation.layout.fillMaxWidth())

@Composable
fun ExtraSettings(app: AppState) {
    DaSettings(app)
    UpdateSettings(app)
}

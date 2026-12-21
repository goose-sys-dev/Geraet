package com.thequartzite.turncoat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.Path.Companion.toPath

object GitHub {
    var api = "https://api.github.com"

    data class Release(val version: String, val url: String, val shaUrl: String?, val notes: String, val page: String)

    fun parseVersion(t: String): Triple<Int, Int, Int> {
        val m = Regex("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").find(t) ?: return Triple(0, 0, 0)
        return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt())
    }
    fun newer(a: String, b: String): Boolean {
        val x = parseVersion(a); val y = parseVersion(b)
        return compareValuesBy(x, y, { it.first }, { it.second }, { it.third }) > 0
    }

    private fun headers() = mapOf("X-GitHub-Api-Version" to "2022-11-28")

    fun normalise(repo: String): String {
        val r = repo.trim().removePrefix("https://github.com/").trim('/')
        if (r.count { it == '/' } != 1) throw ApiError("GitHub repo should look like owner/name.")
        return r
    }

    /** Latest release that has a build for this platform (Turncoat.apk / .ipa / .AppImage). */
    suspend fun latest(repo: String, token: String, asset: String): Release? {
        val r = normalise(repo)
        val resp = try {
            Http.call(HttpMethod.Get, "$api/repos/$r/releases?per_page=40", token.trim(), "application/vnd.github+json",
                headers = headers(), raw = true)
        } catch (e: ApiError) { throw ApiError("Couldn't check GitHub: ${e.message}") }
        when (resp.code) {
            200 -> {}
            404 -> throw ApiError("No published release found for $r" +
                (if (token.isBlank()) " (it's private — add a token below)." else " — or the token can't see that repo."))
            401 -> throw ApiError("GitHub rejected the token (expired or mistyped?). Update it in Settings.")
            else -> throw ApiError("GitHub: HTTP ${resp.code}")
        }
        val rel = (JSON.parseToJsonElement(resp.text) as? kotlinx.serialization.json.JsonArray)
            ?.firstOrNull { (it.str("tag_name") ?: "").startsWith(TAG_PREFIX) && it.str("draft") != "true" } ?: return null
        val assets = rel.arr("assets")?.associate { a -> (a.str("name") ?: "") to (a.str("url") ?: a.str("browser_download_url") ?: "") } ?: emptyMap()
        val url = assets[asset]?.takeIf { u -> u.isNotEmpty() } ?: return null
        return Release((rel.str("tag_name") ?: "").removePrefix(TAG_PREFIX), url, assets["$asset.sha256"], rel.str("body") ?: "", rel.str("html_url") ?: "")
    }

    /** Asks GitHub for the asset with the token, then follows the redirect to its storage host without it. */
    private suspend fun resolve(url: String, token: String): String {
        val r = Http.call(HttpMethod.Get, url, token.trim(), "application/octet-stream", headers = headers(), raw = true,
            client = Http.noRedirect)
        return when {
            r.code in 300..399 && r.location != null -> r.location
            r.code in 200..299 -> url
            else -> throw ApiError("GitHub: HTTP ${r.code}")
        }
    }

    suspend fun fetchText(url: String, token: String): String {
        val target = resolve(url, token)
        val auth = if (target == url) token.trim() else null
        return Http.call(HttpMethod.Get, target, auth, "application/octet-stream", headers = headers()).text
    }

    suspend fun download(url: String, token: String, dest: String, sha: String?, progress: (Long, Long) -> Unit) {
        val target = resolve(url, token)
        val auth = if (target == url) token.trim() else ""
        val buf = Buffer()
        try {
            Http.client.prepareGet(target) {
                header("User-Agent", Http.userAgent()); header("Accept", "application/octet-stream")
                if (auth.isNotEmpty()) header("Authorization", "Bearer $auth")
            }.execute { r ->
                if (!r.status.isSuccess()) throw ApiError("Download failed: HTTP ${r.status.value}")
                val total = r.headers["Content-Length"]?.toLongOrNull() ?: -1L
                val ch = r.channel()
                val chunk = ByteArray(1 shl 16)
                var done = 0L
                while (true) {
                    val n = ch.readAvailable(chunk, 0, chunk.size)
                    if (n < 0) break
                    if (n == 0) { if (ch.isClosedForRead) break else continue }
                    buf.write(chunk, 0, n); done += n; progress(done, total)
                }
            }
        } catch (e: ApiError) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { throw ApiError("Download failed: ${e.message}") }
        val bytes = buf.readByteArray()
        if (sha != null && !sha256Hex(bytes).equals(sha, true)) throw ApiError("The download didn't match its checksum, so it wasn't installed. Try again.")
        val path = dest.toPath()
        path.parent?.let { fileSystem.createDirectories(it) }
        fileSystem.write(path) { write(bytes) }
    }
}

/** Where new versions are published (moved from TheQuartzite/Gert; public, so no token needed). */
const val RELEASE_REPO = "goose-sys-dev/Geraet"
/** Turncoat shares Turncoat's repo; its releases are tagged turncoat-v1.2.3. */
const val TAG_PREFIX = "turncoat-v"

class Updater(private val app: AppState) {
    var repo by mutableStateOf(app.prefs.str("github_repo", RELEASE_REPO).ifBlank { RELEASE_REPO })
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
                val rel = withContext(IO) { GitHub.latest(repo, token, platform.updateAsset) }
                when {
                    rel == null -> message = "The latest release has no ${platform.name} build yet."
                    GitHub.newer(rel.version, APP_VERSION) -> {
                        found = rel; message = "Turncoat ${rel.version} is available (you have $APP_VERSION)."
                        app.status = "Update available: Turncoat ${rel.version} — see Settings."
                    }
                    else -> { found = null; message = "You're up to date (Turncoat $APP_VERSION)." }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                message = errText(e)
                if (manual) app.error("Update check failed", message)
            } finally { busy = false }
        }
    }

    fun install() {
        val rel = found ?: return
        busy = true; progress = 0f; message = "Downloading Turncoat ${rel.version}…"
        app.busy("update", true)
        app.scope.launch {
            try {
                val dest = platform.cacheDir.trimEnd('/') + "/updates/" + platform.updateAsset
                withContext(IO) {
                    val sha = rel.shaUrl?.let { GitHub.fetchText(it, token).trim().split(Regex("\\s+")).firstOrNull() }
                    GitHub.download(rel.url, token, dest, sha) { d, t -> if (t > 0) app.scope.launch { progress = d.toFloat() / t } }
                }
                message = platform.installUpdate(dest) ?: "Downloaded — confirm the update when asked."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                message = ""; app.error("Update failed", errText(e))
            } finally { busy = false; progress = -1f; app.busy("update", false) }
        }
    }
}

@Composable
fun UpdateSettings(app: AppState) {
    val u = app.updater
    Section("Updates") {
        Dim("Turncoat $APP_VERSION. New versions come from the GitHub releases of this repo. ${platform.updateHint}")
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


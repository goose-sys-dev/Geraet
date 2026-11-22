package com.thequartzite.geraet

import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom

data class DaUploadRequest(val bytes: ByteArray, val name: String, val tags: String)

object DeviantArt {
    var base = "https://www.deviantart.com"
    const val SCOPES = "basic user browse stash publish"
    const val DEFAULT_PORT = 8457
    val MATURE_CLASSES = listOf("nudity", "sexual", "gore", "language", "ideology")

    fun redirectUri(port: Int) = "http://localhost:$port/callback"

    private fun b64url(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    fun pkcePair(): Pair<String, String> {
        val v = b64url(ByteArray(48).also { SecureRandom().nextBytes(it) })
        return v to b64url(MessageDigest.getInstance("SHA-256").digest(v.toByteArray()))
    }

    fun authorizeUrl(clientId: String, port: Int, challenge: String, state: String): String =
        Uri.parse("$base/oauth2/authorize").buildUpon()
            .appendQueryParameter("response_type", "code").appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri(port)).appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state).appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256").build().toString()

    /** DeviantArt sometimes reports errors with HTTP 200, so every body is inspected. */
    private fun check(o: JsonObject): JsonObject {
        if (o.str("status") == "error" || o["error"] != null) {
            var desc = o.str("error_description") ?: o.str("error") ?: "unknown error"
            val det = o.obj("error_details")
            if (det != null && det.isNotEmpty()) desc += " (" + det.entries.joinToString("; ") { (k, v) -> "$k: ${v.toString().trim('"')}" } + ")"
            throw ApiError("DeviantArt: $desc")
        }
        return o
    }

    private fun send(req: Request): JsonObject {
        val resp = try { Http.client.newCall(req).execute() } catch (e: java.io.IOException) {
            throw ApiError("Could not reach DeviantArt: ${e.message}")
        }
        resp.use {
            val body = it.body?.string() ?: ""
            val obj = try { JSON.parseToJsonElement(body) as? JsonObject } catch (_: Exception) { null }
            if (!it.isSuccessful) {
                if (obj != null) try { check(obj) } catch (e: ApiError) { throw ApiError("${e.message} (HTTP ${it.code})") }
                throw ApiError("DeviantArt: HTTP ${it.code}")
            }
            return check(obj ?: throw ApiError("DeviantArt returned something that isn't JSON."))
        }
    }

    private fun builder(url: String, token: String?) = Request.Builder().url(url)
        .header("User-Agent", Http.userAgent()).header("Accept", "application/json")
        .apply { if (token != null) header("Authorization", "Bearer $token") }

    fun postForm(url: String, fields: List<Pair<String, String>>, token: String? = null): JsonObject {
        val fb = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        return send(builder(url, token).post(fb).build())
    }

    fun exchange(clientId: String, secret: String, code: String, verifier: String, port: Int) = postForm("$base/oauth2/token",
        listOf("grant_type" to "authorization_code", "code" to code, "client_id" to clientId,
            "redirect_uri" to redirectUri(port), "code_verifier" to verifier) + (if (secret.isNotBlank()) listOf("client_secret" to secret) else emptyList()))

    fun refresh(clientId: String, secret: String, rt: String) = postForm("$base/oauth2/token",
        listOf("grant_type" to "refresh_token", "refresh_token" to rt, "client_id" to clientId) +
            (if (secret.isNotBlank()) listOf("client_secret" to secret) else emptyList()))

    fun whoami(token: String) = send(builder("$base/api/v1/oauth2/user/whoami", token).build()).str("username") ?: ""

    /** Letters, numbers and underscores only; phrases become one tag each ("silver hair" → silver_hair). */
    fun cleanTags(raw: String): List<String> {
        val out = mutableListOf<String>()
        for (piece in raw.split(Regex("[,\\n#]+"))) {
            val t = piece.trim().replace(Regex("[^0-9A-Za-z_]+"), "_").replace(Regex("_+"), "_").trim('_').take(50)
            if (t.isNotEmpty() && out.none { it.equals(t, true) }) out += t
        }
        return out.take(30)
    }

    data class Meta(val title: String, val description: String, val tags: List<String>, val publish: Boolean,
                    val mature: String?, val matureClasses: List<String>, val noai: Boolean, val comments: Boolean, val agree: Boolean)

    data class Result(val url: String, val published: Boolean)

    fun upload(token: String, png: ByteArray, filename: String, m: Meta, progress: (String) -> Unit): Result {
        progress("Uploading to Sta.sh…")
        val safe = filename.filter { it.isLetterOrDigit() || it in "._-" }.ifEmpty { "image.png" }
        val mime = "image/" + Storage.imageExt(png).replace("jpg", "jpeg")
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("title", m.title.take(50)).addFormDataPart("artist_comments", m.description)
            .addFormDataPart("is_ai_generated", "true").addFormDataPart("noai", m.noai.toString())
        m.tags.forEach { mb.addFormDataPart("tags[]", it) }
        mb.addFormDataPart("file", safe, png.toRequestBody(mime.toMediaType()))
        val sub = send(builder("$base/api/v1/oauth2/stash/submit", token).post(mb.build()).build())
        val itemid = sub["itemid"]?.toString()?.trim('"')?.toLongOrNull()
            ?: throw ApiError("DeviantArt accepted the upload but didn't return a Sta.sh item id.")
        val stash = "https://sta.sh/0" + itemid.toString(16)
        if (!m.publish) return Result(stash, false)
        progress("Publishing to your gallery…")
        val f = mutableListOf("itemid" to itemid.toString(), "is_ai_generated" to "true", "noai" to m.noai.toString(),
            "is_mature" to (m.mature != null).toString(), "allow_comments" to m.comments.toString(),
            "agree_submission" to m.agree.toString(), "agree_tos" to m.agree.toString())
        if (m.mature != null) { f += "mature_level" to m.mature; m.matureClasses.forEach { f += "mature_classification[]" to it } }
        m.tags.forEach { f += "tags[]" to it }
        val pub = postForm("$base/api/v1/oauth2/stash/publish", f, token)
        return Result(pub.str("url") ?: stash, true)
    }
}

/** The linked DeviantArt account, kept in preferences. Access tokens last an hour, refresh tokens three months. */
class DaAccount(private val app: AppState) {
    private val pr = app.prefs
    var clientId by mutableStateOf(pr.str("da_client_id"))
    var secret by mutableStateOf(pr.str("da_client_secret"))
    var port by mutableStateOf(pr.int("da_port", DeviantArt.DEFAULT_PORT))
    var username by mutableStateOf(pr.str("da_username"))
    var linked by mutableStateOf(pr.str("da_refresh").isNotEmpty() || pr.str("da_access").isNotEmpty())
    var scope by mutableStateOf<String?>(pr.str("da_scope").ifEmpty { null })
    var linking by mutableStateOf(false)
    @Volatile private var server: ServerSocket? = null

    val canBrowse: Boolean? get() = scope?.split(" ")?.contains("browse")

    fun saveSetup() { app.save("da_client_id", clientId.trim()); app.save("da_client_secret", secret.trim()); app.save("da_port", port) }

    private fun store(tok: JsonObject) {
        tok.str("scope")?.let { scope = it; app.save("da_scope", it) }
        app.save("da_access", tok.str("access_token"))
        tok.str("refresh_token")?.let { app.save("da_refresh", it) }
        app.save("da_expires", System.currentTimeMillis() + ((tok.num("expires_in") ?: 3600.0) * 1000).toLong())
        linked = true
    }

    /** Blocking: returns a valid access token, refreshing it if needed. */
    fun token(): String {
        val acc = pr.str("da_access")
        if (acc.isNotEmpty() && pr.long("da_expires", 0) > System.currentTimeMillis() + 60_000) return acc
        val rt = pr.str("da_refresh")
        if (rt.isEmpty()) throw ApiError("DeviantArt isn't linked yet — open Settings → DeviantArt → Link account.")
        val tok = try { DeviantArt.refresh(clientId.trim(), secret.trim(), rt) } catch (e: ApiError) {
            throw ApiError("${e.message}\n\nYour DeviantArt link may have expired (they last three months). Open Settings → DeviantArt and link the account again.")
        }
        store(tok)
        return tok.str("access_token")!!
    }

    fun unlink() {
        listOf("da_access", "da_refresh", "da_expires", "da_username", "da_scope").forEach { app.save(it, null) }
        linked = false; username = ""; scope = null
    }

    fun cancelLink() { try { server?.close() } catch (_: Exception) {} }

    /** Opens DeviantArt in the browser and waits for it to redirect back to localhost:<port>. */
    fun link() {
        if (clientId.isBlank()) return app.error("DeviantArt", "Paste your DeviantArt app's client_id first.")
        if (linking) return
        saveSetup()
        val (verifier, challenge) = DeviantArt.pkcePair()
        val state = DeviantArt.pkcePair().first.take(24)
        val p = port
        val ss = try { ServerSocket(p, 4, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 300_000 } } catch (e: Exception) {
            return app.error("DeviantArt", "Couldn't listen on localhost:$p (${e.message}). Pick another port, update the Redirect URI on DeviantArt, and try again.")
        }
        server = ss
        linking = true
        app.status = "Waiting for DeviantArt in your browser…"
        try {
            app.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DeviantArt.authorizeUrl(clientId.trim(), p, challenge, state)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { ss.close(); linking = false; return app.error("DeviantArt", "Couldn't open a browser: ${e.message}") }
        app.scope.launch {
            try {
                val code = withContext(Dispatchers.IO) { waitForCode(ss, state) }
                val tok = withContext(Dispatchers.IO) { DeviantArt.exchange(clientId.trim(), secret.trim(), code, verifier, p) }
                store(tok)
                val name = withContext(Dispatchers.IO) { try { DeviantArt.whoami(tok.str("access_token")!!) } catch (_: Exception) { "" } }
                username = name; app.save("da_username", name)
                app.mascot(GooseState.DONE, 5000)
                app.status = "DeviantArt linked" + (if (name.isNotEmpty()) " as $name." else ".")
            } catch (e: SocketTimeoutException) { app.status = "DeviantArt linking timed out."
            } catch (e: java.net.SocketException) { app.status = "DeviantArt linking cancelled."
            } catch (e: Exception) { app.error("DeviantArt linking failed", e.message ?: e.toString())
            } finally { linking = false; try { ss.close() } catch (_: Exception) {}; server = null }
        }
    }

    private fun waitForCode(ss: ServerSocket, state: String): String {
        while (true) {
            ss.accept().use { sock ->
                val line = sock.getInputStream().bufferedReader().readLine() ?: ""
                val path = line.split(" ").getOrNull(1) ?: ""
                val q = path.substringAfter('?', "").split("&").filter { "=" in it }
                    .associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
                val ok = path.startsWith("/callback") && q["state"] == state && q["code"] != null
                val err = q["error_description"] ?: q["error"]
                val msg = when {
                    ok -> "Gerät is linked to DeviantArt. You can close this tab and go back to the app."
                    err != null -> "DeviantArt said: $err"
                    else -> null
                }
                if (msg != null || path.startsWith("/callback")) {
                    val html = "<html><body style='background:#020904;color:#3dff7a;font:20px monospace;padding:2em'>" +
                        "<h2>GERÄT</h2><p>${(msg ?: "Unexpected response.").replace("<", "&lt;")}</p></body></html>"
                    val bytes = html.toByteArray()
                    sock.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes); flush()
                    }
                } else sock.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                if (ok) return q["code"]!!
                if (err != null) throw ApiError("DeviantArt: $err")
            }
        }
    }

    fun suggest(frag: String): List<NovelAI.Tag> {
        val prefix = frag.trim().replace(' ', '_').filter { it.isLetterOrDigit() || it == '_' }
        if (prefix.length < 3 || !linked || canBrowse == false) return emptyList()
        val tok = token()
        val url = Uri.parse("${DeviantArt.base}/api/v1/oauth2/browse/tags/search").buildUpon().appendQueryParameter("tag_name", prefix).build().toString()
        val res = Request.Builder().url(url).header("User-Agent", Http.userAgent()).header("Authorization", "Bearer $tok")
            .header("Accept", "application/json").build()
        val body = try { Http.client.newCall(res).execute().use { if (it.code == 403) { scope = scope ?: "basic"; return emptyList() }; it.body?.string() ?: "" } }
            catch (e: java.io.IOException) { return emptyList() }
        val arr = try { JSON.parseToJsonElement(body).arr("results") } catch (_: Exception) { null } ?: return emptyList()
        return arr.mapNotNull { it.str("tag_name") }.take(10).map { NovelAI.Tag(it) }
    }
}

@Composable
fun DaSettings(app: AppState) {
    val da = app.da
    Section("DeviantArt") {
        if (da.linked) {
            Dim("Linked" + (if (da.username.isNotEmpty()) " as ${da.username}" else "") + ".")
            if (da.canBrowse == false) Dim("This link doesn't include tag suggestions. Unlink and link again to enable them.")
            ButtonRow { GhostButton("Unlink", { da.unlink() }) }
        } else {
            Dim("One-time setup: on a computer, open deviantart.com/developers/apps, register an app, add this Redirect URI " +
                "to its whitelist, then paste the client_id here.")
            Heading("Redirect URI"); Dim(DeviantArt.redirectUri(da.port))
            Field(da.clientId, { da.clientId = it }, label = "client_id")
            Field(da.secret, { da.secret = it }, label = "client_secret (optional)", password = true)
            Field(da.port.toString(), { v -> v.toIntOrNull()?.let { da.port = it.coerceIn(1024, 65535) } }, label = "Port",
                keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            ButtonRow {
                if (da.linking) { PrimaryButton("Waiting for browser…", {}, Modifier.weight(1f), enabled = false); GhostButton("Cancel", { da.cancelLink() }) }
                else PrimaryButton("Link account", { da.link() }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun DaUploadDialog(app: AppState, req: DaUploadRequest, onClose: () -> Unit) {
    val p = LocalPalette.current
    val da = app.da
    val bmp = remember(req) { Storage.imageBitmap(req.bytes) }
    val size = remember(req) { Storage.decode(req.bytes)?.let { "${it.width}×${it.height} px" } ?: "" }
    var title by remember { mutableStateOf(req.name.substringBeforeLast('.').take(50)) }
    var desc by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf(TextFieldValue(req.tags)) }
    var publish by remember { mutableStateOf(true) }
    var mature by remember { mutableStateOf<String?>(null) }
    val classes = remember { mutableStateOf(setOf<String>()) }
    var noai by remember { mutableStateOf(app.prefs.bool("da_noai", true)) }
    var comments by remember { mutableStateOf(true) }
    var agree by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val clean = DeviantArt.cleanTags(tags.text)
    val ready = da.linked && title.isNotBlank() && !busy && (!publish || agree) && (mature == null || classes.value.isNotEmpty() || !publish)
    Dialog({ if (!busy) onClose() }, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.95f).widthIn(max = 640.dp).border(2.dp, if (p.retro) p.text else p.faint), color = p.bg) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading("Upload to DeviantArt")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    bmp?.let { Image(it, null, Modifier.size(72.dp).border(1.dp, p.dim), contentScale = ContentScale.Crop) }
                    HGap(10)
                    Dim(size + "\n" + (if (da.linked) "Account: ${da.username.ifEmpty { "linked" }}" else "Not linked — set it up in Settings first."))
                }
                Field(title, { title = it.take(50) }, label = "Title")
                Field(desc, { desc = it }, label = "Description", singleLine = false, minLines = 2)
                Heading("Tags")
                TagField(tags, { tags = it }, { da.suggest(it) }, enabled = da.linked && app.tagSuggest, minChars = 3, minLines = 2)
                Dim("${clean.size} tag(s): " + clean.joinToString(" ") { "#$it" })
                Chooser("Destination", listOf("Publish to my gallery" to true, "Sta.sh only (private)" to false), publish, { publish = it })
                if (publish) {
                    Chooser("Mature", listOf<Pair<String, String?>>("Not mature" to null, "Mature — moderate" to "moderate", "Mature — strict" to "strict"),
                        mature, { mature = it })
                    if (mature != null) DeviantArt.MATURE_CLASSES.forEach { c ->
                        CheckRow(c, c in classes.value) { on -> classes.value = if (on) classes.value + c else classes.value - c }
                    }
                }
                CheckRow("Created with AI (always on)", true) {}
                CheckRow("NoAI — don't allow third-party AI datasets to use this", noai) { noai = it }
                if (publish) {
                    CheckRow("Allow comments", comments) { comments = it }
                    CheckRow("I agree to DeviantArt's Submission Policy and Terms of Service", agree) { agree = it }
                }
                if (status.isNotEmpty()) Dim(status)
                ButtonRow {
                    PrimaryButton(if (busy) "Uploading…" else if (publish) "Publish" else "Upload to Sta.sh", {
                        app.save("da_noai", noai)
                        busy = true; app.busy("deviantart", true)
                        val meta = DeviantArt.Meta(title.trim(), desc, clean, publish, if (publish) mature else null,
                            classes.value.toList(), noai, comments, agree)
                        app.scope.launch {
                            try {
                                val res = withContext(Dispatchers.IO) {
                                    DeviantArt.upload(da.token(), req.bytes, req.name, meta) { s -> app.scope.launch { status = s } }
                                }
                                app.mascot(GooseState.DONE, 6000)
                                app.dialog = com.thequartzite.geraet.Dialog(if (res.published) "Published" else "Uploaded to Sta.sh",
                                    (if (res.published) "It's live in your gallery:\n" else "Saved privately to Sta.sh:\n") + res.url, GooseState.DONE)
                                try { app.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                                onClose()
                            } catch (e: Exception) {
                                status = ""; app.error("DeviantArt upload failed", e.message ?: e.toString())
                            } finally { busy = false; app.busy("deviantart", false) }
                        }
                    }, Modifier.weight(1f), enabled = ready)
                    GhostButton("Cancel", onClose, enabled = !busy)
                }
            }
        }
    }
}

private fun Modifier.widthIn(max = 640.dp) = this.then(Modifier.heightIn(max = 2000.dp))

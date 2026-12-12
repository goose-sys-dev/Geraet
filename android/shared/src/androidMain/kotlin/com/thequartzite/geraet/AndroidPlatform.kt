package com.thequartzite.geraet

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipInputStream

class AndroidPrefs(ctx: Context) : Prefs {
    private val sp: SharedPreferences = ctx.getSharedPreferences("geraet", Context.MODE_PRIVATE)
    override fun str(k: String, d: String): String = sp.getString(k, d) ?: d
    override fun bool(k: String, d: Boolean): Boolean = sp.getBoolean(k, d)
    override fun int(k: String, d: Int): Int = sp.getInt(k, d)
    override fun float(k: String, d: Float): Float = sp.getFloat(k, d)
    override fun long(k: String, d: Long): Long = sp.getLong(k, d)
    override fun put(k: String, v: Any?) {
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

class AndroidPlatform private constructor(val ctx: Context) : Platform {
    override val name = "Android"
    override val prefs: Prefs = AndroidPrefs(ctx)
    override val cacheDir: String = ctx.cacheDir.absolutePath
    override val galleryName = "Pictures/NovelAI"
    override val updateAsset = "Geraet.apk"
    override val updateHint = "Updates install over the top, keeping your settings."

    override suspend fun saveImage(bytes: ByteArray, baseName: String): String? = withContext(Dispatchers.IO) {
        val ext = imageExt(bytes)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$baseName.$ext")
            put(MediaStore.Images.Media.MIME_TYPE, imageMime(bytes))
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NovelAI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (e: Exception) {
            resolver.delete(uri, null, null); null
        }
    }

    private fun sendIntent(refs: List<String>): Intent {
        val uris = refs.map { Uri.parse(it) }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                   else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = "image/*"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return send
    }

    override fun share(refs: List<String>, title: String) {
        if (refs.isEmpty()) return
        ctx.startActivity(Intent.createChooser(sendIntent(refs), title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** KDE Connect asks which PC; without it, the normal share sheet opens instead. */
    override fun sendToPc(refs: List<String>): Boolean {
        if (refs.isEmpty()) return false
        val kde = Intent(sendIntent(refs)).setPackage(KDE_CONNECT)
        return if (kde.resolveActivity(ctx.packageManager) != null) { ctx.startActivity(kde); true }
        else { share(refs, "Send to PC"); false }
    }

    override fun openUrl(url: String) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun openAuthPage(url: String) = openUrl(url)
    override fun closeAuthPage() {}

    override fun installUpdate(path: String): String? {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
            return "Android needs your permission first: turn on “Allow from this source”, come back, and press Install again."
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(path))
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Downloaded — Android will ask you to confirm the update."
    }

    override val modelsDir: String = File(ctx.filesDir, "3D").absolutePath
    override val modelsName = "Download/Gerät"

    override fun shareFiles(paths: List<String>, toPc: Boolean): Boolean {
        if (paths.isEmpty()) return false
        val uris = paths.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(it)) }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                   else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = if (paths.all { it.endsWith(".glb") }) "model/gltf-binary" else "application/octet-stream"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (toPc) {
            val kde = Intent(send).setPackage(KDE_CONNECT)
            if (kde.resolveActivity(ctx.packageManager) != null) { ctx.startActivity(kde); return true }
        }
        ctx.startActivity(Intent.createChooser(send, if (toPc) "Send to PC" else "Share model").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return !toPc
    }

    override suspend fun saveCopy(path: String, name: String): String? = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, if (name.endsWith(".glb")) "model/gltf-binary" else "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/Gerät")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out -> File(path).inputStream().use { it.copyTo(out) } }
            values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri.toString()
        } catch (e: Exception) { resolver.delete(uri, null, null); null }
    }

    fun read(uri: Uri): ByteArray =
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ApiError("Couldn't read that file.")

    companion object {
        const val KDE_CONNECT = "org.kde.kdeconnect_tp"
        fun install(ctx: Context) {
            if (!platformReady) platform = AndroidPlatform(ctx.applicationContext)
        }
        val current: AndroidPlatform get() = platform as AndroidPlatform
    }
}

@Composable
actual fun rememberImagePicker(multiple: Boolean, onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    fun handle(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            try {
                val files = withContext(Dispatchers.IO) {
                    uris.map { PickedFile(AndroidPlatform.current.read(it), it.lastPathSegment ?: "image") }
                }
                onPicked(files)
            } catch (e: Exception) { AppState.get().error("Couldn't open image", errText(e)) }
        }
    }
    val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { handle(it) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> handle(listOfNotNull(u)) }
    val open: () -> Unit = { if (multiple) many.launch(req) else one.launch(req) }
    return open
}

@Composable
actual fun rememberTextOpener(onOpened: (String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try { onOpened(withContext(Dispatchers.IO) { AndroidPlatform.current.read(uri).decodeToString() }) }
            catch (e: Exception) { AppState.get().error("Couldn't open", errText(e)) }
        }
    }
    return { l.launch(arrayOf("text/*")) }
}

@Composable
actual fun rememberFileOpener(onOpened: (PickedFile) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try { onOpened(withContext(Dispatchers.IO) { PickedFile(AndroidPlatform.current.read(uri), uri.lastPathSegment?.substringAfterLast('/') ?: "model.glb") }) }
            catch (e: Exception) { AppState.get().error("Couldn't open", errText(e)) }
        }
    }
    return { l.launch(arrayOf("model/gltf-binary", "model/gltf+json", "application/octet-stream", "*/*")) }
}

@Composable
actual fun rememberTextSaver(onSaved: () -> Unit): (String, String) -> Unit {
    val scope = rememberCoroutineScope()
    var pending = ""
    val l = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    AndroidPlatform.current.ctx.contentResolver.openOutputStream(uri)?.use { it.write(pending.encodeToByteArray()) }
                }
                onSaved()
            } catch (e: Exception) { AppState.get().error("Couldn't save", errText(e)) }
        }
    }
    return { name, text -> pending = text; l.launch(name) }
}

actual val IO: CoroutineDispatcher = Dispatchers.IO
actual fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)
actual fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
actual fun unzip(raw: ByteArray): List<Pair<String, ByteArray>> {
    val out = mutableListOf<Pair<String, ByteArray>>()
    ZipInputStream(ByteArrayInputStream(raw)).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            if (!e.isDirectory) out += e.name to z.readBytes()
        }
    }
    return out
}
actual val fileSystem: okio.FileSystem = okio.FileSystem.SYSTEM

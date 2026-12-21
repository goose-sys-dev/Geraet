package com.thequartzite.turncoat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.awt.FileDialog
import java.awt.Frame
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipInputStream

private val home: String = System.getProperty("user.home") ?: "."
private fun xdg(env: String, fallback: String) = (System.getenv(env)?.takeIf { it.isNotBlank() } ?: "$home/$fallback")

/** Settings kept as JSON in ~/.config/turncoat/settings.json. */
class DesktopPrefs(private val file: File) : Prefs {
    private val map: MutableMap<String, JsonPrimitive> = try {
        (JSON.parseToJsonElement(file.readText()) as JsonObject).mapValues { it.value as JsonPrimitive }.toMutableMap()
    } catch (_: Exception) { mutableMapOf() }

    override fun str(k: String, d: String): String = map[k]?.contentOrNull ?: d
    override fun bool(k: String, d: Boolean): Boolean = map[k]?.booleanOrNull ?: d
    override fun int(k: String, d: Int): Int = map[k]?.longOrNull?.toInt() ?: d
    override fun float(k: String, d: Float): Float = map[k]?.doubleOrNull?.toFloat() ?: d
    override fun long(k: String, d: Long): Long = map[k]?.longOrNull ?: d
    @Synchronized override fun put(k: String, v: Any?) {
        when (v) {
            null -> map.remove(k)
            is Boolean -> map[k] = JsonPrimitive(v)
            is Number -> map[k] = JsonPrimitive(v)
            else -> map[k] = JsonPrimitive(v.toString())
        }
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JsonObject(map).toString())
            tmp.renameTo(file)
        } catch (_: Exception) {}
    }
}

/** Linux desktop (Bazzite): XDG folders, xdg-open for links and folders, AppImage self-update. */
class DesktopPlatform private constructor() : Platform {
    private val config = File(xdg("XDG_CONFIG_HOME", ".config"), "turncoat")
    private val data = File(xdg("XDG_DATA_HOME", ".local/share"), "turncoat")
    private val pictures = File(System.getenv("XDG_PICTURES_DIR")?.takeIf { it.isNotBlank() } ?: "$home/Pictures", "Turncoat")

    override val name = "Linux"
    override val prefs: Prefs = DesktopPrefs(File(config, "settings.json"))
    override val cacheDir: String = File(xdg("XDG_CACHE_HOME", ".cache"), "turncoat").absolutePath
    override val galleryName = "Pictures/Turncoat"
    override val updateAsset = "Turncoat.AppImage"
    override val updateHint = "Install replaces the AppImage you're running; restart Turncoat afterwards."

    override suspend fun saveImage(bytes: ByteArray, baseName: String): String? = withContext(Dispatchers.IO) {
        pictures.mkdirs()
        val ext = imageExt(bytes)
        val safe = baseName.replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { "turncoat" }
        var f = File(pictures, "$safe.$ext"); var n = 2
        while (f.exists()) { f = File(pictures, "${safe}_$n.$ext"); n++ }
        f.writeBytes(bytes)
        f.absolutePath
    }

    private fun open(target: String) {
        try { ProcessBuilder("xdg-open", target).inheritIO().start() }
        catch (_: Exception) { try { java.awt.Desktop.getDesktop().open(File(target)) } catch (_: Exception) {} }
    }

    /** No share sheet on the desktop: show the file in its folder. */
    override fun share(refs: List<String>, title: String) { refs.firstOrNull()?.let { open(File(it).parent ?: it) } }
    override fun sendToPc(refs: List<String>): Boolean { share(refs, ""); return true }
    override fun openUrl(url: String) {
        try { ProcessBuilder("xdg-open", url).start() } catch (_: Exception) {
            try { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) } catch (_: Exception) {}
        }
    }
    override fun openAuthPage(url: String) = openUrl(url)
    override fun closeAuthPage() {}

    override fun installUpdate(path: String): String? {
        val running = System.getenv("APPIMAGE")?.takeIf { it.isNotBlank() }
            ?: return "Downloaded to $path. Turncoat isn't running from an AppImage, so replace it yourself."
        val target = File(running)
        val tmp = File(target.parentFile, ".${target.name}.new")
        File(path).copyTo(tmp, overwrite = true)
        tmp.setExecutable(true)
        if (!tmp.renameTo(target)) return "Couldn't replace ${target.name}. The new version is at $path."
        return "Updated. Restart Turncoat to use the new version."
    }

    override val modelsDir: String = File(data, "models").absolutePath
    override val modelsName = "~/.local/share/turncoat"
    override fun shareFiles(paths: List<String>, toPc: Boolean): Boolean { share(paths, ""); return true }
    override suspend fun saveCopy(path: String, name: String): String? = withContext(Dispatchers.IO) {
        val dl = File("$home/Downloads").apply { mkdirs() }
        File(path).copyTo(File(dl, name), overwrite = true).absolutePath
    }

    companion object {
        fun install() { if (!platformReady) platform = DesktopPlatform() }
    }
}

@Composable
actual fun rememberImagePicker(multiple: Boolean, onPicked: (List<PickedFile>) -> Unit): () -> Unit = remember(multiple) {
    {
        val d = FileDialog(null as Frame?, "Add images", FileDialog.LOAD)
        d.isMultipleMode = multiple
        d.setFilenameFilter { _, n -> n.lowercase().let { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp") } }
        d.isVisible = true
        val picked = d.files.orEmpty().mapNotNull { f -> try { PickedFile(f.readBytes(), f.name) } catch (_: Exception) { null } }
        if (picked.isNotEmpty()) onPicked(picked)
    }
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

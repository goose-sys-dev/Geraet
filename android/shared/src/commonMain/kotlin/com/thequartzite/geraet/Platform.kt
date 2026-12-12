package com.thequartzite.geraet

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher

/** Saved settings (Android SharedPreferences / iOS NSUserDefaults). */
interface Prefs {
    fun str(k: String, d: String = ""): String
    fun bool(k: String, d: Boolean): Boolean
    fun int(k: String, d: Int): Int
    fun float(k: String, d: Float): Float
    fun long(k: String, d: Long): Long
    fun put(k: String, v: Any?)
}

/** Everything that differs between Android and the iPad. */
interface Platform {
    /** "Android" or "iPadOS". */
    val name: String
    val prefs: Prefs
    /** A private folder for caches (encoded vibes, downloads). */
    val cacheDir: String
    /** Where saved images end up, for messages ("Pictures/NovelAI", "Photos"). */
    val galleryName: String
    /** The release file this platform installs ("Geraet.apk" / "Geraet.ipa"). */
    val updateAsset: String
    /** How updates get installed, shown in Settings. */
    val updateHint: String

    /** Saves an image where the user's photos live; returns a reference used for sharing. */
    suspend fun saveImage(bytes: ByteArray, baseName: String): String?
    fun share(refs: List<String>, title: String)
    /** Sends to a PC (KDE Connect on Android). Returns false if it fell back to the share sheet. */
    fun sendToPc(refs: List<String>): Boolean
    fun openUrl(url: String)
    /** Opens the DeviantArt sign-in page; iPad keeps it inside the app so the sign-in can finish. */
    fun openAuthPage(url: String)
    fun closeAuthPage()
    /** Installs (Android) or hands over (iPad: share sheet → SideStore) a downloaded update. */
    fun installUpdate(path: String): String?

    /** Where Meshy 3D models are kept (a folder per model). */
    val modelsDir: String
    /** Where "Save a copy" puts model files, for messages. */
    val modelsName: String
    /** Shares files (3D models); toPc tries KDE Connect first on Android. Returns false if KDE Connect is missing. */
    fun shareFiles(paths: List<String>, toPc: Boolean = false): Boolean
    /** Copies a file somewhere the user can find it (Downloads on Android; the share sheet's Save to Files on iPad). */
    suspend fun saveCopy(path: String, name: String): String?
}

lateinit var platform: Platform
val platformReady: Boolean get() = ::platform.isInitialized

class PickedFile(val bytes: ByteArray, val name: String)

/** Returns a function that opens the photo picker. */
@Composable expect fun rememberImagePicker(multiple: Boolean, onPicked: (List<PickedFile>) -> Unit): () -> Unit
/** Returns a function that opens any file (3D models). */
@Composable expect fun rememberFileOpener(onOpened: (PickedFile) -> Unit): () -> Unit
/** Returns a function that opens a text file. */
@Composable expect fun rememberTextOpener(onOpened: (String) -> Unit): () -> Unit
/** Returns a function that saves text to a file the user picks. */
@Composable expect fun rememberTextSaver(onSaved: () -> Unit): (suggestedName: String, text: String) -> Unit

/** Image work done with Android Bitmaps or Skia on the iPad. */
expect object Img {
    fun bitmap(bytes: ByteArray): ImageBitmap?
    fun size(bytes: ByteArray): Pair<Int, Int>?
    fun thumb(bytes: ByteArray, max: Int): ImageBitmap?
    /** RGB PNG at exactly w×h: cover-fit, centre crop (img2img base). */
    fun coverPng(bytes: ByteArray, w: Int, h: Int): ByteArray
    /** Fit inside cw×ch on black, nothing cropped (Precise Reference). */
    fun letterboxPng(bytes: ByteArray, cw: Int, ch: Int): ByteArray
    /** PNG no bigger than max px on the long side. */
    fun fitPng(bytes: ByteArray, max: Int): ByteArray
    /** Joins images edge to edge; without match every pixel is copied 1:1. */
    fun stitch(sources: List<ByteArray>, vertical: Boolean, align: String, gap: Int, background: Int?, match: Boolean): Stitched
}

class Stitched(val png: ByteArray, val preview: ImageBitmap, val width: Int, val height: Int)

expect val IO: CoroutineDispatcher
expect fun sha256(data: ByteArray): ByteArray
expect fun randomBytes(n: Int): ByteArray
/** Entries of a zip archive (NovelAI sends images zipped). */
expect fun unzip(raw: ByteArray): List<Pair<String, ByteArray>>

/** The device file system (okio). */
expect val fileSystem: okio.FileSystem

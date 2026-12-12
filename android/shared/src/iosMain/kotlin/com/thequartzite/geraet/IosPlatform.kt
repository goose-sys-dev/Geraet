@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.thequartzite.geraet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSDataCompressionAlgorithmZlib
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.decompressedDataUsingAlgorithm
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.SafariServices.SFSafariViewController
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.UniformTypeIdentifiers.UTTypeText
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.convert()) }
fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    if (n == 0) return ByteArray(0)
    return ByteArray(n).also { out -> out.usePinned { memcpy(it.addressOf(0), bytes, length) } }
}

private fun dir(kind: NSSearchPathDirectory): String =
    NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String

private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue()) { block() }

class IosPrefs : Prefs {
    private val d = NSUserDefaults.standardUserDefaults
    override fun str(k: String, d: String): String = this.d.stringForKey(k) ?: d
    override fun bool(k: String, d: Boolean): Boolean = if (this.d.objectForKey(k) == null) d else this.d.boolForKey(k)
    override fun int(k: String, d: Int): Int = if (this.d.objectForKey(k) == null) d else this.d.integerForKey(k).toInt()
    override fun float(k: String, d: Float): Float = if (this.d.objectForKey(k) == null) d else this.d.floatForKey(k)
    override fun long(k: String, d: Long): Long = if (this.d.objectForKey(k) == null) d else this.d.integerForKey(k)
    override fun put(k: String, v: Any?) {
        when (v) {
            null -> d.removeObjectForKey(k)
            is String -> d.setObject(v, forKey = k)
            is Boolean -> d.setBool(v, forKey = k)
            is Int -> d.setInteger(v.toLong(), forKey = k)
            is Float -> d.setFloat(v, forKey = k)
            is Double -> d.setFloat(v.toFloat(), forKey = k)
            is Long -> d.setInteger(v, forKey = k)
            else -> d.setObject(v.toString(), forKey = k)
        }
    }
}

/** The view controller on top, to present sheets from. */
fun topViewController(): UIViewController? {
    var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

/** Presents a sheet; on iPad share sheets need an anchor or they crash. */
fun present(vc: UIViewController) {
    val top = topViewController() ?: return
    vc.popoverPresentationController?.let { pop ->
        pop.sourceView = top.view
        top.view.bounds.useContents { pop.sourceRect = CGRectMake(size.width / 2, size.height / 2, 1.0, 1.0) }
        pop.permittedArrowDirections = 0u
    }
    top.presentViewController(vc, animated = true, completion = null)
}

class IosPlatform private constructor() : Platform {
    override val name = "iPadOS"
    override val prefs: Prefs = IosPrefs()
    override val cacheDir: String = dir(NSCachesDirectory)
    private val docs: String = dir(NSDocumentDirectory)
    override val galleryName = "Photos and Files → Gerät"
    override val updateAsset = "Geraet.ipa"
    override val updateHint = "On iPad, Install hands the new version to SideStore: pick SideStore in the share sheet."
    private var authPage: SFSafariViewController? = null

    override suspend fun saveImage(bytes: ByteArray, baseName: String): String? {
        val folder = "$docs/NovelAI"
        NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        val path = "$folder/$baseName.${imageExt(bytes)}"
        val data = bytes.toNSData()
        if (!data.writeToFile(path, atomically = true)) return null
        // Also add it to Photos (asks once for permission to add photos).
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            if (status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited) {
                PHPhotoLibrary.sharedPhotoLibrary().performChanges({
                    PHAssetCreationRequest.creationRequestForAsset().addResourceWithType(PHAssetResourceTypePhoto, data = data, options = null)
                }, completionHandler = null)
            }
        }
        return path
    }

    override fun share(refs: List<String>, title: String) {
        if (refs.isEmpty()) return
        onMain { present(UIActivityViewController(refs.map { NSURL.fileURLWithPath(it) }, null)) }
    }

    /** The share sheet: pick KDE Connect (if installed), AirDrop or anything else. */
    override fun sendToPc(refs: List<String>): Boolean { share(refs, "Send to PC"); return true }

    override fun openUrl(url: String) {
        val u = NSURL.URLWithString(url) ?: return
        onMain { UIApplication.sharedApplication.openURL(u, options = emptyMap<Any?, Any>(), completionHandler = null) }
    }

    /** Sign-in stays inside the app, so the app keeps listening for DeviantArt's reply. */
    override fun openAuthPage(url: String) {
        val u = NSURL.URLWithString(url) ?: return
        onMain { val vc = SFSafariViewController(uRL = u); authPage = vc; present(vc) }
    }

    override fun closeAuthPage() {
        onMain { authPage?.dismissViewControllerAnimated(true, completion = null); authPage = null }
    }

    override val modelsDir: String = "$docs/NovelAI/3D"
    override val modelsName = "Files → Gerät → NovelAI → 3D"

    override fun shareFiles(paths: List<String>, toPc: Boolean): Boolean { share(paths, "Share model"); return true }

    override suspend fun saveCopy(path: String, name: String): String? {
        onMain {
            val tmp = NSTemporaryDirectory() + name
            NSFileManager.defaultManager.removeItemAtPath(tmp, error = null)
            NSFileManager.defaultManager.copyItemAtPath(path, toPath = tmp, error = null)
            present(UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(tmp)), asCopy = true))
        }
        return path
    }

    override fun installUpdate(path: String): String? {
        share(listOf(path), "Install update")
        return "Pick SideStore in the share sheet to install the update (your settings stay)."
    }

    companion object {
        fun install() {
            if (!platformReady) platform = IosPlatform()
        }
    }
}

// ---- pickers -----------------------------------------------------------------

private val keepAlive = mutableListOf<Any>()

/** Photos may hand over HEIC; convert anything that isn't PNG/JPEG/WebP to PNG so Skia can read it. */
private fun normalise(data: NSData): ByteArray {
    val b = data.toByteArray()
    val known = (b.size > 3 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) ||
        (b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) ||
        (b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte())
    if (known) return b
    val img = UIImage(data = data)
    return UIImagePNGRepresentation(img)?.toByteArray() ?: b
}

private fun pickImages(multiple: Boolean, done: (List<PickedFile>) -> Unit) {
    val config = PHPickerConfiguration()
    config.filter = PHPickerFilter.imagesFilter
    config.selectionLimit = if (multiple) 20 else 1
    val picker = PHPickerViewController(configuration = config)
    val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            keepAlive.remove(this)
            val results = didFinishPicking.filterIsInstance<PHPickerResult>()
            if (results.isEmpty()) return
            val out = arrayOfNulls<PickedFile>(results.size)
            var left = results.size
            results.forEachIndexed { i, r ->
                r.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
                    val file = data?.let { PickedFile(normalise(it), r.itemProvider.suggestedName ?: "image") }
                    onMain {
                        out[i] = file
                        left--
                        if (left == 0) done(out.filterNotNull())
                    }
                }
            }
        }
    }
    keepAlive += delegate
    picker.delegate = delegate
    onMain { present(picker) }
}

@Composable
actual fun rememberImagePicker(multiple: Boolean, onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    return remember(multiple) { { pickImages(multiple) { cb.value(it) } } }
}

@Composable
actual fun rememberTextOpener(onOpened: (String) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onOpened)
    return remember {
        {
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypePlainText, UTTypeText))
            val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                    keepAlive.remove(this)
                    val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
                    val scoped = url.startAccessingSecurityScopedResource()
                    val text = NSData.dataWithContentsOfURL(url)?.toByteArray()?.decodeToString()
                    if (scoped) url.stopAccessingSecurityScopedResource()
                    if (text != null) cb.value(text) else AppState.get().error("Couldn't open", "That file couldn't be read.")
                }
                override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { keepAlive.remove(this) }
            }
            keepAlive += delegate
            picker.delegate = delegate
            present(picker)
        }
    }
}

@Composable
actual fun rememberFileOpener(onOpened: (PickedFile) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onOpened)
    return remember {
        {
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData))
            val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                    keepAlive.remove(this)
                    val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
                    val scoped = url.startAccessingSecurityScopedResource()
                    val data = NSData.dataWithContentsOfURL(url)?.toByteArray()
                    if (scoped) url.stopAccessingSecurityScopedResource()
                    if (data != null) cb.value(PickedFile(data, url.lastPathComponent ?: "model.glb"))
                    else AppState.get().error("Couldn't open", "That file couldn't be read.")
                }
                override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { keepAlive.remove(this) }
            }
            keepAlive += delegate
            picker.delegate = delegate
            present(picker)
        }
    }
}

@Composable
actual fun rememberTextSaver(onSaved: () -> Unit): (String, String) -> Unit {
    val cb = rememberUpdatedState(onSaved)
    return remember {
        { name: String, text: String ->
            val path = NSTemporaryDirectory() + name
            text.encodeToByteArray().toNSData().writeToFile(path, atomically = true)
            val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
            val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                    keepAlive.remove(this); cb.value()
                }
                override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { keepAlive.remove(this) }
            }
            keepAlive += delegate
            picker.delegate = delegate
            present(picker)
        }
    }
}

// ---- small platform pieces -------------------------------------------------

actual val IO: CoroutineDispatcher = Dispatchers.IO

actual fun sha256(data: ByteArray): ByteArray {
    val out = UByteArray(CC_SHA256_DIGEST_LENGTH)
    val src = if (data.isEmpty()) byteArrayOf(0) else data
    src.usePinned { s -> out.usePinned { o -> CC_SHA256(s.addressOf(0), data.size.convert(), o.addressOf(0)) } }
    return out.asByteArray()
}

actual fun randomBytes(n: Int): ByteArray {
    val out = ByteArray(n)
    out.usePinned { SecRandomCopyBytes(kSecRandomDefault, n.convert(), it.addressOf(0)) }
    return out
}

/** A small zip reader (stored and deflated entries); Apple's "zlib" algorithm is raw DEFLATE. */
actual fun unzip(raw: ByteArray): List<Pair<String, ByteArray>> {
    fun u16(i: Int) = (raw[i].toInt() and 0xFF) or ((raw[i + 1].toInt() and 0xFF) shl 8)
    fun u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
    var e = raw.size - 22
    while (e >= 0 && u32(e) != 0x06054b50L) e--
    if (e < 0) throw ApiError("Not a zip archive.")
    val count = u16(e + 10)
    var p = u32(e + 16).toInt()
    val out = mutableListOf<Pair<String, ByteArray>>()
    for (k in 0 until count) {
        if (u32(p) != 0x02014b50L) break
        val method = u16(p + 10); val csize = u32(p + 20).toInt()
        val n = u16(p + 28); val x = u16(p + 30); val c = u16(p + 32); val lho = u32(p + 42).toInt()
        val name = raw.copyOfRange(p + 46, p + 46 + n).decodeToString()
        val start = lho + 30 + u16(lho + 26) + u16(lho + 28)
        val comp = raw.copyOfRange(start, start + csize)
        val data = when (method) {
            0 -> comp
            8 -> comp.toNSData().decompressedDataUsingAlgorithm(NSDataCompressionAlgorithmZlib, null)?.toByteArray()
                ?: throw ApiError("Couldn't unpack the image NovelAI sent.")
            else -> throw ApiError("Unsupported zip compression ($method).")
        }
        if (!name.endsWith("/")) out += name to data
        p += 46 + n + x + c
    }
    return out
}

actual val fileSystem: okio.FileSystem = okio.FileSystem.SYSTEM

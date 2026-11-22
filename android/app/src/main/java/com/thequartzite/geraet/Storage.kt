package com.thequartzite.geraet

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

object Storage {
    fun imageExt(b: ByteArray): String = when {
        b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() -> "webp"
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
        else -> "png"
    }

    private fun mime(ext: String) = when (ext) { "webp" -> "image/webp"; "jpg" -> "image/jpeg"; else -> "image/png" }

    /** Saves into Pictures/NovelAI (visible in the gallery). Returns the new item's uri. */
    fun saveImage(ctx: Context, bytes: ByteArray, baseName: String): Uri? {
        val ext = imageExt(bytes)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$baseName.$ext")
            put(MediaStore.Images.Media.MIME_TYPE, mime(ext))
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NovelAI")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null); null
        }
    }

    fun share(ctx: Context, uri: Uri, mime: String = "image/png") {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share image").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    const val KDE_CONNECT = "org.kde.kdeconnect_tp"

    /** Sends images to your PC with KDE Connect (it asks which device). Without KDE Connect,
     *  opens the normal share sheet instead. Returns true if KDE Connect was used. */
    fun sendToPc(ctx: Context, uris: List<Uri>): Boolean {
        if (uris.isEmpty()) return false
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                   else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = "image/*"
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val kde = Intent(send).setPackage(KDE_CONNECT)
        return if (kde.resolveActivity(ctx.packageManager) != null) { ctx.startActivity(kde); true }
        else { ctx.startActivity(Intent.createChooser(send, "Send to PC").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); false }
    }

    fun read(ctx: Context, uri: Uri): ByteArray =
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ApiError("Couldn't read that file.")

    fun decode(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    fun imageBitmap(bytes: ByteArray): ImageBitmap? = decode(bytes)?.asImageBitmap()

    fun pngBytes(bmp: Bitmap): ByteArray = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** Base image for img2img: RGB PNG at exactly w×h (cover-fit, centre crop), base64. */
    fun basePayload(bytes: ByteArray, w: Int, h: Int): String {
        val src = decode(bytes) ?: throw ApiError("The base image couldn't be read.")
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val sw = maxOf(w, (src.width * scale).toInt()); val sh = maxOf(h, (src.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(src, sw, sh, true)
        val cropped = Bitmap.createBitmap(scaled, (sw - w) / 2, (sh - h) / 2, w, h)
        val rgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(rgb).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(cropped, 0f, 0f, null) }
        return Base64.encodeToString(pngBytes(rgb), Base64.NO_WRAP)
    }
}

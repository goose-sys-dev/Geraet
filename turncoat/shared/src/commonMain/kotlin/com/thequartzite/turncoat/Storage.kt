package com.thequartzite.turncoat

import androidx.compose.ui.graphics.ImageBitmap

/** Saving, sharing and decoding images, on whichever platform we're running. */
object Storage {
    fun imageExt(b: ByteArray): String = com.thequartzite.turncoat.imageExt(b)

    /** Saves to the gallery (Pictures/NovelAI on Android, Photos + Files on iPad). Returns a sharable reference. */
    suspend fun saveImage(bytes: ByteArray, baseName: String): String? = platform.saveImage(bytes, baseName)
    fun share(ref: String) = platform.share(listOf(ref), "Share image")
    fun sendToPc(refs: List<String>): Boolean = platform.sendToPc(refs)

    fun imageBitmap(bytes: ByteArray): ImageBitmap? = Img.bitmap(bytes)

}

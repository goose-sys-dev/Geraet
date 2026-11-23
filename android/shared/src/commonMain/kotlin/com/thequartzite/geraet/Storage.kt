package com.thequartzite.geraet

import androidx.compose.ui.graphics.ImageBitmap

/** Saving, sharing and decoding images, on whichever platform we're running. */
object Storage {
    fun imageExt(b: ByteArray): String = com.thequartzite.geraet.imageExt(b)

    /** Saves to the gallery (Pictures/NovelAI on Android, Photos + Files on iPad). Returns a sharable reference. */
    suspend fun saveImage(bytes: ByteArray, baseName: String): String? = platform.saveImage(bytes, baseName)
    fun share(ref: String) = platform.share(listOf(ref), "Share image")
    fun sendToPc(refs: List<String>): Boolean = platform.sendToPc(refs)

    fun imageBitmap(bytes: ByteArray): ImageBitmap? = Img.bitmap(bytes)

    /** Base image for img2img: RGB PNG at exactly w×h (cover-fit, centre crop), base64. */
    fun basePayload(bytes: ByteArray, w: Int, h: Int): String = B64.encode(Img.coverPng(bytes, w, h))
}

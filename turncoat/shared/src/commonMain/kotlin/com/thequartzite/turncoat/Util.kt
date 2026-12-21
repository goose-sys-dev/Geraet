package com.thequartzite.turncoat

import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** yyyyMMdd-HHmmss in local time, for file names. */
fun stamp(): String {
    val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    fun p(n: Int) = n.toString().padStart(2, '0')
    return "${t.year}${p(t.monthNumber)}${p(t.dayOfMonth)}-${p(t.hour)}${p(t.minute)}${p(t.second)}"
}

/** Fixed decimals without String.format (not available on iOS). */
fun fmt(x: Double, decimals: Int): String {
    if (x.isNaN()) return "NaN"
    val f = 10.0.pow(decimals)
    val r = (abs(x) * f).roundToLong()
    val whole = r / f.toLong()
    val frac = (r % f.toLong()).toString().padStart(decimals, '0')
    val sign = if (x < 0 && r != 0L) "-" else ""
    return if (decimals == 0) "$sign$whole" else "$sign$whole.$frac"
}
fun fmt(x: Float, decimals: Int) = fmt(x.toDouble(), decimals)

/** 12345 → "12,345". */
fun grouped(n: Long): String {
    val s = abs(n).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (n < 0) "-$s" else s
}
fun grouped(n: Int) = grouped(n.toLong())

fun round2(d: Double): Double = (d * 100).roundToLong() / 100.0

fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

@OptIn(ExperimentalEncodingApi::class)
object B64 {
    fun encode(b: ByteArray): String = Base64.Default.encode(b)
    fun decode(s: String): ByteArray = Base64.Default.decode(s.trim())
    fun urlNoPad(b: ByteArray): String = Base64.UrlSafe.encode(b).trimEnd('=')
}

fun errText(e: Throwable): String = if (e is ApiError) e.message ?: "" else "${e::class.simpleName}: ${e.message}"

fun imageExt(b: ByteArray): String = when {
    b.size > 12 && b[0] == 'R'.code.toByte() && b[8] == 'W'.code.toByte() -> "webp"
    b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
    else -> "png"
}
fun imageMime(b: ByteArray): String = when (imageExt(b)) { "webp" -> "image/webp"; "jpg" -> "image/jpeg"; else -> "image/png" }
fun sha256Hex(data: ByteArray): String = hex(sha256(data))

/** "#rrggbb" / "rrggbb" / "#aarrggbb" → ARGB int (opaque). */
fun parseHexColor(s: String): Int? {
    val h = s.trim().removePrefix("#")
    val v = h.toLongOrNull(16) ?: return null
    return when (h.length) { 6 -> (0xFF000000 or v).toInt(); 8 -> (v or 0xFF000000).toInt(); else -> null }
}

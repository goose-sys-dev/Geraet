package com.thequartzite.geraet

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A user-facing error: the message is shown as-is. */
class ApiError(message: String) : Exception(message)

val JSON = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

/** A finished response: status, content type and body. */
class Resp(val code: Int, val contentType: String, val location: String?, val bytes: ByteArray) {
    val text: String get() = bytes.decodeToString()
    fun json(): JsonElement = try { JSON.parseToJsonElement(text) } catch (e: Exception) {
        throw ApiError("Unexpected (non-JSON) response.")
    }
}

object Http {
    private fun HttpClient.setup() = config {
        install(HttpTimeout) { connectTimeoutMillis = 20_000; socketTimeoutMillis = 300_000; requestTimeoutMillis = 60 * 60_000 }
        install(WebSockets)
        expectSuccess = false
    }
    val client: HttpClient by lazy { HttpClient().setup() }
    /** For downloads that redirect to another host: we follow by hand so the token isn't sent along. */
    val noRedirect: HttpClient by lazy { HttpClient().setup().config { followRedirects = false } }

    fun userAgent() = "Geraet/$APP_VERSION (${platform.name})"

    private fun HttpRequestBuilder.prep(method: HttpMethod, token: String?, accept: String, body: Any?,
                                        headers: Map<String, String>) {
        this.method = method
        header("User-Agent", userAgent())
        header("Accept", accept)
        if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
        headers.forEach { (k, v) -> header(k, v) }
        when (body) {
            null -> {}
            is JsonElement -> { contentType(ContentType.Application.Json); setBody(body.toString()) }
            is OutgoingContent -> setBody(body)
            is String -> { contentType(ContentType.Application.Json); setBody(body) }
            else -> error("unsupported body")
        }
    }

    private fun wrap(e: Throwable): Throwable = when (e) {
        is CancellationException, is ApiError -> e
        else -> if (e::class.simpleName == "OutOfMemoryError")
            ApiError("Gerät ran out of memory. Older images from this session have been cleared from memory — try again. (They're still in Pictures/NovelAI if saving is on.)")
        else ApiError("Network error: ${e.message ?: e::class.simpleName}")
    }

    /** Sends a request and reads the whole body. Non-2xx becomes an ApiError via [friendly] unless [raw]. */
    suspend fun call(method: HttpMethod, url: String, token: String? = null, accept: String = "application/json",
                     body: Any? = null, headers: Map<String, String> = emptyMap(),
                     friendly: (Int, String) -> String = ::novelAiError, raw: Boolean = false,
                     client: HttpClient = this.client): Resp {
        val r = try {
            client.prepareRequest(url) { prep(method, token, accept, body, headers) }.execute { resp ->
                Resp(resp.status.value, resp.headers["Content-Type"] ?: "", resp.headers["Location"], resp.readRawBytes())
            }
        } catch (e: Throwable) { throw wrap(e) }
        if (!raw && r.code !in 200..299) throw ApiError(friendly(r.code, r.text))
        return r
    }

    /** Streams a response: [block] gets it while the connection is open. */
    suspend fun <T> stream(method: HttpMethod, url: String, token: String?, accept: String, body: Any?,
                           friendly: (Int, String) -> String = ::novelAiError,
                           block: suspend (HttpResponse) -> T): T = try {
        client.prepareRequest(url) { prep(method, token, accept, body, emptyMap()) }.execute { resp ->
            if (!resp.status.isSuccess()) throw ApiError(friendly(resp.status.value, resp.readRawBytes().decodeToString()))
            block(resp)
        }
    } catch (e: Throwable) { throw wrap(e) }

    suspend fun getJson(url: String, token: String? = null): JsonElement = call(HttpMethod.Get, url, token).json()

    suspend fun postJson(url: String, token: String?, body: JsonElement, accept: String = "application/json"): Resp =
        call(HttpMethod.Post, url, token, accept, body)
}

fun HttpResponse.ctype(): String = headers["Content-Type"] ?: ""
suspend fun HttpResponse.channel(): ByteReadChannel = bodyAsChannel()
suspend fun ByteReadChannel.line(): String? = readUTF8Line()

fun messageFromBody(body: String): String {
    return try {
        val o = JSON.parseToJsonElement(body).jsonObject
        val err = o["error"]
        when {
            o["message"] is JsonPrimitive -> o["message"]!!.jsonPrimitive.contentOrNull ?: ""
            err is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull ?: ""
            err is JsonPrimitive -> (o["error_description"]?.jsonPrimitive?.contentOrNull ?: err.contentOrNull ?: "")
            o["detail"] is JsonPrimitive -> o["detail"]!!.jsonPrimitive.contentOrNull ?: ""
            else -> ""
        }
    } catch (_: Exception) {
        body.take(300).trim()
    }
}

fun novelAiError(code: Int, body: String): String {
    val msg = messageFromBody(body)
    val hint = when (code) {
        401 -> "Your API token was rejected. Open Settings and paste a fresh persistent API token."
        402 -> "NovelAI says this needs an active subscription or more Anlas."
        403 -> "Access denied for this request (subscription tier or Anlas)."
        429 -> "NovelAI is rate-limiting you (only one generation at a time). Wait a moment and try again."
        else -> ""
    }
    return listOf("HTTP $code", msg, hint).filter { it.isNotBlank() }.joinToString(" — ")
}

// --- small JSON helpers -------------------------------------------------------

fun JsonElement?.str(key: String): String? =
    (this as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.contentOrNull }

fun JsonElement?.obj(key: String): JsonObject? = (this as? JsonObject)?.get(key) as? JsonObject
fun JsonElement?.arr(key: String): JsonArray? = (this as? JsonObject)?.get(key) as? JsonArray
fun JsonElement?.num(key: String): Double? =
    (this as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }

suspend fun HttpResponse.readRawBytesCompat(): ByteArray = readRawBytes()

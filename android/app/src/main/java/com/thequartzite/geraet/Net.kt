package com.thequartzite.geraet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A user-facing error: the message is shown as-is. */
class ApiError(message: String) : Exception(message)

val JSON = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
val JSON_MEDIA = "application/json".toMediaType()

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    fun userAgent() = "Geraet/${BuildConfig.VERSION_NAME} (Android)"

    fun request(url: String, token: String? = null, accept: String = "application/json"): Request.Builder {
        val b = Request.Builder().url(url).header("User-Agent", userAgent()).header("Accept", accept)
        if (!token.isNullOrBlank()) b.header("Authorization", "Bearer $token")
        return b
    }

    /** Executes and returns the response; non-2xx becomes an ApiError with a friendly message. */
    fun execute(req: Request, friendly: (Int, String) -> String = ::novelAiError): Response {
        val resp = try {
            client.newCall(req).execute()
        } catch (e: IOException) {
            throw ApiError("Network error: ${e.message ?: e.javaClass.simpleName}")
        }
        if (!resp.isSuccessful) {
            val body = try { resp.body?.string() ?: "" } catch (_: IOException) { "" }
            resp.close()
            throw ApiError(friendly(resp.code, body))
        }
        return resp
    }

    fun getJson(url: String, token: String? = null): JsonElement {
        execute(request(url, token).get().build()).use { r ->
            val text = r.body?.string() ?: ""
            return try { JSON.parseToJsonElement(text) } catch (e: Exception) {
                throw ApiError("Unexpected (non-JSON) response.")
            }
        }
    }

    fun postJson(url: String, token: String?, body: JsonElement, accept: String = "application/json"): Response =
        execute(request(url, token, accept).post(body.toString().toRequestBody(JSON_MEDIA)).build())
}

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

package com.screenassistant.gemini.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ConversationTurn(
    val role: String, // "user" or "model"
    val text: String
)

/**
 * Direct OkHttp REST client for the official Google Gemini API (v1beta).
 * Passes the user's API key via the x-goog-api-key header and never logs key material.
 */
class GeminiApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    suspend fun fetchAvailableModels(apiKey: String): GeminiResult<List<GeminiModelInfo>> {
        if (apiKey.isBlank()) {
            return GeminiResult.Error("API key is not configured.")
        }
        val request = Request.Builder()
            .url("$BASE_URL/models?pageSize=100")
            .header(API_KEY_HEADER, apiKey)
            .get()
            .build()

        return executeRequest(request) { body, httpCode ->
            if (httpCode in 200..299) {
                GeminiResponseHandler.parseModelsListResponse(body)
            } else {
                val parsedErr = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                GeminiResult.Error(
                    GeminiResponseHandler.sanitizeErrorMessage(parsedErr, httpCode),
                    httpCode
                )
            }
        }
    }

    suspend fun generateMultimodalResponse(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        history: List<ConversationTurn>,
        userPrompt: String,
        screenJpegBytes: ByteArray?
    ): GeminiResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext GeminiResult.Error("Gemini API key is missing. Configure it in Settings.")
        }

        val payload = JSONObject().apply {
            if (systemInstruction.isNotBlank()) {
                put(
                    "system_instruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
            }

            val contents = JSONArray()
            history.takeLast(12).forEach { turn ->
                val mappedRole = if (turn.role == "assistant" || turn.role == "model") "model" else "user"
                contents.put(
                    JSONObject().apply {
                        put("role", mappedRole)
                        put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                    }
                )
            }

            val currentParts = JSONArray()
            if (screenJpegBytes != null && screenJpegBytes.isNotEmpty()) {
                val base64Image = Base64.encodeToString(screenJpegBytes, Base64.NO_WRAP)
                currentParts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", base64Image)
                    )
                )
            }
            currentParts.put(JSONObject().put("text", userPrompt))

            contents.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", currentParts)
            )

            put("contents", contents)
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.6)
                    .put("maxOutputTokens", 1024)
            )
        }

        val cleanModel = modelId.removePrefix("models/")
        val request = Request.Builder()
            .url("$BASE_URL/models/$cleanModel:generateContent")
            .header(API_KEY_HEADER, apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        executeRequest(request) { body, httpCode ->
            if (httpCode in 200..299) {
                GeminiResponseHandler.parseGenerateContentResponse(body)
            } else {
                val parsedErr = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                GeminiResult.Error(
                    GeminiResponseHandler.sanitizeErrorMessage(parsedErr, httpCode),
                    httpCode
                )
            }
        }
    }

    private suspend fun <T> executeRequest(
        request: Request,
        parser: (String, Int) -> GeminiResult<T>
    ): GeminiResult<T> = suspendCancellableCoroutine { continuation ->
        val call = httpClient.newCall(request)
        continuation.invokeOnCancellation {
            call.cancel()
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isCancelled) return
                val message = when {
                    e.message?.contains("timeout", ignoreCase = true) == true ->
                        "Request timed out. Check your internet connection and retry."
                    else -> "Network error: ${e.message ?: "Unable to reach Gemini API"}"
                }
                continuation.resume(GeminiResult.Error(message))
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isCancelled) {
                    response.close()
                    return
                }
                val code = response.code
                val bodyString = try {
                    response.body?.string().orEmpty()
                } catch (e: IOException) {
                    response.close()
                    continuation.resume(GeminiResult.Error("Failed reading response: ${e.message}"))
                    return
                }
                response.close()
                continuation.resume(parser(bodyString, code))
            }
        })
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val API_KEY_HEADER = "x-goog-api-key"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}

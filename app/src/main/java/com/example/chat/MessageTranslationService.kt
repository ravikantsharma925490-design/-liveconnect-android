package com.example.chat

import android.content.Context
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Calls server-side Gemini message translation endpoint (/api/messages/translate),
 * which handles auto-rotated GEMINI_API_KEY and GEMINI_API_KEY_1..6 on the backend.
 */
class MessageTranslationService(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    suspend fun translate(text: String, targetLanguageCode: String, targetLanguageName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("text", text)
                    .put("targetLanguage", targetLanguageCode)
                    .put("targetLanguageName", targetLanguageName)
                val req = Request.Builder()
                    .url(ApiConfig.endpoint(context, "/api/messages/translate"))
                    .post(payload.toString().toRequestBody(jsonType))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Translation service unavailable (HTTP ${resp.code}). Check remote backend Gemini keys.")
                    }
                    val body = JSONObject(resp.body?.string().orEmpty())
                    val translated = body.optString("translatedText")
                        .ifBlank { body.optString("translation") }
                    require(translated.isNotBlank()) { "Empty translation response" }
                    translated
                }
            }
        }
}

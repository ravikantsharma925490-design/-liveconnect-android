package com.example.chat

import android.content.Context
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ChatTranslationPrefs(
    val autoTranslate: Boolean = false,
    val customLangCode: String? = null
)

/**
 * Calls server-side Gemini message translation endpoint (/api/messages/translate),
 * with:
 * - Bounded LRU memory + SharedPreferences cache (max 300 entries)
 * - In-flight request deduplication so identical concurrent texts aren't translated twice
 * - Per-chat auto-translate & preferred target language persistence
 */
class MessageTranslationService(
    private val context: Context,
    tokenProvider: () -> String?
) {
    companion object {
        private const val CACHE_PREFS = "liveconnect_msg_translations_v1"
        private const val CACHE_KEY_ENTRIES = "entries_lru_json"
        private const val CHAT_PREFS = "liveconnect_chat_translate_prefs_v1"
        const val MAX_CACHE_ENTRIES = 300
    }

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    private val cachePrefs by lazy {
        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
    }
    private val chatPrefsStore by lazy {
        context.getSharedPreferences(CHAT_PREFS, Context.MODE_PRIVATE)
    }

    private val cacheLock = Any()
    private val lruCache: LinkedHashMap<String, String> by lazy { loadPersistedCacheLocked() }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Result<String>>>()

    private fun buildCacheKey(text: String, targetLanguageCode: String): String =
        "${targetLanguageCode.trim().lowercase()}::${text.trim()}"

    fun getCachedTranslation(text: String, targetLanguageCode: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val key = buildCacheKey(trimmed, targetLanguageCode)
        synchronized(cacheLock) {
            return lruCache[key]
        }
    }

    fun clearTranslationCache() {
        synchronized(cacheLock) {
            lruCache.clear()
            cachePrefs.edit().remove(CACHE_KEY_ENTRIES).apply()
        }
    }

    fun getChatPrefs(chatId: String): ChatTranslationPrefs {
        if (chatId.isBlank()) return ChatTranslationPrefs()
        val raw = chatPrefsStore.getString(chatId, null) ?: return ChatTranslationPrefs()
        return runCatching {
            val obj = JSONObject(raw)
            ChatTranslationPrefs(
                autoTranslate = obj.optBoolean("autoTranslate", false),
                customLangCode = obj.optString("customLangCode").takeIf { it.isNotBlank() }
            )
        }.getOrDefault(ChatTranslationPrefs())
    }

    fun setChatPrefs(chatId: String, autoTranslate: Boolean, customLangCode: String? = null) {
        if (chatId.isBlank()) return
        val obj = JSONObject().put("autoTranslate", autoTranslate)
        if (!customLangCode.isNullOrBlank()) {
            obj.put("customLangCode", customLangCode.trim().lowercase())
        }
        chatPrefsStore.edit().putString(chatId, obj.toString()).apply()
    }

    suspend fun translate(
        text: String,
        targetLanguageCode: String,
        targetLanguageName: String
    ): Result<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot translate empty text"))
        }
        val cleanCode = targetLanguageCode.trim().lowercase().ifEmpty { "en" }
        val key = buildCacheKey(trimmed, cleanCode)

        synchronized(cacheLock) {
            lruCache[key]?.let { cached ->
                // Touch entry for access-order LRU persistence
                return Result.success(cached)
            }
        }

        // Deduplicate concurrent identical requests cleanly
        val newDeferred = CompletableDeferred<Result<String>>()
        val existing = inFlight.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = JSONObject()
                        .put("text", trimmed)
                        .put("targetLanguage", cleanCode)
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
            result.onSuccess { translated ->
                putCachedTranslation(key, translated)
            }
            newDeferred.complete(result)
            result
        } catch (t: Throwable) {
            val failure = Result.failure<String>(t)
            newDeferred.complete(failure)
            failure
        } finally {
            inFlight.remove(key, newDeferred)
        }
    }

    private fun putCachedTranslation(key: String, translated: String) {
        synchronized(cacheLock) {
            lruCache[key] = translated
            while (lruCache.size > MAX_CACHE_ENTRIES) {
                val eldestKey = lruCache.keys.firstOrNull() ?: break
                lruCache.remove(eldestKey)
            }
            persistCacheLocked()
        }
    }

    private fun loadPersistedCacheLocked(): LinkedHashMap<String, String> {
        val map = object : LinkedHashMap<String, String>(64, 0.75f, true) {}
        val raw = cachePrefs.getString(CACHE_KEY_ENTRIES, null) ?: return map
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val k = item.optString("k")
                val v = item.optString("v")
                if (k.isNotBlank() && v.isNotBlank()) {
                    map[k] = v
                }
            }
            while (map.size > MAX_CACHE_ENTRIES) {
                val eldestKey = map.keys.firstOrNull() ?: break
                map.remove(eldestKey)
            }
        }
        return map
    }

    private fun persistCacheLocked() {
        val arr = JSONArray()
        for ((k, v) in lruCache) {
            arr.put(JSONObject().put("k", k).put("v", v))
        }
        cachePrefs.edit().putString(CACHE_KEY_ENTRIES, arr.toString()).apply()
    }
}

package com.example.chat

import android.content.Context
import com.example.config.ApiConfig
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.data.model.BannedWordItem
import com.example.security.CryptoUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Checks outgoing message/profile text against cached banned word rules (45s TTL)
 * synced from `/api/app/config`, Firestore `banned_words`, and SQLite, plus falls
 * back to `POST /api/moderation/check-text` (5s timeout). Also records telemetry events.
 */
class BannedWordsCheck(
    private val context: Context,
    private val tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()
    private val telemetryScope = CoroutineScope(Dispatchers.IO)

    data class CachedRule(
        val id: String,
        val word: String,
        val wordLower: String,
        val matchMode: String, // substring | exact
        val action: String // block | flag
    )

    sealed class CheckResult {
        data object Allowed : CheckResult()
        data class Blocked(val word: String) : CheckResult()
        data class Flagged(val word: String) : CheckResult()
    }

    data class ValidationResult(
        val blocked: Boolean = false,
        val flagged: Boolean = false,
        val matchedWords: List<String> = emptyList(),
        val errorMessage: String? = null
    ) {
        val isAllowed: Boolean get() = !blocked
    }

    companion object {
        private const val CACHE_TTL_MS = 45_000L
        private val MEDIA_PREFIXES = listOf("[IMAGE:", "[VOICE:", "[STICKER:", "[CALL_LOG:")

        @Volatile
        private var cachedRules: List<CachedRule> = emptyList()

        @Volatile
        private var cacheFetchedAtMs: Long = 0L

        fun invalidateCache() {
            cacheFetchedAtMs = 0L
        }

        fun updateCacheFromItems(items: List<BannedWordItem>) {
            cachedRules = items.map {
                CachedRule(
                    id = it.id,
                    word = it.word,
                    wordLower = it.word.trim().lowercase(),
                    matchMode = it.matchMode.ifBlank { "substring" },
                    action = it.action.ifBlank { "block" }
                )
            }
            cacheFetchedAtMs = System.currentTimeMillis()
        }

        fun isMediaMarker(text: String): Boolean {
            val trimmed = text.trimStart()
            return MEDIA_PREFIXES.any { trimmed.startsWith(it, ignoreCase = true) }
        }
    }

    fun inspect(text: String): CheckResult {
        if (isMediaMarker(text)) return CheckResult.Allowed
        val clean = text.trim().lowercase()
        if (clean.isEmpty()) return CheckResult.Allowed
        val rules = ensureLocalRulesLoaded()
        return matchAgainstRules(clean, rules)
    }

    suspend fun validateTextAgainstBannedWords(text: String): ValidationResult =
        withContext(Dispatchers.IO) {
            val raw = text.trim()
            if (raw.isEmpty() || isMediaMarker(raw)) {
                return@withContext ValidationResult()
            }

            // Refresh cache if stale (> 45s) from /api/app/config, falling back to SQLite
            val nowMs = System.currentTimeMillis()
            if (nowMs - cacheFetchedAtMs > CACHE_TTL_MS || cachedRules.isEmpty()) {
                refreshCacheBestEffort()
            }

            val rules = ensureLocalRulesLoaded()
            val cleanLower = raw.lowercase()
            val matchedBlocked = mutableListOf<String>()
            val matchedFlagged = mutableListOf<String>()

            for (rule in rules) {
                if (rule.wordLower.isBlank()) continue
                val matched = if (rule.matchMode == "exact") {
                    Regex("\\b${Regex.escape(rule.wordLower)}\\b").containsMatchIn(cleanLower)
                } else {
                    cleanLower.contains(rule.wordLower)
                }
                if (matched) {
                    if (rule.action == "flag") matchedFlagged.add(rule.word)
                    else matchedBlocked.add(rule.word)
                }
            }

            if (matchedBlocked.isNotEmpty() || matchedFlagged.isNotEmpty()) {
                val allMatched = (matchedBlocked + matchedFlagged).distinct()
                val blocked = matchedBlocked.isNotEmpty()
                return@withContext ValidationResult(
                    blocked = blocked,
                    flagged = matchedFlagged.isNotEmpty(),
                    matchedWords = allMatched,
                    errorMessage = if (blocked) {
                        "Message contains restricted word \"${matchedBlocked.first()}\"."
                    } else null
                )
            }

            // Fallback server-side check with 5s timeout if backend is reachable
            val remote = checkTextRemote(raw)
            if (remote != null) {
                return@withContext remote
            }

            ValidationResult()
        }

    fun reportTelemetry(
        eventType: String, // dm_sent | family_msg_sent | call_created
        refId: String? = null,
        userId: String? = null
    ) {
        telemetryScope.launch {
            runCatching {
                val db = dbHelper.writableDatabase
                val id = CryptoUtils.generateId("evt")
                val now = Instant.now().toString()
                val familyId = if (eventType == "family_msg_sent") refId.orEmpty() else ""
                val callType = if (eventType == "call_created") refId.orEmpty() else ""
                db.execSQL(
                    """INSERT INTO activity_events (id, event_type, user_id, family_id, call_type, created_at)
                       VALUES (?, ?, ?, ?, ?, ?)""",
                    arrayOf(id, eventType, userId.orEmpty(), familyId, callType, now)
                )
            }
            runCatching {
                val payload = JSONObject()
                    .put("eventType", eventType)
                    .apply { if (!refId.isNullOrBlank()) put("refId", refId) }
                val builder = Request.Builder()
                    .url(ApiConfig.endpoint(context, "/api/app/telemetry"))
                    .post(payload.toString().toRequestBody(jsonType))
                tokenProvider()?.takeIf { it.isNotBlank() }?.let { tok ->
                    builder.header("Authorization", "Bearer $tok")
                }
                httpClient.newCall(builder.build()).execute().close()
            }
        }
    }

    private fun refreshCacheBestEffort() {
        val loadedFromApi = runCatching {
            val builder = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/app/config"))
                .get()
            tokenProvider()?.takeIf { it.isNotBlank() }?.let { tok ->
                builder.header("Authorization", "Bearer $tok")
            }
            httpClient.newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val json = JSONObject(res.body?.string().orEmpty())
                val arr = json.optJSONArray("bannedWords") ?: return@use null
                parseAndPersistBannedWords(arr)
            }
        }.getOrNull()

        if (loadedFromApi != null) {
            cachedRules = loadedFromApi
            cacheFetchedAtMs = System.currentTimeMillis()
            return
        }

        cachedRules = readSqliteRules()
        cacheFetchedAtMs = System.currentTimeMillis()
    }

    private fun parseAndPersistBannedWords(arr: JSONArray): List<CachedRule> {
        val now = Instant.now().toString()
        val parsed = ArrayList<CachedRule>()
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val word = obj.optString("word").trim()
                if (word.isEmpty()) continue
                val id = obj.optString("id").ifBlank { CryptoUtils.generateId("bw") }
                val mode = obj.optString("matchMode").ifBlank { obj.optString("match_mode").ifBlank { "substring" } }
                val action = obj.optString("action").ifBlank { "block" }
                val lower = word.lowercase()
                parsed.add(CachedRule(id, word, lower, mode, action))
                db.execSQL(
                    """INSERT OR REPLACE INTO banned_words
                       (id, word, word_lower, match_mode, action, created_by, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, 'system', ?, ?)""",
                    arrayOf(id, word, lower, mode, action, obj.optString("createdAt").ifBlank { now }, now)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return parsed
    }

    private fun checkTextRemote(text: String): ValidationResult? = runCatching {
        val payload = JSONObject().put("text", text)
        val builder = Request.Builder()
            .url(ApiConfig.endpoint(context, "/api/moderation/check-text"))
            .post(payload.toString().toRequestBody(jsonType))
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { tok ->
            builder.header("Authorization", "Bearer $tok")
        }
        httpClient.newCall(builder.build()).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = JSONObject(res.body?.string().orEmpty())
            val blocked = body.optBoolean("blocked", false)
            val flagged = body.optBoolean("flagged", false)
            val matchedArr = body.optJSONArray("matchedWords")
            val words = if (matchedArr != null) {
                List(matchedArr.length()) { idx -> matchedArr.optString(idx) }.filter { it.isNotBlank() }
            } else emptyList()
            val errMsg = body.optString("errorMessage").takeIf { it.isNotBlank() }
                ?: if (blocked && words.isNotEmpty()) "Message contains restricted word \"${words.first()}\"." else null
            ValidationResult(blocked = blocked, flagged = flagged, matchedWords = words, errorMessage = errMsg)
        }
    }.getOrNull()

    private fun ensureLocalRulesLoaded(): List<CachedRule> {
        val nowMs = System.currentTimeMillis()
        if (cachedRules.isNotEmpty() && nowMs - cacheFetchedAtMs <= CACHE_TTL_MS) {
            return cachedRules
        }
        val sqlite = readSqliteRules()
        cachedRules = sqlite
        cacheFetchedAtMs = nowMs
        return sqlite
    }

    private fun readSqliteRules(): List<CachedRule> = runCatching {
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, word, word_lower, match_mode, action FROM banned_words",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val word = c.getString(1).orEmpty()
                    val wordLower = c.getString(2).orEmpty().ifBlank { word.lowercase() }
                    if (wordLower.isBlank()) continue
                    add(
                        CachedRule(
                            id = c.getString(0),
                            word = word,
                            wordLower = wordLower,
                            matchMode = c.getString(3) ?: "substring",
                            action = c.getString(4) ?: "block"
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun matchAgainstRules(cleanLower: String, rules: List<CachedRule>): CheckResult {
        var firstFlagged: String? = null
        for (rule in rules) {
            if (rule.wordLower.isBlank()) continue
            val matched = if (rule.matchMode == "exact") {
                Regex("\\b${Regex.escape(rule.wordLower)}\\b").containsMatchIn(cleanLower)
            } else {
                cleanLower.contains(rule.wordLower)
            }
            if (matched) {
                if (rule.action == "flag") {
                    if (firstFlagged == null) firstFlagged = rule.word
                } else {
                    return CheckResult.Blocked(rule.word)
                }
            }
        }
        return firstFlagged?.let { CheckResult.Flagged(it) } ?: CheckResult.Allowed
    }
}

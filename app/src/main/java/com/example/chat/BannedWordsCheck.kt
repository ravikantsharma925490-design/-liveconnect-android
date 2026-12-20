package com.example.chat

import android.content.Context
import com.example.data.local.LiveConnectDatabaseHelper

/**
 * Checks outgoing message text against the `banned_words` SQLite table.
 * Management UI for banned words is added in Part 7.
 */
class BannedWordsCheck(context: Context) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)

    sealed class CheckResult {
        data object Allowed : CheckResult()
        data class Blocked(val word: String) : CheckResult()
        data class Flagged(val word: String) : CheckResult()
    }

    fun inspect(text: String): CheckResult {
        val clean = text.trim().lowercase()
        if (clean.isEmpty()) return CheckResult.Allowed
        return runCatching {
            val db = dbHelper.readableDatabase
            db.rawQuery(
                "SELECT word, word_lower, match_mode, action FROM banned_words",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val word = c.getString(0).orEmpty()
                    val wordLower = c.getString(1).orEmpty()
                    val mode = c.getString(2) ?: "substring"
                    val action = c.getString(3) ?: "block"
                    if (wordLower.isBlank()) continue
                    val matched = if (mode == "exact") {
                        Regex("\\b${Regex.escape(wordLower)}\\b").containsMatchIn(clean)
                    } else {
                        clean.contains(wordLower)
                    }
                    if (matched) {
                        return@use if (action == "flag") {
                            CheckResult.Flagged(word)
                        } else {
                            CheckResult.Blocked(word)
                        }
                    }
                }
                CheckResult.Allowed
            }
        }.getOrDefault(CheckResult.Allowed)
    }
}

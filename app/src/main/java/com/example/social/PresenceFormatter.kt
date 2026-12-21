package com.example.social

import java.time.Duration
import java.time.Instant

/**
 * Pure client-side online presence & stale-heartbeat evaluator.
 * Evaluates raw (isOnline, lastSeen) against current clock time without writing inside snapshot listeners.
 */
object PresenceFormatter {
    const val HEARTBEAT_INTERVAL_MS = 25_000L
    const val EVALUATION_TICK_MS = 10_000L
    const val STALE_HEARTBEAT_MS = 90_000L

    fun isEffectivelyOnline(
        isOnline: Boolean,
        lastSeenIso: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isOnline) return false
        if (lastSeenIso.isNullOrBlank()) return false
        val lastMs = runCatching { Instant.parse(lastSeenIso).toEpochMilli() }.getOrNull() ?: return false
        return (nowMs - lastMs) <= STALE_HEARTBEAT_MS
    }

    fun formatLastSeen(
        isOnline: Boolean,
        lastSeenIso: String?,
        nowMs: Long = System.currentTimeMillis(),
        onlineLabel: String = "Online"
    ): String {
        if (isEffectivelyOnline(isOnline, lastSeenIso, nowMs)) return onlineLabel
        if (lastSeenIso.isNullOrBlank()) return "Offline"
        return runCatching {
            val then = Instant.parse(lastSeenIso)
            val now = Instant.ofEpochMilli(nowMs)
            val dur = Duration.between(then, now)
            val mins = dur.toMinutes().coerceAtLeast(0)
            val hours = dur.toHours().coerceAtLeast(0)
            val days = dur.toDays().coerceAtLeast(0)
            when {
                mins < 1 -> "Last seen just now"
                mins < 60 -> "Last seen ${mins}m ago"
                hours < 24 -> "Last seen ${hours}h ago"
                days < 7 -> "Last seen ${days}d ago"
                else -> "Last seen ${lastSeenIso.take(10)}"
            }
        }.getOrDefault("Offline")
    }
}

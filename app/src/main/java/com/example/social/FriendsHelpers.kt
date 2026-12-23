package com.example.social

import com.example.data.model.SocialUserCard
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * LiveConnect Find Friends ranking algorithm (mirrors /api/friends/suggestions):
 * 1. Excludes self, already-followed, blocked (both ways), find_friends_enabled = false, dismissed.
 * 2. Newly created accounts (<= 48 hours) appear at the VERY TOP with "Recently joined" label.
 * 3. Friends-of-friends / mutual followers rank high.
 * 4. Location boost (same country / region / city) ranks higher when useMyLocation is enabled.
 * 5. About 70% opposite gender, 30% mixed (preserving newly joined at top).
 * 6. No daily exposure caps and no request limits.
 */
object FriendsHelpers {
    private const val RECENTLY_JOINED_MILLIS = 48L * 60L * 60L * 1000L // 2 days

    data class ViewerContext(
        val userId: String,
        val gender: String?,
        val country: String?,
        val region: String?,
        val city: String?,
        val useMyLocation: Boolean,
        val findFriendsEnabled: Boolean
    )

    fun parseEpochMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
            .recoverCatching {
                OffsetDateTime.parse(iso, DateTimeFormatter.ISO_DATE_TIME).toInstant().toEpochMilli()
            }
            .getOrDefault(0L)
    }

    fun isRecentlyJoined(createdAtIso: String?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val created = parseEpochMillis(createdAtIso)
        if (created <= 0L) return false
        val ageMs = nowMillis - created
        return ageMs in 0..RECENTLY_JOINED_MILLIS
    }

    private fun normalizedGender(g: String?): String {
        val v = g?.trim()?.lowercase().orEmpty()
        return when {
            v == "male" || v == "man" || v == "m" -> "male"
            v == "female" || v == "woman" || v == "f" -> "female"
            else -> "other"
        }
    }

    private fun oppositeGenderOf(viewerGender: String?): String? = when (normalizedGender(viewerGender)) {
        "male" -> "female"
        "female" -> "male"
        else -> null
    }

    fun rankSuggestions(
        viewer: ViewerContext,
        candidates: List<SocialUserCard>,
        followingIds: Set<String>,
        blockedIdsEitherWay: Set<String>,
        dismissedIds: Set<String>,
        mutualConnectionCounts: Map<String, Int>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<SocialUserCard> {
        if (!viewer.findFriendsEnabled) return emptyList()

        val eligible = candidates.filter { c ->
            c.id != viewer.userId &&
                c.findFriendsEnabled &&
                c.id !in followingIds &&
                c.id !in blockedIdsEitherWay &&
                c.id !in dismissedIds
        }.map { c ->
            val recent = isRecentlyJoined(c.createdAt, nowMillis)
            val mutual = mutualConnectionCounts[c.id] ?: 0
            val locBoost = viewer.useMyLocation && !viewer.country.isNullOrBlank() &&
                c.country.equals(viewer.country, ignoreCase = true)
            c.copy(
                isRecentlyJoined = recent,
                mutualConnectionsCount = mutual,
                sameLocationBoost = locBoost
            )
        }

        if (eligible.isEmpty()) return emptyList()

        fun score(card: SocialUserCard): Int {
            var s = 0
            if (card.isRecentlyJoined) s += 10_000
            s += (card.mutualConnectionsCount * 120).coerceAtMost(2400)
            if (viewer.useMyLocation) {
                if (!viewer.city.isNullOrBlank() && card.city.equals(viewer.city, ignoreCase = true)) {
                    s += 300
                }
                if (!viewer.region.isNullOrBlank() && card.region.equals(viewer.region, ignoreCase = true)) {
                    s += 180
                }
                if (!viewer.country.isNullOrBlank() && card.country.equals(viewer.country, ignoreCase = true)) {
                    s += 100
                }
            }
            if (card.isVerified) s += 40
            if (card.isOnline) s += 30
            return s
        }

        // Split newly joined (always at very top!) vs rest
        val newlyJoined = eligible
            .filter { it.isRecentlyJoined }
            .sortedWith(compareByDescending<SocialUserCard> { parseEpochMillis(it.createdAt) }.thenByDescending { score(it) })

        val regular = eligible.filterNot { it.isRecentlyJoined }
        val targetGender = oppositeGenderOf(viewer.gender)

        if (targetGender == null || regular.isEmpty()) {
            return newlyJoined + regular.sortedByDescending { score(it) }
        }

        val oppositePool = regular.filter { normalizedGender(it.gender) == targetGender }
            .sortedByDescending { score(it) }
            .toMutableList()
        val mixedPool = regular.filter { normalizedGender(it.gender) != targetGender }
            .sortedByDescending { score(it) }
            .toMutableList()

        // Interleave strictly ~70% opposite gender / ~30% mixed (pattern of 10: 7 opposite, 3 mixed)
        val pattern = booleanArrayOf(true, true, true, false, true, true, false, true, true, false)
        val interleaved = ArrayList<SocialUserCard>(regular.size)
        var step = 0
        while (oppositePool.isNotEmpty() || mixedPool.isNotEmpty()) {
            val pickOpposite = pattern[step % pattern.size]
            val next = if (pickOpposite) {
                if (oppositePool.isNotEmpty()) oppositePool.removeAt(0) else mixedPool.removeAt(0)
            } else {
                if (mixedPool.isNotEmpty()) mixedPool.removeAt(0) else oppositePool.removeAt(0)
            }
            interleaved.add(next)
            step++
        }

        return newlyJoined + interleaved
    }

    /**
     * Normalize a raw phone string to digits-only E.164 candidate for deterministic HMAC matching.
     * Strips leading trunk zeros (and 00 international prefix) and avoids double-prepending default dial code.
     * Raw phone numbers are NEVER returned or shown in the UI.
     */
    fun normalizePhoneDigits(raw: String, defaultCountryDial: String = ""): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 7) return ""

        val e164Digits = when {
            hasPlus -> digits
            digits.startsWith("00") && digits.drop(2).length in 7..15 -> digits.drop(2)
            else -> {
                val national = digits.dropWhile { it == '0' }
                if (national.length < 7) return ""
                val dial = defaultCountryDial.filter { it.isDigit() }
                if (dial.isNotEmpty() && (national.length <= 10 || !national.startsWith(dial))) {
                    "$dial$national"
                } else {
                    national
                }
            }
        }
        return if (e164Digits.length in 7..15) "+$e164Digits" else ""
    }
}

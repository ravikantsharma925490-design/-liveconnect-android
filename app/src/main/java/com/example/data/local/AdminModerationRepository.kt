package com.example.data.local

import android.content.Context
import com.example.data.model.AccountModerationStatus
import com.example.data.model.AdminAppealItem
import com.example.data.model.AdminBanRecord
import com.example.data.model.AdminConstants
import com.example.data.model.AdminDashboardStats
import com.example.data.model.AdminFamilyItem
import com.example.data.model.AdminReportItem
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleItem
import com.example.data.model.AdminUserDetail
import com.example.data.model.AdminUserSummary
import com.example.data.model.AdminVerificationItem
import com.example.data.model.AdminWarningRecord
import com.example.data.model.AnnouncementItem
import com.example.data.model.AuditLogItem
import com.example.data.model.BannedIdentifierItem
import com.example.data.model.BannedWordItem
import com.example.data.model.NotificationType
import com.example.data.model.OfficialMessageItem
import com.example.data.model.SupportTicketItem
import com.example.data.model.SupportTicketReply
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.OfficialSocialHandle
import com.example.data.model.defaultOfficialSocialHandles
import com.example.data.remote.AdminApiClient
import com.example.moderation.ModerationService
import com.example.security.CryptoUtils
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * Full Part 7 repository covering Admin auth/PIN/sessions, Strike & Ban moderation,
 * Reports, Families, Appeals, Support Tickets, Verification Requests, Official Chat,
 * Announcements, Banned Words & Identifiers, Admin Roles, Audit Logs, and Settings/app_config.
 * Strictly uses ALL existing SQLite tables with ZERO schema modifications.
 */
class AdminModerationRepository(
    private val context: Context,
    private val notificationsRepo: NotificationsRepository,
    tokenProvider: () -> String? = { null }
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val api = AdminApiClient(context, tokenProvider)
    private fun nowIso(): String = Instant.now().toString()
    private fun todayPrefix(): String = LocalDate.now(ZoneOffset.UTC).toString()
    private fun isFirebaseSignedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null

    // -------------------------------------------------------------------------
    // Admin Access, Role Resolution, 6-digit PIN Lock, 15m Idle Session
    // -------------------------------------------------------------------------

    fun resolveAdminRole(userId: String): AdminRole {
        val db = dbHelper.readableDatabase
        return db.rawQuery(
            "SELECT email, email_confirmed, admin_role FROM users WHERE id = ? LIMIT 1",
            arrayOf(userId)
        ).use { c ->
            if (!c.moveToFirst()) return@use AdminRole.NONE
            val email = c.getString(0).orEmpty()
            val verified = c.getInt(1) == 1
            val storedRole = AdminRole.fromWire(c.getString(2))
            if (email.equals(AdminConstants.SUPER_ADMIN_EMAIL, ignoreCase = true) && verified) {
                AdminRole.SUPER_ADMIN
            } else {
                storedRole
            }
        }
    }

    fun hasPinConfigured(userId: String): Boolean =
        dbHelper.readableDatabase.rawQuery(
            "SELECT pin_hash FROM users WHERE id = ? LIMIT 1",
            arrayOf(userId)
        ).use { it.moveToFirst() && !it.getString(0).isNullOrBlank() }

    fun getPinLockUntil(userId: String): String? =
        dbHelper.readableDatabase.rawQuery(
            "SELECT pin_locked_until FROM users WHERE id = ? LIMIT 1",
            arrayOf(userId)
        ).use { if (it.moveToFirst()) it.getString(0)?.takeIf { s -> s.isNotBlank() } else null }

    suspend fun setAdminPin(userId: String, pin: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(Regex("^\\d{${AdminConstants.PIN_LENGTH}}$").matches(pin)) {
                "PIN must be exactly ${AdminConstants.PIN_LENGTH} digits."
            }
            val role = resolveAdminRole(userId)
            require(role == AdminRole.SUPER_ADMIN || role != AdminRole.NONE) {
                "Admin access required."
            }
            val hash = CryptoUtils.sha256Hex("lc_pin_${userId}_$pin")
            dbHelper.writableDatabase.execSQL(
                "UPDATE users SET pin_hash = ?, pin_failed_attempts = 0, pin_locked_until = NULL, updated_at = ? WHERE id = ?",
                arrayOf(hash, nowIso(), userId)
            )
            logAudit(userId, userId, "admin_pin_updated", "Admin PIN configured or updated", null)
        }
    }

    suspend fun verifyPinAndCreateAdminSession(userId: String, pin: String): Result<Pair<String, AdminRole>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val role = resolveAdminRole(userId)
                require(role != AdminRole.NONE) { "You do not have Admin Panel access." }
                val db = dbHelper.writableDatabase
                val row = db.rawQuery(
                    "SELECT pin_hash, pin_failed_attempts, pin_locked_until FROM users WHERE id = ? LIMIT 1",
                    arrayOf(userId)
                ).use {
                    if (it.moveToFirst()) Triple(it.getString(0).orEmpty(), it.getInt(1), it.getString(2).orEmpty())
                    else error("User not found")
                }
                val (pinHash, failedAttempts, lockedUntil) = row
                if (lockedUntil.isNotBlank()) {
                    val lockedInstant = runCatching { Instant.parse(lockedUntil) }.getOrNull()
                    if (lockedInstant != null && lockedInstant.isAfter(Instant.now())) {
                        val mins = ChronoUnit.MINUTES.between(Instant.now(), lockedInstant).coerceAtLeast(1)
                        error("Admin PIN locked for $mins more minute(s) after ${AdminConstants.PIN_MAX_ATTEMPTS} failed attempts.")
                    }
                }
                require(pinHash.isNotBlank()) { "No Admin PIN set yet. Create a 6-digit PIN first." }
                val candidate = CryptoUtils.sha256Hex("lc_pin_${userId}_$pin")
                if (candidate != pinHash) {
                    val nextFails = failedAttempts + 1
                    val lockIso = if (nextFails >= AdminConstants.PIN_MAX_ATTEMPTS) {
                        Instant.now().plus(AdminConstants.PIN_LOCK_DURATION_MINUTES, ChronoUnit.MINUTES).toString()
                    } else null
                    db.execSQL(
                        "UPDATE users SET pin_failed_attempts = ?, pin_locked_until = ? WHERE id = ?",
                        arrayOf<Any>(if (lockIso != null) 0 else nextFails, lockIso.orEmpty(), userId)
                    )
                    if (lockIso != null) {
                        error("Too many wrong attempts. Locked for ${AdminConstants.PIN_LOCK_DURATION_MINUTES} minutes.")
                    } else {
                        val left = (AdminConstants.PIN_MAX_ATTEMPTS - nextFails).coerceAtLeast(0)
                        error("Wrong PIN. $left attempt(s) remaining.")
                    }
                }
                val now = nowIso()
                val expires = Instant.now().plus(AdminConstants.ADMIN_IDLE_TIMEOUT_MINUTES, ChronoUnit.MINUTES).toString()
                val token = CryptoUtils.generateId("adm") + CryptoUtils.sha256Hex("${System.nanoTime()}:$userId").take(24)
                db.execSQL(
                    "UPDATE users SET pin_failed_attempts = 0, pin_locked_until = NULL, updated_at = ? WHERE id = ?",
                    arrayOf(now, userId)
                )
                db.execSQL(
                    """INSERT INTO admin_sessions (token, user_id, admin_role, created_at, last_activity_at, expires_at)
                       VALUES (?, ?, ?, ?, ?, ?)""",
                    arrayOf(token, userId, role.wire, now, now, expires)
                )
                logAudit(userId, userId, "admin_login", "Entered Admin Panel (${role.label})", null)
                token to role
            }
        }

    fun requireAndRefreshAdminSession(token: String?, requiredRoles: Set<AdminRole> = emptySet()): AdminRole? {
        if (token.isNullOrBlank()) return null
        val db = dbHelper.writableDatabase
        return db.rawQuery(
            "SELECT user_id, admin_role, expires_at FROM admin_sessions WHERE token = ? LIMIT 1",
            arrayOf(token)
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            val userId = c.getString(0)
            val role = AdminRole.fromWire(c.getString(1))
            val exp = runCatching { Instant.parse(c.getString(2)) }.getOrNull()
            if (exp == null || !exp.isAfter(Instant.now())) {
                db.execSQL("DELETE FROM admin_sessions WHERE token = ?", arrayOf(token))
                return@use null
            }
            if (requiredRoles.isNotEmpty() && role !in requiredRoles) return@use null
            val liveRole = resolveAdminRole(userId)
            if (liveRole == AdminRole.NONE) {
                db.execSQL("DELETE FROM admin_sessions WHERE token = ?", arrayOf(token))
                return@use null
            }
            val now = nowIso()
            val newExp = Instant.now().plus(AdminConstants.ADMIN_IDLE_TIMEOUT_MINUTES, ChronoUnit.MINUTES).toString()
            db.execSQL(
                "UPDATE admin_sessions SET last_activity_at = ?, expires_at = ? WHERE token = ?",
                arrayOf(now, newExp, token)
            )
            liveRole
        }
    }

    suspend fun logoutAdminSession(token: String?, adminId: String) = withContext(Dispatchers.IO) {
        if (!token.isNullOrBlank()) {
            dbHelper.writableDatabase.execSQL("DELETE FROM admin_sessions WHERE token = ?", arrayOf(token))
            logAudit(adminId, adminId, "admin_logout", "Signed out of Admin Panel", null)
        }
    }

    // -------------------------------------------------------------------------
    // Dashboard Stats
    // -------------------------------------------------------------------------

    suspend fun loadDashboardStats(adminToken: String): Result<AdminDashboardStats> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin session required." }
            val db = dbHelper.readableDatabase
            val today = todayPrefix()
            fun count(sql: String, args: Array<String>? = null): Int =
                db.rawQuery(sql, args).use { if (it.moveToFirst()) it.getInt(0) else 0 }

            val signups = ArrayList<Pair<String, Int>>()
            val activity = ArrayList<Pair<String, Int>>()
            for (d in 6 downTo 0) {
                val day = LocalDate.now(ZoneOffset.UTC).minusDays(d.toLong()).toString()
                val label = day.takeLast(5)
                signups.add(label to count("SELECT COUNT(*) FROM users WHERE created_at LIKE ?", arrayOf("$day%")))
                val msgsDay = count("SELECT COUNT(*) FROM messages WHERE created_at LIKE ?", arrayOf("$day%"))
                val famMsgsDay = count("SELECT COUNT(*) FROM family_messages WHERE created_at LIKE ?", arrayOf("$day%"))
                activity.add(label to (msgsDay + famMsgsDay))
            }

            AdminDashboardStats(
                totalUsers = count("SELECT COUNT(*) FROM users"),
                newUsersToday = count("SELECT COUNT(*) FROM users WHERE created_at LIKE ?", arrayOf("$today%")),
                onlineNow = count("SELECT COUNT(*) FROM profiles WHERE is_online = 1"),
                activeAccounts = count("SELECT COUNT(*) FROM users WHERE status = 'active'"),
                restrictedAccounts = count("SELECT COUNT(*) FROM users WHERE status = 'restricted'"),
                suspendedAccounts = count("SELECT COUNT(*) FROM users WHERE status = 'suspended'"),
                disabledAccounts = count("SELECT COUNT(*) FROM users WHERE status = 'disabled'"),
                totalMessages = count("SELECT COUNT(*) FROM messages") + count("SELECT COUNT(*) FROM family_messages"),
                callsToday = count("SELECT COUNT(*) FROM calls WHERE started_at LIKE ?", arrayOf("$today%")),
                totalFamilies = count("SELECT COUNT(*) FROM families"),
                openReports = count("SELECT COUNT(*) FROM user_reports WHERE status IN ('pending','under_review')"),
                pendingAppeals = count("SELECT COUNT(*) FROM appeals WHERE status = 'pending'"),
                pendingVerifications = count("SELECT COUNT(*) FROM verification_requests WHERE status = 'pending'"),
                openTickets = count("SELECT COUNT(*) FROM support_tickets WHERE status IN ('open','answered')"),
                signupsSeries = signups,
                activitySeries = activity
            )
        }
    }

    // -------------------------------------------------------------------------
    // Users & Moderation Strike Ladder
    // -------------------------------------------------------------------------

    suspend fun listUsers(
        adminToken: String,
        query: String = "",
        statusFilter: String = "all",
        roleFilter: String = "all",
        verifiedOnly: Boolean = false
    ): Result<List<AdminUserSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR, AdminRole.SUPPORT)) != null) {
                "Admin session expired."
            }
            val q = query.trim().lowercase()
            dbHelper.readableDatabase.rawQuery(
                """SELECT u.id, u.email, COALESCE(p.username,''), COALESCE(p.display_name, u.email),
                          COALESCE(p.country,''), u.status, u.admin_role, u.strike_count,
                          COALESCE(p.is_verified, u.is_verified), COALESCE(p.is_online, 0),
                          u.ban_reason, u.ban_until, u.scheduled_deletion_at, u.created_at
                   FROM users u
                   LEFT JOIN profiles p ON p.id = u.id
                   ORDER BY u.created_at DESC LIMIT 300""",
                null
            ).use { c ->
                val list = ArrayList<AdminUserSummary>()
                while (c.moveToNext()) {
                    val item = AdminUserSummary(
                        id = c.getString(0),
                        email = c.getString(1).orEmpty(),
                        username = c.getString(2).orEmpty(),
                        displayName = c.getString(3).orEmpty(),
                        country = c.getString(4).orEmpty(),
                        status = c.getString(5) ?: "active",
                        adminRole = c.getString(6) ?: "none",
                        strikeCount = c.getInt(7),
                        isVerified = c.getInt(8) == 1,
                        isOnline = c.getInt(9) == 1,
                        banReason = c.getString(10)?.takeIf { it.isNotBlank() },
                        banUntil = c.getString(11)?.takeIf { it.isNotBlank() },
                        scheduledDeletionAt = c.getString(12)?.takeIf { it.isNotBlank() },
                        createdAt = c.getString(13).orEmpty()
                    )
                    if (statusFilter != "all" && item.status != statusFilter) continue
                    if (roleFilter != "all" && item.adminRole != roleFilter) continue
                    if (verifiedOnly && !item.isVerified) continue
                    if (q.isNotEmpty() &&
                        !item.email.lowercase().contains(q) &&
                        !item.username.lowercase().contains(q) &&
                        !item.displayName.lowercase().contains(q) &&
                        !item.country.lowercase().contains(q)
                    ) continue
                    list.add(item)
                }
                list
            }
        }
    }

    suspend fun getUserDetail(adminToken: String, targetUserId: String): Result<AdminUserDetail> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken) != null) { "Admin session expired." }
                val user = listUsers(adminToken).getOrThrow().first { it.id == targetUserId }
                val db = dbHelper.readableDatabase
                fun count(sql: String, args: Array<String>) = db.rawQuery(sql, args).use { if (it.moveToFirst()) it.getInt(0) else 0 }

                val warnings = db.rawQuery(
                    "SELECT id, reason, rule_broken, admin_id, created_at FROM user_warnings WHERE user_id = ? ORDER BY created_at DESC LIMIT 30",
                    arrayOf(targetUserId)
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) add(AdminWarningRecord(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
                    }
                }
                val bans = db.rawQuery(
                    "SELECT id, action_type, status_applied, reason, rule_broken, strike_number, duration_days, ban_until, is_active, created_at FROM bans WHERE user_id = ? ORDER BY created_at DESC LIMIT 30",
                    arrayOf(targetUserId)
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) add(
                            AdminBanRecord(
                                c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4),
                                c.getInt(5), if (c.isNull(6)) null else c.getInt(6), c.getString(7)?.takeIf { it.isNotBlank() },
                                c.getInt(8) == 1, c.getString(9)
                            )
                        )
                    }
                }
                val devices = db.rawQuery(
                    "SELECT COALESCE(device_name, platform, 'Device'), COALESCE(city,'') FROM sessions WHERE user_id = ? ORDER BY created_at DESC LIMIT 10",
                    arrayOf(targetUserId)
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) add("${c.getString(0)} ${c.getString(1)}".trim())
                    }
                }
                val famNames = db.rawQuery(
                    """SELECT f.name FROM family_members fm INNER JOIN families f ON f.id = fm.family_id
                       WHERE fm.user_id = ? AND fm.status = 'active' LIMIT 20""",
                    arrayOf(targetUserId)
                ).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }

                AdminUserDetail(
                    user = user,
                    followersCount = count("SELECT COUNT(*) FROM follows WHERE following_id = ?", arrayOf(targetUserId)),
                    followingCount = count("SELECT COUNT(*) FROM follows WHERE follower_id = ?", arrayOf(targetUserId)),
                    familiesCount = famNames.size,
                    deviceCount = devices.size,
                    reportsAgainstCount = count("SELECT COUNT(*) FROM user_reports WHERE reported_user_id = ?", arrayOf(targetUserId)),
                    warnings = warnings,
                    bans = bans,
                    devices = devices,
                    familyNames = famNames
                )
            }
        }

    suspend fun applyModerationAction(
        adminToken: String,
        adminId: String,
        targetUserId: String,
        requestedAction: String,
        ruleKey: String,
        reason: String,
        customDurationDays: Int? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val role = requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR))
                ?: error("Moderator or Super Admin access required.")
            require(reason.trim().length >= 3) { "Please provide a clear moderation reason." }
            val db = dbHelper.writableDatabase
            val uRow = db.rawQuery(
                "SELECT u.email, COALESCE(p.display_name, u.email), u.strike_count, COALESCE(p.phone_hash,''), COALESCE(u.last_device_id,'') FROM users u LEFT JOIN profiles p ON p.id = u.id WHERE u.id = ? LIMIT 1",
                arrayOf(targetUserId)
            ).use {
                if (it.moveToFirst()) arrayOf(it.getString(0).orEmpty(), it.getString(1).orEmpty(), it.getInt(2).toString(), it.getString(3).orEmpty(), it.getString(4).orEmpty())
                else error("User not found")
            }
            val email = uRow[0]
            val displayName = uRow[1]
            val strikes = uRow[2].toInt()
            val phoneHash = uRow[3]
            val deviceId = uRow[4]

            val outcome = ModerationService.computeOutcome(requestedAction, strikes, ruleKey, customDurationDays)
            val now = nowIso()
            val banId = CryptoUtils.generateId("ban")

            // Deactivate prior active bans when restoring or applying new status
            db.execSQL("UPDATE bans SET is_active = 0 WHERE user_id = ? AND is_active = 1", arrayOf(targetUserId))
            db.execSQL(
                """INSERT INTO bans
                   (id, user_id, admin_id, action_type, status_applied, reason, rule_broken, severity,
                    strike_number, duration_days, ban_until, scheduled_deletion_at, is_active, created_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                arrayOf<Any>(
                    banId, targetUserId, adminId, outcome.actionType, outcome.statusApplied,
                    reason.trim(), ruleKey, outcome.severity, outcome.strikeNumber,
                    outcome.durationDays ?: 0, outcome.banUntil.orEmpty(),
                    outcome.scheduledDeletionAt.orEmpty(),
                    if (outcome.actionType == "restore") 0 else 1, now
                )
            )
            if (outcome.actionType == "warn") {
                db.execSQL(
                    "INSERT INTO user_warnings (id, user_id, admin_id, reason, rule_broken, acknowledged, created_at) VALUES (?, ?, ?, ?, ?, 0, ?)",
                    arrayOf(CryptoUtils.generateId("wrn"), targetUserId, adminId, reason.trim(), ruleKey, now)
                )
            }
            db.execSQL(
                """UPDATE users SET status = ?, strike_count = ?, ban_reason = ?, rule_broken = ?,
                   ban_until = ?, restricted_until = ?, scheduled_deletion_at = ?, restored_at = ?,
                   force_logout_after = CASE WHEN ? IN ('suspend','permanent_ban','ban') THEN ? ELSE force_logout_after END,
                   updated_at = ? WHERE id = ?""",
                arrayOf<Any>(
                    outcome.statusApplied,
                    outcome.strikeNumber,
                    if (outcome.actionType == "restore") "" else reason.trim(),
                    if (outcome.actionType == "restore") "" else ruleKey,
                    outcome.banUntil.orEmpty(),
                    outcome.restrictedUntil.orEmpty(),
                    outcome.scheduledDeletionAt.orEmpty(),
                    if (outcome.actionType == "restore") now else "",
                    outcome.actionType,
                    now,
                    now,
                    targetUserId
                )
            )

            // Permanent ban: store identifiers in banned_identifiers & kick sessions
            if (outcome.statusApplied == "disabled" || outcome.statusApplied == "suspended") {
                db.execSQL("DELETE FROM sessions WHERE user_id = ?", arrayOf(targetUserId))
            }
            if (outcome.statusApplied == "disabled") {
                listOf(
                    "email" to email.lowercase(),
                    "phone_hash" to phoneHash,
                    "device_id" to deviceId
                ).filter { it.second.isNotBlank() }.forEach { (type, value) ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO banned_identifiers (id, identifier_type, identifier_value, user_id, ban_id, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                        arrayOf(CryptoUtils.generateId("bid"), type, value, targetUserId, banId, now)
                    )
                }
            }
            if (outcome.actionType == "restore") {
                db.execSQL("DELETE FROM banned_identifiers WHERE user_id = ?", arrayOf(targetUserId))
            }

            // In-app notification + branded HTML email dispatch
            notificationsRepo.createNotification(
                userId = targetUserId,
                actorId = adminId,
                type = outcome.notificationType,
                title = outcome.badge,
                message = "${ModerationService.ruleLabel(ruleKey)}: ${reason.trim()}",
                referenceId = banId
            )
            val mail = ModerationService.buildModerationEmail(email, displayName, outcome, ruleKey, reason.trim())
            api.sendModerationEmail(mail.toEmail, mail.subject, mail.htmlBody, adminToken)
            api.syncModerationAction(
                targetUserId,
                JSONObject()
                    .put("action", requestedAction)
                    .put("ruleBroken", ruleKey)
                    .put("reason", reason.trim())
                    .put("durationDays", customDurationDays ?: 0),
                adminToken
            )
            logAudit(adminId, targetUserId, "moderation_${outcome.actionType}", reason.trim(), JSONObject().put("role", role.wire).put("rule", ruleKey).put("strike", outcome.strikeNumber).toString())
            "${outcome.badge} applied to $displayName"
        }
    }

    suspend fun toggleVerifyUser(adminToken: String, adminId: String, targetUserId: String, verified: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL("UPDATE users SET is_verified = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (verified) 1 else 0, now, targetUserId))
                db.execSQL("UPDATE profiles SET is_verified = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(if (verified) 1 else 0, now, targetUserId))
                logAudit(adminId, targetUserId, if (verified) "verify_badge_on" else "verify_badge_off", "Updated verified badge", null)
                Unit
            }
        }

    suspend fun resetStrikes(adminToken: String, adminId: String, targetUserId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                dbHelper.writableDatabase.execSQL("UPDATE users SET strike_count = 0, updated_at = ? WHERE id = ?", arrayOf(nowIso(), targetUserId))
                logAudit(adminId, targetUserId, "reset_strikes", "Reset user strike count to 0", null)
                Unit
            }
        }

    suspend fun forceLogoutUser(adminToken: String, adminId: String, targetUserId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                val now = nowIso()
                dbHelper.writableDatabase.execSQL("UPDATE users SET force_logout_after = ?, updated_at = ? WHERE id = ?", arrayOf(now, now, targetUserId))
                dbHelper.writableDatabase.execSQL("DELETE FROM sessions WHERE user_id = ?", arrayOf(targetUserId))
                logAudit(adminId, targetUserId, "force_logout", "Terminated all active sessions", null)
                Unit
            }
        }

    suspend fun deleteUserAccount(adminToken: String, adminId: String, targetUserId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val db = dbHelper.writableDatabase
                db.execSQL("DELETE FROM sessions WHERE user_id = ?", arrayOf(targetUserId))
                db.execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(targetUserId))
                db.execSQL("DELETE FROM users WHERE id = ?", arrayOf(targetUserId))
                logAudit(adminId, targetUserId, "delete_user", "Permanently deleted user account", null)
                Unit
            }
        }

    fun isIdentifierBanned(email: String?, phoneHash: String?, deviceId: String?): Boolean {
        val db = dbHelper.readableDatabase
        val checks = listOf(
            "email" to email?.lowercase().orEmpty(),
            "phone_hash" to phoneHash.orEmpty(),
            "device_id" to deviceId.orEmpty()
        ).filter { it.second.isNotBlank() }
        return checks.any { (type, value) ->
            db.rawQuery(
                "SELECT 1 FROM banned_identifiers WHERE identifier_type = ? AND identifier_value = ? LIMIT 1",
                arrayOf(type, value)
            ).use { it.moveToFirst() }
        }
    }

    // -------------------------------------------------------------------------
    // Reports, Families, Appeals, Verification Requests
    // -------------------------------------------------------------------------

    suspend fun listReports(adminToken: String, statusFilter: String = "all", categoryFilter: String = "all"): Result<List<AdminReportItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                dbHelper.readableDatabase.rawQuery(
                    """SELECT id, reporter_id, reported_user_id, reported_username, reported_display_name,
                              category, details, source, target_type, conversation_id, family_id, family_name,
                              reported_message_id, reported_message_content, reported_message_media_url,
                              status, admin_id, admin_note, created_at
                       FROM user_reports ORDER BY created_at DESC LIMIT 200""",
                    null
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            val r = AdminReportItem(
                                id = c.getString(0),
                                reporterId = c.getString(1),
                                reportedUserId = c.getString(2),
                                reportedUsername = c.getString(3).orEmpty(),
                                reportedDisplayName = c.getString(4).orEmpty(),
                                category = c.getString(5),
                                details = c.getString(6).orEmpty(),
                                source = c.getString(7),
                                targetType = c.getString(8),
                                conversationId = c.getString(9),
                                familyId = c.getString(10),
                                familyName = c.getString(11),
                                reportedMessageId = c.getString(12),
                                reportedMessageContent = c.getString(13),
                                reportedMessageMediaUrl = c.getString(14),
                                status = c.getString(15),
                                adminId = c.getString(16),
                                adminNote = c.getString(17),
                                createdAt = c.getString(18)
                            )
                            if (statusFilter != "all" && r.status != statusFilter) continue
                            if (categoryFilter != "all" && r.category != categoryFilter) continue
                            add(r)
                        }
                    }
                }
            }
        }

    suspend fun handleReportAction(
        adminToken: String,
        adminId: String,
        report: AdminReportItem,
        action: String, // dismiss | delete_message | warn | suspend | ban
        note: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
            val db = dbHelper.writableDatabase
            val now = nowIso()
            val newStatus = if (action == "dismiss") "dismissed" else "resolved"
            db.execSQL(
                "UPDATE user_reports SET status = ?, admin_id = ?, admin_note = ?, reviewed_at = ?, updated_at = ? WHERE id = ?",
                arrayOf(newStatus, adminId, note.trim(), now, now, report.id)
            )
            if (action == "delete_message" && !report.reportedMessageId.isNullOrBlank()) {
                if (report.familyId != null) {
                    db.execSQL("UPDATE family_messages SET is_deleted = 1, deleted_by = ?, deleted_by_role = 'admin', updated_at = ? WHERE id = ?", arrayOf(adminId, now, report.reportedMessageId))
                } else {
                    db.execSQL("DELETE FROM messages WHERE id = ?", arrayOf(report.reportedMessageId))
                }
            } else if (action in setOf("warn", "suspend", "ban")) {
                applyModerationAction(adminToken, adminId, report.reportedUserId, if (action == "ban") "permanent_ban" else action, report.category, note.ifBlank { "Action taken on report ${report.id}" })
            }
            notificationsRepo.createNotification(
                userId = report.reporterId,
                actorId = adminId,
                type = NotificationType.ANNOUNCEMENT,
                title = "Report Update",
                message = "Your report was $newStatus.${if (note.isNotBlank()) " Note: $note" else ""}",
                referenceId = report.id
            )
            logAudit(adminId, report.reportedUserId, "report_$action", note.ifBlank { "Report ${report.id} $newStatus" }, null)
            api.syncReportAction(report.id, JSONObject().put("action", action).put("note", note), adminToken)
            Unit
        }
    }

    suspend fun listAdminFamilies(adminToken: String): Result<List<AdminFamilyItem>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            val db = dbHelper.readableDatabase
            db.rawQuery(
                """SELECT id, name, owner_id, member_count, COALESCE(is_suspended,0), COALESCE(suspended_reason,''),
                          join_approval_required, only_admins_can_send, created_at
                   FROM families ORDER BY created_at DESC LIMIT 200""",
                null
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val reportsCount = db.rawQuery(
                            "SELECT COUNT(*) FROM user_reports WHERE family_id = ? OR reported_user_id = ?",
                            arrayOf(id, id)
                        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                        add(
                            AdminFamilyItem(
                                id = id,
                                name = c.getString(1),
                                ownerId = c.getString(2),
                                memberCount = c.getInt(3),
                                isSuspended = c.getInt(4) == 1,
                                suspendedReason = c.getString(5).orEmpty(),
                                reportsCount = reportsCount,
                                joinApprovalRequired = c.getInt(6) == 1,
                                onlyAdminsCanSend = c.getInt(7) == 1,
                                createdAt = c.getString(8)
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun setFamilySuspended(adminToken: String, adminId: String, familyId: String, suspend: Boolean, reason: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL(
                    "UPDATE families SET is_suspended = ?, suspended_reason = ?, suspended_at = ?, suspended_by = ?, updated_at = ? WHERE id = ?",
                    arrayOf<Any>(if (suspend) 1 else 0, if (suspend) reason.trim() else "", if (suspend) now else "", if (suspend) adminId else "", now, familyId)
                )
                // Also sync app_settings hook read by FamilyRepository
                val hook = JSONObject().put("isSuspended", suspend).put("reason", reason.trim()).toString()
                db.execSQL(
                    "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
                    arrayOf("family_suspended_$familyId", hook, adminId, now)
                )
                logAudit(adminId, familyId, if (suspend) "family_suspend" else "family_unsuspend", reason, null)
                api.syncFamilySuspend(familyId, JSONObject().put("suspend", suspend).put("reason", reason), adminToken)
                Unit
            }
        }

    suspend fun deleteFamilyAsAdmin(adminToken: String, adminId: String, familyId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val db = dbHelper.writableDatabase
                db.execSQL("DELETE FROM family_message_reads WHERE family_id = ?", arrayOf(familyId))
                db.execSQL("DELETE FROM family_messages WHERE family_id = ?", arrayOf(familyId))
                db.execSQL("DELETE FROM family_requests WHERE family_id = ?", arrayOf(familyId))
                db.execSQL("DELETE FROM family_invites WHERE family_id = ?", arrayOf(familyId))
                db.execSQL("DELETE FROM family_members WHERE family_id = ?", arrayOf(familyId))
                db.execSQL("DELETE FROM families WHERE id = ?", arrayOf(familyId))
                logAudit(adminId, familyId, "family_delete", "Deleted family from Admin Panel", null)
                Unit
            }
        }

    suspend fun listAppeals(adminToken: String): Result<List<AdminAppealItem>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
            dbHelper.readableDatabase.rawQuery(
                """SELECT a.id, a.user_id, COALESCE(p.display_name, u.email), u.email, a.ban_id,
                          COALESCE(u.ban_reason,''), COALESCE(u.rule_broken,''), a.reason,
                          a.status, a.admin_note, a.decision_due_at, a.created_at
                   FROM appeals a
                   LEFT JOIN users u ON u.id = a.user_id
                   LEFT JOIN profiles p ON p.id = a.user_id
                   ORDER BY a.created_at DESC LIMIT 200""",
                null
            ).use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        AdminAppealItem(
                            c.getString(0), c.getString(1), c.getString(2).orEmpty(), c.getString(3).orEmpty(),
                            c.getString(4), c.getString(5).orEmpty(), c.getString(6).orEmpty(), c.getString(7).orEmpty(),
                            c.getString(8), c.getString(9), c.getString(10).orEmpty(), c.getString(11).orEmpty()
                        )
                    )
                }
            }
        }
    }

    suspend fun decideAppeal(adminToken: String, adminId: String, appeal: AdminAppealItem, approve: Boolean, note: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL(
                    "UPDATE appeals SET status = ?, admin_id = ?, admin_note = ?, reviewed_at = ?, updated_at = ? WHERE id = ?",
                    arrayOf(if (approve) "approved" else "rejected", adminId, note.trim(), now, now, appeal.id)
                )
                if (approve) {
                    db.execSQL(
                        """UPDATE users SET status = 'active', strike_count = MAX(0, strike_count - 1),
                           ban_reason = '', rule_broken = '', ban_until = '', restricted_until = '',
                           scheduled_deletion_at = '', restored_at = ?, updated_at = ? WHERE id = ?""",
                        arrayOf(now, now, appeal.userId)
                    )
                    db.execSQL("UPDATE bans SET is_active = 0 WHERE user_id = ?", arrayOf(appeal.userId))
                    db.execSQL("DELETE FROM banned_identifiers WHERE user_id = ?", arrayOf(appeal.userId))
                }
                notificationsRepo.createNotification(
                    userId = appeal.userId,
                    actorId = adminId,
                    type = NotificationType.APPEAL_UPDATE,
                    title = if (approve) "Appeal Approved" else "Appeal Rejected",
                    message = if (approve) "Your account has been restored. ${note.trim()}" else "Appeal rejected. ${note.trim()}",
                    referenceId = appeal.id
                )
                val email = ModerationService.buildAppealEmail(appeal.userEmail, appeal.userDisplayName, approve, note.trim())
                api.sendModerationEmail(email.toEmail, email.subject, email.htmlBody, adminToken)
                api.syncAppealDecision(appeal.id, JSONObject().put("approve", approve).put("note", note.trim()), adminToken)
                logAudit(adminId, appeal.userId, if (approve) "appeal_approve" else "appeal_reject", note.trim(), null)
                Unit
            }
        }

    suspend fun listVerificationRequests(adminToken: String): Result<List<AdminVerificationItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                dbHelper.readableDatabase.rawQuery(
                    """SELECT v.id, v.user_id, COALESCE(p.username,''), v.full_name, v.reason, v.link, v.status, v.rejection_reason, v.created_at
                       FROM verification_requests v LEFT JOIN profiles p ON p.id = v.user_id
                       ORDER BY v.created_at DESC LIMIT 200""",
                    null
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) add(
                            AdminVerificationItem(
                                c.getString(0), c.getString(1), c.getString(2).orEmpty(), c.getString(3),
                                c.getString(4), c.getString(5), c.getString(6), c.getString(7), c.getString(8)
                            )
                        )
                    }
                }
            }
        }

    suspend fun decideVerification(adminToken: String, adminId: String, req: AdminVerificationItem, approve: Boolean, note: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                db.execSQL(
                    "UPDATE verification_requests SET status = ?, reviewed_by = ?, rejection_reason = ?, reviewed_at = ?, updated_at = ? WHERE id = ?",
                    arrayOf(if (approve) "approved" else "rejected", adminId, note.trim(), now, now, req.id)
                )
                if (approve) {
                    db.execSQL("UPDATE users SET is_verified = 1, updated_at = ? WHERE id = ?", arrayOf(now, req.userId))
                    db.execSQL("UPDATE profiles SET is_verified = 1, updated_at = ? WHERE id = ?", arrayOf(now, req.userId))
                }
                notificationsRepo.createNotification(
                    userId = req.userId,
                    actorId = adminId,
                    type = if (approve) NotificationType.VERIFICATION_APPROVED else NotificationType.VERIFICATION_REJECTED,
                    title = if (approve) "You're Verified!" else "Verification Update",
                    message = if (approve) "Your blue verified badge is now active." else "Verification rejected. ${note.trim()}",
                    referenceId = req.id
                )
                api.syncVerificationDecision(req.id, JSONObject().put("approve", approve).put("note", note.trim()), adminToken)
                logAudit(adminId, req.userId, if (approve) "verification_approve" else "verification_reject", note.trim(), null)
                Unit
            }
        }

    // -------------------------------------------------------------------------
    // Official Chat, Announcements & User-Side Moderation / Support Tickets
    // -------------------------------------------------------------------------

    suspend fun listOfficialMessagesForUser(userId: String): Pair<List<OfficialMessageItem>, Int> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val (clearedAt, lastRead) = db.rawQuery(
                "SELECT cleared_at, last_read_at FROM official_chat_user_state WHERE user_id = ?",
                arrayOf(userId)
            ).use {
                if (it.moveToFirst()) it.getString(0).orEmpty() to it.getString(1).orEmpty()
                else "" to ""
            }
            val deletedIds = db.rawQuery("SELECT message_id FROM official_chat_user_deleted WHERE user_id = ?", arrayOf(userId))
                .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
            val msgs = db.rawQuery(
                """SELECT id, text, image_url, sender_id, sender_role, is_deleted, created_at, updated_at,
                          COALESCE(sender_email, ''), COALESCE(delivered_count, 0)
                   FROM official_messages WHERE is_deleted = 0 ORDER BY created_at ASC""",
                null
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val createdAt = c.getString(6)
                        if (id in deletedIds) continue
                        if (clearedAt.isNotBlank() && createdAt.isNotBlank() && createdAt <= clearedAt) continue
                        add(
                            OfficialMessageItem(
                                id = id,
                                text = c.getString(1).orEmpty(),
                                imageUrl = c.getString(2)?.takeIf { it.isNotBlank() },
                                senderId = c.getString(3),
                                senderRole = c.getString(4),
                                isDeleted = c.getInt(5) == 1,
                                createdAt = createdAt,
                                updatedAt = c.getString(7),
                                senderEmail = c.getString(8).orEmpty(),
                                deliveredCount = c.getInt(9)
                            )
                        )
                    }
                }
            }
            val unread = if (lastRead.isBlank()) msgs.size else msgs.count { it.createdAt > lastRead }
            msgs to unread
        }

    suspend fun reconcileRemoteOfficialMessages(remote: List<OfficialMessageItem>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val remoteIds = remote.map { it.id }.toSet()
        db.beginTransaction()
        try {
            for (m in remote) {
                db.execSQL(
                    """INSERT OR REPLACE INTO official_messages
                       (id, text, image_url, sender_id, sender_email, sender_role, delivered_count, is_deleted, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    arrayOf<Any>(
                        m.id,
                        m.text,
                        m.imageUrl.orEmpty(),
                        m.senderId,
                        m.senderEmail,
                        m.senderRole,
                        m.deliveredCount,
                        if (m.isDeleted) 1 else 0,
                        m.createdAt.ifBlank { nowIso() },
                        m.updatedAt.ifBlank { m.createdAt.ifBlank { nowIso() } }
                    )
                )
            }
            if (remoteIds.isNotEmpty()) {
                val localIds = db.rawQuery("SELECT id FROM official_messages", null).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }
                for (lid in localIds) {
                    if (lid !in remoteIds && lid.startsWith("off_")) {
                        db.execSQL("DELETE FROM official_messages WHERE id = ?", arrayOf(lid))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun reconcileRemoteOfficialUserState(
        userId: String,
        clearedAt: String?,
        lastReadAt: String?
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val existing = db.rawQuery(
            "SELECT cleared_at, last_read_at FROM official_chat_user_state WHERE user_id = ?",
            arrayOf(userId)
        ).use {
            if (it.moveToFirst()) it.getString(0) to it.getString(1) else null to null
        }
        val mergedCleared = maxOfNullableIso(existing.first, clearedAt)
        val mergedRead = maxOfNullableIso(existing.second, lastReadAt)
        db.execSQL(
            "INSERT OR REPLACE INTO official_chat_user_state (user_id, cleared_at, last_read_at, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(userId, mergedCleared, mergedRead, nowIso())
        )
    }

    suspend fun reconcileRemoteOfficialDeletedIds(userId: String, deletedIds: Set<String>) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val now = nowIso()
            db.beginTransaction()
            try {
                for (mid in deletedIds) {
                    db.execSQL(
                        "INSERT OR IGNORE INTO official_chat_user_deleted (user_id, message_id, deleted_at) VALUES (?, ?, ?)",
                        arrayOf(userId, mid, now)
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    suspend fun hydrateFromAppConfigAndRest(): Pair<List<OfficialSocialHandle>, Boolean> = withContext(Dispatchers.IO) {
        // 1. REST cold-start hydration (/api/app/config & /api/official-chat) if configured
        api.fetchAppConfig()?.let { cfg ->
            cfg.optJSONArray("announcements")?.let { arr ->
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                        add(
                            AnnouncementItem(
                                id = id,
                                title = obj.optString("title").ifBlank { "Announcement" },
                                message = obj.optString("message"),
                                createdAt = obj.optString("createdAt").ifBlank { nowIso() },
                                createdBy = obj.optString("createdBy"),
                                createdByEmail = obj.optString("createdByEmail")
                            )
                        )
                    }
                }
                if (list.isNotEmpty()) reconcileRemoteAnnouncements(list)
            }
            val rawHandles = cfg.optJSONArray("socialMediaHandles")?.toString()
                ?: cfg.optJSONObject("settings")?.optJSONArray("socialMediaHandles")?.toString()
            if (!rawHandles.isNullOrBlank()) {
                saveLocalAppSetting("official_social_handles", rawHandles, "system")
            }
            if (cfg.has("officialChatModeratorsEnabled")) {
                saveLocalAppSetting(
                    "official_chat_moderators_enabled",
                    cfg.optBoolean("officialChatModeratorsEnabled").toString(),
                    "system"
                )
            }
        }
        api.fetchOfficialMessages()?.let { arr ->
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        OfficialMessageItem(
                            id = id,
                            text = obj.optString("text"),
                            imageUrl = obj.optString("imageUrl").takeIf { it.isNotBlank() },
                            senderId = obj.optString("senderId").ifBlank { "system" },
                            senderRole = obj.optString("senderRole").ifBlank { "super_admin" },
                            isDeleted = obj.optBoolean("isDeleted", false),
                            createdAt = obj.optString("createdAt").ifBlank { nowIso() },
                            updatedAt = obj.optString("updatedAt").ifBlank { nowIso() },
                            senderEmail = obj.optString("senderEmail"),
                            deliveredCount = obj.optInt("deliveredCount", 0)
                        )
                    )
                }
            }
            if (list.isNotEmpty()) reconcileRemoteOfficialMessages(list)
        }
        loadLocalOfficialConfig()
    }

    fun loadLocalOfficialConfig(): Pair<List<OfficialSocialHandle>, Boolean> {
        val db = dbHelper.readableDatabase
        val handlesRaw = db.rawQuery("SELECT value FROM app_settings WHERE key = ?", arrayOf("official_social_handles"))
            .use { if (it.moveToFirst()) it.getString(0) else null }
        val modsRaw = db.rawQuery("SELECT value FROM app_settings WHERE key = ?", arrayOf("official_chat_moderators_enabled"))
            .use { if (it.moveToFirst()) it.getString(0) else null }
        return parseOfficialSocialHandles(handlesRaw) to (modsRaw == "true")
    }

    fun saveLocalAppSetting(key: String, value: String, actorId: String) {
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf(key, value, actorId, nowIso())
        )
    }

    fun parseOfficialSocialHandles(raw: Any?): List<OfficialSocialHandle> {
        val defaults = defaultOfficialSocialHandles()
        if (raw == null) return defaults
        return runCatching {
            val parsed = when (raw) {
                is String -> {
                    val trimmed = raw.trim()
                    if (trimmed.startsWith("[")) {
                        val arr = JSONArray(trimmed)
                        buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val url = obj.optString("url").trim()
                                val handle = obj.optString("handle").trim()
                                val platform = obj.optString("platform").ifBlank { "link" }
                                val label = obj.optString("label").ifBlank { platform.replaceFirstChar { it.uppercase() } }
                                if (url.isNotBlank() || handle.isNotBlank()) {
                                    add(OfficialSocialHandle(platform, label, handle, url))
                                }
                            }
                        }
                    } else if (trimmed.startsWith("{")) {
                        val obj = JSONObject(trimmed)
                        obj.keys().asSequence().mapNotNull { key ->
                            val value = obj.optString(key).trim()
                            if (value.isBlank()) null
                            else {
                                val url = if (value.startsWith("http")) value else "https://$value"
                                OfficialSocialHandle(key, key.replaceFirstChar { it.uppercase() }, value, url)
                            }
                        }.toList()
                    } else emptyList()
                }
                is List<*> -> raw.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    val platform = map["platform"]?.toString()?.trim().orEmpty().ifBlank { "link" }
                    val label = map["label"]?.toString()?.trim().orEmpty().ifBlank { platform.replaceFirstChar { it.uppercase() } }
                    val handle = map["handle"]?.toString()?.trim().orEmpty()
                    val url = map["url"]?.toString()?.trim().orEmpty()
                    if (handle.isBlank() && url.isBlank()) null
                    else OfficialSocialHandle(platform, label, handle, url)
                }
                is Map<*, *> -> raw.entries.mapNotNull { (k, v) ->
                    val key = k?.toString()?.trim().orEmpty()
                    val value = v?.toString()?.trim().orEmpty()
                    if (key.isBlank() || value.isBlank()) null
                    else {
                        val url = if (value.startsWith("http")) value else "https://$value"
                        OfficialSocialHandle(key, key.replaceFirstChar { it.uppercase() }, value, url)
                    }
                }
                else -> emptyList()
            }
            parsed.ifEmpty { defaults }
        }.getOrDefault(defaults)
    }

    fun serializeOfficialSocialHandles(handles: List<OfficialSocialHandle>): String {
        val arr = JSONArray()
        handles.forEach { h ->
            arr.put(
                JSONObject()
                    .put("platform", h.platform)
                    .put("label", h.label)
                    .put("handle", h.handle)
                    .put("url", h.url)
            )
        }
        return arr.toString()
    }

    suspend fun updateOfficialConfig(
        adminToken: String,
        adminId: String,
        moderatorsEnabled: Boolean,
        handles: List<OfficialSocialHandle>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            val json = serializeOfficialSocialHandles(handles)
            saveLocalAppSetting("official_chat_moderators_enabled", moderatorsEnabled.toString(), adminId)
            saveLocalAppSetting("official_social_handles", json, adminId)

            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val handleMaps = handles.map { h ->
                    hashMapOf(
                        "platform" to h.platform,
                        "label" to h.label,
                        "handle" to h.handle,
                        "url" to h.url
                    )
                }
                runCatching {
                    fs.collection(FirestoreCollections.APP_CONFIG)
                        .document("settings")
                        .set(
                            hashMapOf(
                                "officialChatModeratorsEnabled" to moderatorsEnabled,
                                "socialMediaHandles" to handleMaps,
                                "updatedBy" to adminId,
                                "updatedAt" to FieldValue.serverTimestamp()
                            ),
                            SetOptions.merge()
                        ).await()
                }
            }
            api.syncAppConfig("officialChatModeratorsEnabled", moderatorsEnabled.toString(), adminToken)
            api.syncAppConfig("socialMediaHandles", json, adminToken)
            logAudit(adminId, "settings", "app_config_update", "Updated official config & social handles", null)
            Unit
        }
    }

    suspend fun markOfficialChatRead(userId: String) = withContext(Dispatchers.IO) {
        val now = nowIso()
        val existingCleared = dbHelper.readableDatabase.rawQuery(
            "SELECT cleared_at FROM official_chat_user_state WHERE user_id = ?",
            arrayOf(userId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO official_chat_user_state (user_id, cleared_at, last_read_at, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(userId, existingCleared, now, now)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_OFFICIAL_CHAT_STATE)
                    .document("state")
                    .set(
                        hashMapOf<String, Any>(
                            "userId" to userId,
                            "lastReadAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    ).await()
            }
        }
        api.syncOfficialChatRead()
    }

    suspend fun clearOfficialChatForMe(userId: String) = withContext(Dispatchers.IO) {
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO official_chat_user_state (user_id, cleared_at, last_read_at, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf(userId, now, now, now)
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_OFFICIAL_CHAT_STATE)
                    .document("state")
                    .set(
                        hashMapOf<String, Any>(
                            "userId" to userId,
                            "clearedAt" to FieldValue.serverTimestamp(),
                            "lastReadAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    ).await()
            }
        }
        api.syncOfficialChatClear()
    }

    suspend fun deleteOfficialMessageForMe(userId: String, messageId: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO official_chat_user_deleted (user_id, message_id, deleted_at) VALUES (?, ?, ?)",
            arrayOf(userId, messageId, nowIso())
        )
        val fs = FirebaseClient.getFirestore(context)
        if (fs != null && isFirebaseSignedIn()) {
            runCatching {
                fs.collection(FirestoreCollections.USERS)
                    .document(userId)
                    .collection(FirestoreCollections.USER_OFFICIAL_DELETED_MESSAGES)
                    .document(messageId)
                    .set(
                        hashMapOf(
                            "messageId" to messageId,
                            "deletedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
        }
        api.syncOfficialDeleteForMe(messageId)
    }

    suspend fun sendOfficialMessage(
        adminToken: String,
        adminId: String,
        adminRole: AdminRole,
        text: String,
        imageUrl: String?,
        adminEmail: String = ""
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                if (adminRole == AdminRole.MODERATOR) {
                    val (_, modsEnabled) = loadLocalOfficialConfig()
                    require(modsEnabled) { "Moderators cannot post in Official Chat until enabled by Super Admin." }
                }
                require(text.isNotBlank() || !imageUrl.isNullOrBlank()) { "Enter a message or attach an image." }
                val db = dbHelper.writableDatabase
                val id = CryptoUtils.generateId("off")
                val now = nowIso()
                val safeEmail = adminEmail.ifBlank {
                    db.rawQuery("SELECT email FROM users WHERE id = ? LIMIT 1", arrayOf(adminId))
                        .use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }
                }
                val allUsers = db.rawQuery("SELECT id FROM users", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
                val deliveredCount = allUsers.size.coerceAtLeast(1)
                db.execSQL(
                    """INSERT INTO official_messages
                       (id, text, image_url, sender_id, sender_email, sender_role, delivered_count, is_deleted, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)""",
                    arrayOf<Any>(id, text.trim(), imageUrl.orEmpty(), adminId, safeEmail, adminRole.wire, deliveredCount, now, now)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    val fsPayload = hashMapOf<String, Any>(
                        "id" to id,
                        "text" to text.trim().take(4000),
                        "senderId" to adminId,
                        "senderRole" to adminRole.wire,
                        "deliveredCount" to deliveredCount,
                        "isDeleted" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val safeImg = imageUrl?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("data:") && it.length <= 1024 }
                    if (safeImg != null) fsPayload["imageUrl"] = safeImg
                    if (safeEmail.isNotBlank() && safeEmail.length <= 254) fsPayload["senderEmail"] = safeEmail
                    runCatching {
                        fs.collection(FirestoreCollections.OFFICIAL_MESSAGES).document(id).set(fsPayload).await()
                    }
                }
                for (uid in allUsers.take(300)) {
                    notificationsRepo.createNotification(
                        userId = uid,
                        actorId = adminId,
                        type = NotificationType.OFFICIAL_CHAT,
                        title = "LiveConnect Official",
                        message = text.trim().ifBlank { "Shared an image" }.take(120),
                        referenceId = id,
                        actorDisplayName = "LiveConnect Official",
                        actorUsername = "official"
                    )
                }
                logAudit(adminId, "all_users", "official_message_send", text.trim().take(120), null)
                api.syncOfficialMessage(JSONObject().put("id", id).put("text", text.trim()).put("imageUrl", imageUrl.orEmpty()), adminToken)
                Unit
            }
        }

    suspend fun editOfficialMessage(adminToken: String, adminId: String, id: String, newText: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                dbHelper.writableDatabase.execSQL("UPDATE official_messages SET text = ?, updated_at = ? WHERE id = ?", arrayOf(newText.trim(), nowIso(), id))
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.OFFICIAL_MESSAGES)
                            .document(id)
                            .update(
                                mapOf(
                                    "text" to newText.trim().take(4000),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                    }
                }
                logAudit(adminId, id, "official_message_edit", newText.trim().take(120), null)
                Unit
            }
        }

    suspend fun deleteOfficialMessageAdmin(adminToken: String, adminId: String, id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.MODERATOR)) != null) { "Unauthorized" }
                val now = nowIso()
                dbHelper.writableDatabase.execSQL("UPDATE official_messages SET is_deleted = 1, deleted_by = ?, deleted_at = ?, updated_at = ? WHERE id = ?", arrayOf(adminId, now, now, id))
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.OFFICIAL_MESSAGES)
                            .document(id)
                            .update(
                                mapOf(
                                    "isDeleted" to true,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                    }
                }
                logAudit(adminId, id, "official_message_delete", "Removed official message", null)
                Unit
            }
        }

    suspend fun createAnnouncement(
        adminToken: String,
        adminId: String,
        adminEmail: String,
        title: String,
        message: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            val cleanTitle = title.trim().ifBlank { "LiveConnect Announcement" }.take(120)
            val cleanMsg = message.trim().take(600)
            require(cleanMsg.isNotEmpty()) { "Enter an announcement message." }
            val id = CryptoUtils.generateId("ann")
            val now = nowIso()
            val db = dbHelper.writableDatabase
            db.execSQL(
                "INSERT INTO announcements (id, title, message, created_by, created_by_email, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf(id, cleanTitle, cleanMsg, adminId, adminEmail, now)
            )
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                runCatching {
                    fs.collection(FirestoreCollections.ANNOUNCEMENTS)
                        .document(id)
                        .set(
                            hashMapOf(
                                "id" to id,
                                "title" to cleanTitle,
                                "message" to cleanMsg,
                                "createdBy" to adminId,
                                "createdByEmail" to adminEmail,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            val allUsers = db.rawQuery("SELECT id FROM users", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            for (uid in allUsers.take(300)) {
                notificationsRepo.createNotification(
                    userId = uid,
                    actorId = adminId,
                    type = NotificationType.ANNOUNCEMENT,
                    title = cleanTitle,
                    message = cleanMsg.take(160),
                    referenceId = id,
                    actorDisplayName = "LiveConnect Official",
                    actorUsername = "official"
                )
            }
            api.syncAnnouncementCreate(
                JSONObject().put("id", id).put("title", cleanTitle).put("message", cleanMsg),
                adminToken
            )
            logAudit(adminId, id, "announcement_create", cleanTitle, null)
            Unit
        }
    }

    suspend fun deleteAnnouncement(adminToken: String, adminId: String, announcementId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                dbHelper.writableDatabase.execSQL("DELETE FROM announcements WHERE id = ?", arrayOf(announcementId))
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.ANNOUNCEMENTS).document(announcementId).delete().await()
                    }
                }
                api.syncAnnouncementDelete(announcementId, adminToken)
                logAudit(adminId, announcementId, "announcement_delete", "Deleted announcement", null)
                Unit
            }
        }

    suspend fun reconcileRemoteAnnouncements(remote: List<AnnouncementItem>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val remoteIds = remote.map { it.id }.toSet()
        db.beginTransaction()
        try {
            for (a in remote) {
                db.execSQL(
                    "INSERT OR REPLACE INTO announcements (id, title, message, created_by, created_by_email, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf(a.id, a.title, a.message, a.createdBy.ifBlank { "admin" }, a.createdByEmail, a.createdAt.ifBlank { nowIso() })
                )
            }
            if (remoteIds.isNotEmpty()) {
                val localIds = db.rawQuery("SELECT id FROM announcements", null).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }
                for (lid in localIds) {
                    if (lid !in remoteIds && lid.startsWith("ann_")) {
                        db.execSQL("DELETE FROM announcements WHERE id = ?", arrayOf(lid))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun listAllAnnouncements(): List<AnnouncementItem> = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, title, message, created_at, COALESCE(created_by, ''), COALESCE(created_by_email, '') FROM announcements ORDER BY created_at DESC LIMIT 20",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(AnnouncementItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)))
                }
            }
        }
    }

    suspend fun listActiveAnnouncements(userId: String): List<AnnouncementItem> = withContext(Dispatchers.IO) {
        val dismissed = dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ?", arrayOf("dismissed_ann_$userId")
        ).use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }.split(",").filter { it.isNotBlank() }.toSet()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, title, message, created_at, COALESCE(created_by, ''), COALESCE(created_by_email, '') FROM announcements ORDER BY created_at DESC LIMIT 10", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    if (id !in dismissed) {
                        add(AnnouncementItem(id, c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)))
                    }
                }
            }
        }
    }

    suspend fun dismissAnnouncement(userId: String, annId: String) = withContext(Dispatchers.IO) {
        val current = dbHelper.readableDatabase.rawQuery(
            "SELECT value FROM app_settings WHERE key = ?", arrayOf("dismissed_ann_$userId")
        ).use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }.split(",").filter { it.isNotBlank() }.toMutableSet()
        current.add(annId)
        dbHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf("dismissed_ann_$userId", current.joinToString(","), userId, nowIso())
        )
    }

    suspend fun createSupportTicket(userId: String, email: String, username: String, displayName: String, category: String, subject: String, message: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(message.trim().length >= 5) { "Please describe your issue." }
                val id = CryptoUtils.generateId("tkt")
                val now = nowIso()
                val safeCategory = category.trim().take(48).ifBlank { "general" }
                val safeSubject = subject.trim().ifBlank { "Support Request" }.take(140)
                val safeMessage = message.trim().take(3000)
                dbHelper.writableDatabase.execSQL(
                    """INSERT INTO support_tickets (id, user_id, user_email, username, display_name, category, subject, message, status, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'open', ?, ?)""",
                    arrayOf(id, userId, email, username, displayName, safeCategory, safeSubject, safeMessage, now, now)
                )
                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    runCatching {
                        fs.collection(FirestoreCollections.SUPPORT_TICKETS)
                            .document(id)
                            .set(
                                hashMapOf(
                                    "id" to id,
                                    "userId" to userId,
                                    "category" to safeCategory,
                                    "subject" to safeSubject,
                                    "message" to safeMessage,
                                    "status" to "open",
                                    "createdAt" to now,
                                    "updatedAt" to now
                                )
                            ).await()
                    }
                }
                api.syncTicketCreate(JSONObject().put("id", id).put("category", safeCategory).put("subject", safeSubject).put("message", safeMessage))
                id
            }
        }

    suspend fun reconcileRemoteTickets(remote: List<SupportTicketItem>) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            for (t in remote) {
                val existingProfile = db.rawQuery(
                    "SELECT email, COALESCE(p.username, ''), COALESCE(p.display_name, u.email) FROM users u LEFT JOIN profiles p ON p.id = u.id WHERE u.id = ? LIMIT 1",
                    arrayOf(t.userId)
                ).use {
                    if (it.moveToFirst()) Triple(it.getString(0).orEmpty(), it.getString(1).orEmpty(), it.getString(2).orEmpty())
                    else Triple("", "", "")
                }
                val email = t.userEmail.ifBlank { existingProfile.first }
                val uname = t.username.ifBlank { existingProfile.second }
                val dname = t.displayName.ifBlank { existingProfile.third.ifBlank { "User" } }
                db.execSQL(
                    """INSERT OR REPLACE INTO support_tickets
                       (id, user_id, user_email, username, display_name, category, subject, message, status, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    arrayOf(t.id, t.userId, email, uname, dname, t.category, t.subject, t.message, t.status, t.createdAt, t.updatedAt)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun reconcileRemoteTicketReplies(ticketId: String, replies: List<SupportTicketReply>) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                for (r in replies) {
                    db.execSQL(
                        "INSERT OR REPLACE INTO support_ticket_replies (id, ticket_id, sender_id, sender_role, sender_name, message, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        arrayOf(r.id, ticketId, r.senderId, r.senderRole, r.senderName, r.message, r.createdAt)
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    suspend fun refreshTicketRepliesFromFirestore(ticketId: String): List<SupportTicketReply> =
        withContext(Dispatchers.IO) {
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn()) {
                val remote = runCatching {
                    val snap = fs.collection(FirestoreCollections.SUPPORT_TICKETS)
                        .document(ticketId)
                        .collection(FirestoreCollections.SUPPORT_TICKET_REPLIES)
                        .orderBy("createdAt")
                        .limit(100)
                        .get()
                        .await()
                    snap.documents.map { d ->
                        val createdIso = d.getTimestamp("createdAt")?.toDate()?.toInstant()?.toString()
                            ?: d.getString("createdAt")
                            ?: nowIso()
                        SupportTicketReply(
                            id = d.getString("id") ?: d.id,
                            ticketId = ticketId,
                            senderId = d.getString("senderId").orEmpty(),
                            senderRole = d.getString("senderRole") ?: "user",
                            senderName = d.getString("senderName") ?: "Support",
                            message = d.getString("message").orEmpty(),
                            createdAt = createdIso
                        )
                    }
                }.getOrNull()
                if (!remote.isNullOrEmpty()) {
                    reconcileRemoteTicketReplies(ticketId, remote)
                }
            }
            dbHelper.readableDatabase.rawQuery(
                "SELECT id, ticket_id, sender_id, sender_role, sender_name, message, created_at FROM support_ticket_replies WHERE ticket_id = ? ORDER BY created_at ASC",
                arrayOf(ticketId)
            ).use { rc ->
                buildList {
                    while (rc.moveToNext()) add(SupportTicketReply(rc.getString(0), rc.getString(1), rc.getString(2), rc.getString(3), rc.getString(4), rc.getString(5), rc.getString(6)))
                }
            }
        }

    suspend fun listTickets(userIdFilter: String? = null, adminToken: String? = null): List<SupportTicketItem> =
        withContext(Dispatchers.IO) {
            if (userIdFilter == null) {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN, AdminRole.SUPPORT)) != null) { "Unauthorized" }
            }
            val db = dbHelper.readableDatabase
            val cursor = if (userIdFilter != null) {
                db.rawQuery("SELECT id, user_id, user_email, username, display_name, category, subject, message, status, created_at, updated_at FROM support_tickets WHERE user_id = ? ORDER BY updated_at DESC", arrayOf(userIdFilter))
            } else {
                db.rawQuery("SELECT id, user_id, user_email, username, display_name, category, subject, message, status, created_at, updated_at FROM support_tickets ORDER BY updated_at DESC LIMIT 200", null)
            }
            cursor.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val tid = c.getString(0)
                        val replies = db.rawQuery(
                            "SELECT id, ticket_id, sender_id, sender_role, sender_name, message, created_at FROM support_ticket_replies WHERE ticket_id = ? ORDER BY created_at ASC",
                            arrayOf(tid)
                        ).use { rc ->
                            buildList {
                                while (rc.moveToNext()) add(SupportTicketReply(rc.getString(0), rc.getString(1), rc.getString(2), rc.getString(3), rc.getString(4), rc.getString(5), rc.getString(6)))
                            }
                        }
                        add(SupportTicketItem(tid, c.getString(1), c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getString(4).orEmpty(), c.getString(5), c.getString(6), c.getString(7), c.getString(8), c.getString(9), c.getString(10), replies))
                    }
                }
            }
        }

    suspend fun replyTicket(ticketId: String, senderId: String, senderRole: String, senderName: String, message: String, adminToken: String? = null): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = message.trim()
                require(clean.isNotBlank()) { "Reply cannot be empty." }
                val db = dbHelper.writableDatabase
                val now = nowIso()
                val rid = CryptoUtils.generateId("trp")
                db.execSQL(
                    "INSERT INTO support_ticket_replies (id, ticket_id, sender_id, sender_role, sender_name, message, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf(rid, ticketId, senderId, senderRole, senderName, clean, now)
                )
                val newLocalStatus = if (senderRole == "user") "open" else "answered"
                db.execSQL("UPDATE support_tickets SET status = ?, updated_at = ? WHERE id = ?", arrayOf(newLocalStatus, now, ticketId))

                val fs = FirebaseClient.getFirestore(context)
                if (fs != null && isFirebaseSignedIn()) {
                    val replyPayload = hashMapOf(
                        "id" to rid,
                        "ticketId" to ticketId,
                        "senderId" to senderId,
                        "senderRole" to senderRole,
                        "senderName" to senderName.ifBlank { "Support" },
                        "message" to clean.take(3000),
                        "createdAt" to now
                    )
                    runCatching {
                        fs.collection(FirestoreCollections.SUPPORT_TICKETS)
                            .document(ticketId)
                            .collection(FirestoreCollections.SUPPORT_TICKET_REPLIES)
                            .document(rid)
                            .set(replyPayload)
                            .await()
                        val ticketPatch = if (senderRole == "user") {
                            mapOf("updatedAt" to now)
                        } else {
                            // firestore.rules strictly requires status in ['open', 'closed']
                            mapOf("status" to "open", "updatedAt" to now)
                        }
                        fs.collection(FirestoreCollections.SUPPORT_TICKETS)
                            .document(ticketId)
                            .update(ticketPatch)
                            .await()
                    }
                }

                if (senderRole != "user") {
                    val ownerId = db.rawQuery("SELECT user_id FROM support_tickets WHERE id = ?", arrayOf(ticketId)).use { if (it.moveToFirst()) it.getString(0) else null }
                    if (ownerId != null) {
                        notificationsRepo.createNotification(
                            userId = ownerId,
                            actorId = senderId,
                            type = NotificationType.SUPPORT_REPLY,
                            title = "Support Reply",
                            message = clean.take(120),
                            referenceId = ticketId,
                            actorDisplayName = "LiveConnect Support",
                            actorUsername = "support"
                        )
                    }
                    logAudit(senderId, ownerId ?: ticketId, "ticket_reply", clean.take(120), null)
                }
                api.syncTicketReply(ticketId, JSONObject().put("message", clean), adminToken)
                Unit
            }
        }

    suspend fun setTicketStatus(ticketId: String, status: String, actorId: String, adminToken: String? = null) =
        withContext(Dispatchers.IO) {
            val now = nowIso()
            val normalizedLocal = status.trim().lowercase().ifBlank { "open" }
            val fsStatus = if (normalizedLocal == "closed" || normalizedLocal == "resolved") "closed" else "open"
            dbHelper.writableDatabase.execSQL("UPDATE support_tickets SET status = ?, updated_at = ? WHERE id = ?", arrayOf(normalizedLocal, now, ticketId))
            val fs = FirebaseClient.getFirestore(context)
            if (fs != null && isFirebaseSignedIn() && adminToken != null) {
                runCatching {
                    fs.collection(FirestoreCollections.SUPPORT_TICKETS)
                        .document(ticketId)
                        .update(mapOf("status" to fsStatus, "updatedAt" to now))
                        .await()
                }
            }
            api.syncTicketStatus(ticketId, normalizedLocal, adminToken)
            if (adminToken != null) logAudit(actorId, ticketId, "ticket_$normalizedLocal", "Ticket status set to $normalizedLocal", null)
        }

    private fun maxOfNullableIso(a: String?, b: String?): String? {
        val ca = a?.takeIf { it.isNotBlank() }
        val cb = b?.takeIf { it.isNotBlank() }
        if (ca == null) return cb
        if (cb == null) return ca
        return if (ca >= cb) ca else cb
    }

    // -------------------------------------------------------------------------
    // User Moderation Status & Appeals
    // -------------------------------------------------------------------------

    suspend fun getMyModerationStatus(userId: String): AccountModerationStatus = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val u = db.rawQuery(
            "SELECT status, strike_count, rule_broken, ban_reason, ban_until, restricted_until, scheduled_deletion_at FROM users WHERE id = ?",
            arrayOf(userId)
        ).use {
            if (it.moveToFirst()) listOf(it.getString(0).orEmpty(), it.getInt(1).toString(), it.getString(2).orEmpty(), it.getString(3).orEmpty(), it.getString(4).orEmpty(), it.getString(5).orEmpty(), it.getString(6).orEmpty())
            else return@withContext AccountModerationStatus()
        }
        val warnings = db.rawQuery(
            "SELECT id, reason, rule_broken, admin_id, created_at FROM user_warnings WHERE user_id = ? ORDER BY created_at DESC LIMIT 20",
            arrayOf(userId)
        ).use { c -> buildList { while (c.moveToNext()) add(AdminWarningRecord(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) } }
        val latestAppeal = db.rawQuery(
            "SELECT id, user_id, ban_id, reason, status, admin_note, decision_due_at, created_at FROM appeals WHERE user_id = ? ORDER BY created_at DESC LIMIT 1",
            arrayOf(userId)
        ).use { c ->
            if (c.moveToFirst()) AdminAppealItem(c.getString(0), c.getString(1), "", "", c.getString(2), u[3], u[2], c.getString(3), c.getString(4), c.getString(5), c.getString(6), c.getString(7)) else null
        }
        AccountModerationStatus(
            status = u[0].ifBlank { "active" },
            strikeCount = u[1].toIntOrNull() ?: 0,
            ruleBroken = u[2].takeIf { it.isNotBlank() },
            banReason = u[3].takeIf { it.isNotBlank() },
            banUntil = u[4].takeIf { it.isNotBlank() },
            restrictedUntil = u[5].takeIf { it.isNotBlank() },
            scheduledDeletionAt = u[6].takeIf { it.isNotBlank() },
            warnings = warnings,
            latestAppeal = latestAppeal
        )
    }

    suspend fun submitAppeal(userId: String, reason: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(reason.trim().length >= 10) { "Please write at least 10 characters explaining your appeal." }
            val current = getMyModerationStatus(userId)
            require(current.latestAppeal?.status != "pending") { "You already have a pending appeal under review." }
            val db = dbHelper.writableDatabase
            val now = nowIso()
            val due = Instant.now().plus(7, ChronoUnit.DAYS).toString()
            db.execSQL(
                "INSERT INTO appeals (id, user_id, reason, status, decision_due_at, created_at, updated_at) VALUES (?, ?, ?, 'pending', ?, ?, ?)",
                arrayOf(CryptoUtils.generateId("apl"), userId, reason.trim(), due, now, now)
            )
            Unit
        }
    }

    // -------------------------------------------------------------------------
    // Banned Words, Banned Identifiers, Admin Roles, Audit Logs, Settings/Config
    // -------------------------------------------------------------------------

    suspend fun listBannedWords(adminToken: String): Result<List<BannedWordItem>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            dbHelper.readableDatabase.rawQuery("SELECT id, word, match_mode, action, created_at FROM banned_words ORDER BY word ASC", null).use { c ->
                buildList { while (c.moveToNext()) add(BannedWordItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) }
            }
        }
    }

    suspend fun upsertBannedWord(adminToken: String, adminId: String, id: String?, word: String, mode: String, action: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val clean = word.trim()
                require(clean.isNotEmpty()) { "Word cannot be empty." }
                val now = nowIso()
                val wid = id ?: CryptoUtils.generateId("bw")
                dbHelper.writableDatabase.execSQL(
                    """INSERT OR REPLACE INTO banned_words (id, word, word_lower, match_mode, action, created_by, created_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    arrayOf(wid, clean, clean.lowercase(), mode, action, adminId, now, now)
                )
                api.syncBannedWord(JSONObject().put("id", wid).put("word", clean).put("matchMode", mode).put("action", action), adminToken)
                logAudit(adminId, wid, "banned_word_upsert", "$action: $clean", null)
                Unit
            }
        }

    suspend fun deleteBannedWord(adminToken: String, adminId: String, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            dbHelper.writableDatabase.execSQL("DELETE FROM banned_words WHERE id = ?", arrayOf(id))
            logAudit(adminId, id, "banned_word_delete", "Removed banned word", null)
            Unit
        }
    }

    suspend fun listBannedIdentifiers(adminToken: String): Result<List<BannedIdentifierItem>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            dbHelper.readableDatabase.rawQuery("SELECT id, identifier_type, identifier_value, user_id, created_at FROM banned_identifiers ORDER BY created_at DESC LIMIT 100", null).use { c ->
                buildList { while (c.moveToNext()) add(BannedIdentifierItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) }
            }
        }
    }

    suspend fun listAdminRoles(adminToken: String): Result<List<AdminRoleItem>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            dbHelper.readableDatabase.rawQuery(
                """SELECT u.id, u.email, COALESCE(p.username,''), COALESCE(p.display_name, u.email), u.admin_role
                   FROM users u LEFT JOIN profiles p ON p.id = u.id
                   WHERE u.admin_role IN ('super_admin','moderator','support') OR LOWER(u.email) = LOWER(?)
                   ORDER BY u.admin_role DESC""",
                arrayOf(AdminConstants.SUPER_ADMIN_EMAIL)
            ).use { c ->
                buildList { while (c.moveToNext()) add(AdminRoleItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) }
            }
        }
    }

    suspend fun assignAdminRoleByQuery(adminToken: String, adminId: String, query: String, role: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val clean = query.trim().removePrefix("@")
                val targetId = dbHelper.readableDatabase.rawQuery(
                    """SELECT u.id FROM users u LEFT JOIN profiles p ON p.id = u.id
                       WHERE LOWER(u.email) = LOWER(?) OR LOWER(p.username) = LOWER(?) LIMIT 1""",
                    arrayOf(clean, clean)
                ).use { if (it.moveToFirst()) it.getString(0) else null } ?: error("No user found for \"$clean\".")
                dbHelper.writableDatabase.execSQL("UPDATE users SET admin_role = ?, updated_at = ? WHERE id = ?", arrayOf(role, nowIso(), targetId))
                api.syncAdminRole(targetId, role, adminToken)
                logAudit(adminId, targetId, "admin_role_set", "Role set to $role", null)
                Unit
            }
        }

    suspend fun listAuditLogs(adminToken: String, query: String = ""): Result<List<AuditLogItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                val q = query.trim().lowercase()
                dbHelper.readableDatabase.rawQuery(
                    "SELECT id, admin_id, target_user_id, action, reason, details_json, created_at FROM audit_logs ORDER BY created_at DESC LIMIT 300",
                    null
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            val item = AuditLogItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6))
                            if (q.isEmpty() || item.action.lowercase().contains(q) || item.reason.lowercase().contains(q) || item.adminId.lowercase().contains(q) || item.createdAt.contains(q)) {
                                add(item)
                            }
                        }
                    }
                }
            }
        }

    suspend fun getAppSettingsMap(adminToken: String): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
            dbHelper.readableDatabase.rawQuery("SELECT key, value FROM app_settings ORDER BY key ASC", null).use { c ->
                val map = LinkedHashMap<String, String>()
                while (c.moveToNext()) map[c.getString(0)] = c.getString(1)
                map
            }
        }
    }

    suspend fun setAppSetting(adminToken: String, adminId: String, key: String, value: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(requireAndRefreshAdminSession(adminToken, setOf(AdminRole.SUPER_ADMIN)) != null) { "Super Admin only." }
                dbHelper.writableDatabase.execSQL(
                    "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
                    arrayOf(key.trim(), value, adminId, nowIso())
                )
                api.syncAppConfig(key.trim(), value, adminToken)
                logAudit(adminId, key.trim(), "app_setting_update", "Updated setting $key", null)
                Unit
            }
        }

    fun recordFlaggedMessageReport(senderId: String, senderUsername: String, senderName: String, content: String, flaggedWord: String, conversationId: String?) {
        val now = nowIso()
        runCatching {
            dbHelper.writableDatabase.execSQL(
                """INSERT INTO user_reports
                   (id, reporter_id, reported_user_id, reported_username, reported_display_name,
                    category, details, source, conversation_id, reported_message_content, target_type,
                    also_blocked, status, created_at, updated_at)
                   VALUES (?, 'system_banned_word', ?, ?, ?, 'community_guidelines', ?, 'banned_word_flag', ?, ?, 'message', 0, 'pending', ?, ?)""",
                arrayOf<Any>(
                    CryptoUtils.generateId("rpt"), senderId, senderUsername, senderName,
                    "Auto-flagged banned word: \"$flaggedWord\"",
                    conversationId.orEmpty(), content.take(500), now, now
                )
            )
        }
    }

    private fun logAudit(adminId: String, targetUserId: String, action: String, reason: String, detailsJson: String?) {
        dbHelper.writableDatabase.execSQL(
            "INSERT INTO audit_logs (id, admin_id, target_user_id, action, reason, details_json, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any>(CryptoUtils.generateId("aud"), adminId, targetUserId, action, reason.take(500), detailsJson.orEmpty(), nowIso())
        )
    }
}

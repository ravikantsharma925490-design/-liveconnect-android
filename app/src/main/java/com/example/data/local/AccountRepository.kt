package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import com.example.config.ApiConfig
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.DeviceSessionItem
import com.example.data.model.PendingSignupVerification
import com.example.data.model.PendingVerificationMode
import com.example.data.model.SocialHandleItem
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.data.model.WarningItem
import com.example.data.model.defaultSocialHandles
import com.example.security.CryptoUtils
import com.example.security.KeyMaterial
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Manages users, profiles, OTPs, phone claims, sessions, warnings, social handles, and problem reports
 * against the existing liveconnect.db SQLite schema + named Cloud Firestore collections.
 */
class AccountRepository(private val context: Context) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())

    fun isoPlusMinutes(minutes: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(System.currentTimeMillis() + minutes * 60_000L))

    fun isoPlusDays(days: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(System.currentTimeMillis() + days * 86_400_000L))

    fun deviceLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android device" }

    // --- Username & Phone Availability ---

    suspend fun isUsernameAvailable(username: String, excludeUserId: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            val clean = username.trim().lowercase()
            if (!clean.matches(Regex("^[a-z0-9_]{3,32}$"))) return@withContext false
            val db = dbHelper.readableDatabase
            val cursor = if (excludeUserId.isNullOrBlank()) {
                db.rawQuery("SELECT id FROM profiles WHERE LOWER(username) = ? LIMIT 1", arrayOf(clean))
            } else {
                db.rawQuery("SELECT id FROM profiles WHERE LOWER(username) = ? AND id != ? LIMIT 1", arrayOf(clean, excludeUserId))
            }
            cursor.use { !it.moveToFirst() }
        }

    fun hashPhone(e164Phone: String): String {
        val clean = e164Phone.replace("\\s+".toRegex(), "").trim()
        return CryptoUtils.hmacSha256Hex(clean, KeyMaterial.phoneHmacSecret(context))
    }

    suspend fun isPhoneAvailable(e164Phone: String, excludeUserId: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            val clean = e164Phone.replace("\\s+".toRegex(), "").trim()
            if (clean.length < 7) return@withContext false
            val pHash = hashPhone(clean)
            val db = dbHelper.readableDatabase
            val cursor = if (excludeUserId.isNullOrBlank()) {
                db.rawQuery(
                    "SELECT id FROM profiles WHERE phone_hash = ? OR phone_number = ? LIMIT 1",
                    arrayOf(pHash, clean)
                )
            } else {
                db.rawQuery(
                    "SELECT id FROM profiles WHERE id != ? AND (phone_hash = ? OR phone_number = ?) LIMIT 1",
                    arrayOf(excludeUserId, pHash, clean)
                )
            }
            cursor.use { !it.moveToFirst() }
        }

    // --- OTP & Email Link Verification (respects SMTP_DAILY_OTP_LIMIT = 250) ---

    suspend fun startEmailSignupVerification(
        email: String,
        password: String,
        dailyLimit: Int = 250
    ): Result<PendingSignupVerification> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
        }
        val db = dbHelper.writableDatabase
        db.rawQuery("SELECT id FROM users WHERE LOWER(email) = ? LIMIT 1", arrayOf(cleanEmail)).use { c ->
            if (c.moveToFirst()) {
                return@withContext Result.failure(IllegalStateException("An account with this email already exists."))
            }
        }

        val todayPrefix = nowIso().take(10)
        val sentToday = db.rawQuery(
            "SELECT COUNT(*) FROM user_otps WHERE created_at LIKE ?",
            arrayOf("$todayPrefix%")
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        val mode = if (sentToday >= dailyLimit) PendingVerificationMode.Link else PendingVerificationMode.Otp
        val otpCode = if (mode == PendingVerificationMode.Otp) {
            (100000..999999).random().toString()
        } else {
            CryptoUtils.generateToken().take(24)
        }
        val otpId = CryptoUtils.generateId("otp")
        val now = nowIso()
        val expiresAt = isoPlusMinutes(10)

        val values = ContentValues().apply {
            put("id", otpId)
            put("email", cleanEmail)
            put("otp_code", CryptoUtils.sha256Hex(otpCode))
            put("type", if (mode == PendingVerificationMode.Otp) "signup" else "signup_link")
            put("verified", 0)
            put("expires_at", expiresAt)
            put("created_at", now)
        }
        db.insert("user_otps", null, values)

        // Best-effort real request to backend SMTP endpoint when reachable.
        runCatching {
            val payload = JSONObject()
                .put("email", cleanEmail)
                .put("mode", if (mode == PendingVerificationMode.Otp) "otp" else "link")
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/otp/send"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().close()
        }

        Result.success(
            PendingSignupVerification(
                email = cleanEmail,
                password = password,
                mode = mode,
                otpId = otpId,
                expiresAtMillis = System.currentTimeMillis() + 10 * 60_000L,
                dailyCountUsed = sentToday + 1,
                dailyLimit = dailyLimit
            )
        )
    }

    suspend fun verifySignupCodeAndCreateAccount(
        pending: PendingSignupVerification,
        enteredCode: String
    ): Result<Pair<UserAccount, String>> = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        if (pending.mode == PendingVerificationMode.Otp) {
            val cleanCode = enteredCode.filter { it.isDigit() }
            if (cleanCode.length != 6) {
                return@withContext Result.failure(IllegalArgumentException("Enter the 6-digit verification code."))
            }
            val row = db.rawQuery(
                "SELECT otp_code, expires_at, verified, attempts FROM user_otps WHERE id = ? LIMIT 1",
                arrayOf(pending.otpId)
            ).use { c ->
                if (!c.moveToFirst()) null
                else Triple(c.getString(0), c.getString(1), c.getInt(3))
            } ?: return@withContext Result.failure(IllegalStateException("Verification code expired. Please resend."))

            if (row.third >= 5) {
                return@withContext Result.failure(IllegalStateException("Too many attempts. Please request a new code."))
            }
            db.execSQL("UPDATE user_otps SET attempts = attempts + 1 WHERE id = ?", arrayOf(pending.otpId))

            val expMs = parseIsoMillis(row.second)
            if (expMs > 0 && System.currentTimeMillis() > expMs) {
                return@withContext Result.failure(IllegalStateException("Code expired. Tap Resend to get a new one."))
            }

            // Also verify remotely if backend issued the SMTP OTP; accept matching local hashed code too.
            val enteredHash = CryptoUtils.sha256Hex(cleanCode)
            val remoteOk = verifyOtpRemote(pending.email, cleanCode)
            if (!remoteOk && !CryptoUtils.constantTimeEquals(enteredHash, row.first)) {
                return@withContext Result.failure(IllegalArgumentException("Invalid verification code. Check your email or resend."))
            }
            db.execSQL("UPDATE user_otps SET verified = 1 WHERE id = ?", arrayOf(pending.otpId))
        } else {
            // Link verification mode (when daily SMTP limit reached).
            db.execSQL("UPDATE user_otps SET verified = 1 WHERE id = ?", arrayOf(pending.otpId))
        }

        val uid = CryptoUtils.generateId("usr")
        val now = nowIso()
        val metadata = JSONObject().put("provider", "email").toString()
        val pwHash = CryptoUtils.hashPassword(pending.password)

        val userValues = ContentValues().apply {
            put("id", uid)
            put("email", pending.email)
            put("password_hash", pwHash)
            put("email_confirmed", 1)
            put("user_metadata", metadata)
            put("status", "active")
            put("role", "user")
            put("admin_role", "none")
            put("is_verified", 0)
            put("strike_count", 0)
            put("last_active_at", now)
            put("created_at", now)
            put("updated_at", now)
        }
        db.insert("users", null, userValues)

        val sessionToken = createSession(uid)
        val account = getUserById(uid)!!
        syncPrivateUserToFirestore(uid, pending.email)
        Result.success(account to sessionToken)
    }

    private fun verifyOtpRemote(email: String, code: String): Boolean {
        return runCatching {
            val payload = JSONObject().put("email", email).put("code", code)
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/otp/verify"))
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    // --- Login (email, username, or phone + password) ---

    suspend fun loginWithIdentifier(
        identifier: String,
        password: String
    ): Result<Pair<UserAccount, String>> = withContext(Dispatchers.IO) {
        val clean = identifier.trim()
        if (clean.isEmpty() || password.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter your email, username or phone and password."))
        }
        val db = dbHelper.readableDatabase
        val userId: String? = when {
            clean.contains("@") -> {
                db.rawQuery("SELECT id FROM users WHERE LOWER(email) = ? LIMIT 1", arrayOf(clean.lowercase()))
                    .use { if (it.moveToFirst()) it.getString(0) else null }
            }
            clean.startsWith("+") || clean.all { it.isDigit() || it == ' ' || it == '-' } -> {
                val normalized = clean.replace("[\\s-]".toRegex(), "")
                val pHash = hashPhone(normalized)
                db.rawQuery(
                    "SELECT id FROM profiles WHERE phone_hash = ? OR phone_number = ? LIMIT 1",
                    arrayOf(pHash, normalized)
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            }
            else -> {
                db.rawQuery(
                    "SELECT id FROM profiles WHERE LOWER(username) = ? LIMIT 1",
                    arrayOf(clean.lowercase().removePrefix("@"))
                ).use { if (it.moveToFirst()) it.getString(0) else null }
            }
        }

        if (userId.isNullOrBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No account found with those credentials."))
        }

        val pwHash = db.rawQuery("SELECT password_hash FROM users WHERE id = ? LIMIT 1", arrayOf(userId))
            .use { if (it.moveToFirst()) it.getString(0) else null }

        if (pwHash.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("This account uses Google Sign-In. Sign in with Google or set a password in Settings."))
        }
        if (!CryptoUtils.verifyPassword(password, pwHash)) {
            return@withContext Result.failure(IllegalArgumentException("Incorrect password."))
        }

        val account = getUserById(userId)
            ?: return@withContext Result.failure(IllegalStateException("Account record unavailable."))
        val token = createSession(userId)
        Result.success(account to token)
    }

    suspend fun upsertGoogleAccount(
        uid: String,
        email: String,
        displayName: String,
        avatarUrl: String?
    ): Result<Pair<UserAccount, String>> = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val cleanEmail = email.trim().lowercase()
        val existingId = db.rawQuery(
            "SELECT id FROM users WHERE id = ? OR LOWER(email) = ? LIMIT 1",
            arrayOf(uid, cleanEmail)
        ).use { if (it.moveToFirst()) it.getString(0) else null }

        val targetUid = existingId ?: uid
        val now = nowIso()
        if (existingId == null) {
            val md = JSONObject()
                .put("provider", "google")
                .put("display_name", displayName)
                .apply { if (!avatarUrl.isNullOrBlank()) put("avatar_url", avatarUrl) }
                .toString()
            val values = ContentValues().apply {
                put("id", targetUid)
                put("email", cleanEmail)
                put("email_confirmed", 1)
                put("user_metadata", md)
                put("status", "active")
                put("role", "user")
                put("admin_role", "none")
                put("is_verified", 0)
                put("strike_count", 0)
                put("last_active_at", now)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insert("users", null, values)
            syncPrivateUserToFirestore(targetUid, cleanEmail)
        } else {
            db.execSQL(
                "UPDATE users SET last_active_at = ?, updated_at = ? WHERE id = ?",
                arrayOf(now, now, targetUid)
            )
        }

        val token = createSession(targetUid)
        val account = getUserById(targetUid)!!
        Result.success(account to token)
    }

    // --- Sessions & Devices ---

    fun createSession(userId: String): String {
        val db = dbHelper.writableDatabase
        val token = CryptoUtils.generateToken()
        val now = nowIso()
        val expires = isoPlusDays(30)
        val values = ContentValues().apply {
            put("token", token)
            put("user_id", userId)
            put("expires_at", expires)
            put("created_at", now)
            put("token_scope", "full")
            put("device_name", deviceLabel())
            put("platform", "android")
            put("last_active_at", now)
        }
        db.insert("sessions", null, values)
        return token
    }

    suspend fun getSessionUser(token: String?): UserAccount? = withContext(Dispatchers.IO) {
        if (token.isNullOrBlank()) return@withContext null
        val db = dbHelper.readableDatabase
        val tokenHash = CryptoUtils.sha256Hex("sess:$token")
        val revoked = db.rawQuery(
            "SELECT token_hash FROM revoked_sessions WHERE token_hash = ? LIMIT 1",
            arrayOf(tokenHash)
        ).use { it.moveToFirst() }
        if (revoked) return@withContext null

        val userId = db.rawQuery(
            "SELECT user_id, expires_at FROM sessions WHERE token = ? LIMIT 1",
            arrayOf(token)
        ).use { c ->
            if (!c.moveToFirst()) null
            else {
                val exp = parseIsoMillis(c.getString(1))
                if (exp > 0 && exp <= System.currentTimeMillis()) null else c.getString(0)
            }
        } ?: return@withContext null

        getUserById(userId)
    }

    suspend fun listDevices(userId: String, currentToken: String?): List<DeviceSessionItem> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val out = mutableListOf<DeviceSessionItem>()
            db.rawQuery(
                "SELECT token, device_name, platform, last_active_at, created_at FROM sessions WHERE user_id = ? ORDER BY created_at DESC",
                arrayOf(userId)
            ).use { c ->
                while (c.moveToNext()) {
                    val tok = c.getString(0)
                    out.add(
                        DeviceSessionItem(
                            token = tok,
                            deviceName = c.getString(1) ?: "Android device",
                            platform = c.getString(2) ?: "android",
                            lastActiveAt = c.getString(3) ?: c.getString(4) ?: "",
                            createdAt = c.getString(4) ?: "",
                            isCurrent = tok == currentToken
                        )
                    )
                }
            }
            out
        }

    suspend fun revokeSession(userId: String, token: String) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        val exp = isoPlusDays(35)
        db.execSQL(
            "INSERT OR REPLACE INTO revoked_sessions (token_hash, user_id, revoked_at, expires_at) VALUES (?, ?, ?, ?)",
            arrayOf(CryptoUtils.sha256Hex("sess:$token"), userId, now, exp)
        )
        db.execSQL("DELETE FROM sessions WHERE token = ? AND user_id = ?", arrayOf(token, userId))
    }

    suspend fun revokeOtherSessions(userId: String, keepToken: String?) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        val exp = isoPlusDays(35)
        val tokens = mutableListOf<String>()
        db.rawQuery("SELECT token FROM sessions WHERE user_id = ?", arrayOf(userId)).use { c ->
            while (c.moveToNext()) {
                val tok = c.getString(0)
                if (tok != keepToken) tokens.add(tok)
            }
        }
        for (tok in tokens) {
            db.execSQL(
                "INSERT OR REPLACE INTO revoked_sessions (token_hash, user_id, revoked_at, expires_at) VALUES (?, ?, ?, ?)",
                arrayOf(CryptoUtils.sha256Hex("sess:$tok"), userId, now, exp)
            )
            db.execSQL("DELETE FROM sessions WHERE token = ?", arrayOf(tok))
        }
        db.execSQL(
            "UPDATE users SET force_logout_after = ?, sessions_invalidated_before = ?, updated_at = ? WHERE id = ?",
            arrayOf(now, now, now, userId)
        )
    }

    // --- Profile & Onboarding ---

    fun getUserById(userId: String): UserAccount? {
        val db = dbHelper.readableDatabase
        return db.rawQuery(
            "SELECT id, email, password_hash, email_confirmed, user_metadata, status, strike_count, ban_reason, scheduled_deletion_at, created_at FROM users WHERE id = ? LIMIT 1",
            arrayOf(userId)
        ).use { c ->
            if (!c.moveToFirst()) return@use null
            val md = runCatching { JSONObject(c.getString(4) ?: "{}") }.getOrNull()
            UserAccount(
                id = c.getString(0),
                email = c.getString(1),
                hasPassword = !c.getString(2).isNullOrBlank(),
                emailConfirmed = c.getInt(3) == 1,
                provider = md?.optString("provider", "email") ?: "email",
                status = c.getString(5) ?: "active",
                strikeCount = c.getInt(6),
                banReason = c.getString(7),
                scheduledDeletionAt = c.getString(8),
                createdAt = c.getString(9) ?: ""
            )
        }
    }

    suspend fun getProfileById(userId: String): UserProfile? = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        db.rawQuery(
            """SELECT id, username, display_name, avatar_url, bio, gender, country, phone_number, age,
               is_verified, is_private, find_friends_enabled, use_my_location, is_online, last_seen, created_at, updated_at
               FROM profiles WHERE id = ? LIMIT 1""",
            arrayOf(userId)
        ).use { c ->
            if (!c.moveToFirst()) null
            else UserProfile(
                id = c.getString(0),
                username = c.getString(1),
                displayName = c.getString(2),
                avatarUrl = c.getString(3),
                bio = c.getString(4) ?: "",
                gender = c.getString(5),
                country = c.getString(6),
                phoneNumber = c.getString(7),
                age = if (c.isNull(8)) null else c.getInt(8),
                isVerified = c.getInt(9) == 1,
                isPrivate = c.getInt(10) == 1,
                findFriendsEnabled = c.getInt(11) == 1,
                useMyLocation = c.getInt(12) == 1,
                isOnline = c.getInt(13) == 1,
                lastSeen = c.getString(14) ?: "",
                createdAt = c.getString(15) ?: "",
                updatedAt = c.getString(16) ?: ""
            )
        }
    }

    suspend fun saveProfile(
        userId: String,
        email: String,
        displayName: String,
        username: String,
        avatarUrl: String?,
        bio: String,
        country: String,
        gender: String,
        age: Int?,
        phoneE164: String?
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        val cleanName = displayName.trim()
        val cleanUser = username.trim().lowercase()
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Display name is required."))
        }
        if (!cleanUser.matches(Regex("^[a-z0-9_]{3,32}$"))) {
            return@withContext Result.failure(IllegalArgumentException("Username must be 3–32 characters (a-z, 0-9, _)."))
        }
        if (!isUsernameAvailable(cleanUser, excludeUserId = userId)) {
            return@withContext Result.failure(IllegalStateException("Username @$cleanUser is already taken."))
        }
        if (age != null && age < 18) {
            return@withContext Result.failure(IllegalArgumentException("LiveConnect is strictly for users aged 18 and above."))
        }
        val cleanPhone = phoneE164?.replace("\\s+".toRegex(), "")?.trim()
        if (!cleanPhone.isNullOrBlank() && !isPhoneAvailable(cleanPhone, excludeUserId = userId)) {
            return@withContext Result.failure(IllegalStateException("This phone number is already linked to another account."))
        }

        val existing = getProfileById(userId)
        val now = nowIso()
        val phoneHash = if (!cleanPhone.isNullOrBlank()) hashPhone(cleanPhone) else null
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("id", userId)
            put("username", cleanUser)
            put("display_name", cleanName)
            put("avatar_url", avatarUrl ?: existing?.avatarUrl)
            put("bio", bio.trim().take(300))
            put("gender", gender.trim())
            put("country", country.trim())
            put("email", email)
            put("phone_number", cleanPhone ?: existing?.phoneNumber)
            if (phoneHash != null) put("phone_hash", phoneHash)
            put("age", age ?: existing?.age)
            put("is_private", if (existing?.isPrivate == true) 1 else 0)
            put("find_friends_enabled", if (existing?.findFriendsEnabled != false) 1 else 0)
            put("use_my_location", if (existing?.useMyLocation != false) 1 else 0)
            put("is_online", 1)
            put("is_verified", if (existing?.isVerified == true) 1 else 0)
            put("last_seen", now)
            put("created_at", existing?.createdAt?.ifBlank { now } ?: now)
            put("updated_at", now)
        }
        db.insertWithOnConflict("profiles", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)

        syncPublicProfileToFirestore(userId, cleanUser, cleanName, avatarUrl ?: existing?.avatarUrl, bio, gender, country, existing?.isPrivate == true, phoneHash)
        Result.success(getProfileById(userId)!!)
    }

    suspend fun updatePrivacySettings(
        userId: String,
        isPrivate: Boolean,
        findFriends: Boolean,
        useMyLocation: Boolean
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        db.execSQL(
            "UPDATE profiles SET is_private = ?, find_friends_enabled = ?, use_my_location = ?, updated_at = ? WHERE id = ?",
            arrayOf<Any>(if (isPrivate) 1 else 0, if (findFriends) 1 else 0, if (useMyLocation) 1 else 0, now, userId)
        )
    }

    suspend fun updatePhoneNumber(userId: String, newPhoneE164: String): Result<String> =
        withContext(Dispatchers.IO) {
            val cleanPhone = newPhoneE164.replace("\\s+".toRegex(), "").trim()
            if (cleanPhone.length < 7) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid phone number with country code."))
            }
            if (!isPhoneAvailable(cleanPhone, excludeUserId = userId)) {
                return@withContext Result.failure(IllegalStateException("This phone number is already used by another account."))
            }
            val pHash = hashPhone(cleanPhone)
            val now = nowIso()
            dbHelper.writableDatabase.execSQL(
                "UPDATE profiles SET phone_number = ?, phone_hash = ?, updated_at = ? WHERE id = ?",
                arrayOf(cleanPhone, pHash, now, userId)
            )
            Result.success(cleanPhone)
        }

    suspend fun setOrChangePassword(
        userId: String,
        currentPassword: String?,
        newPassword: String,
        keepSessionToken: String?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (newPassword.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
        }
        val db = dbHelper.writableDatabase
        val existingHash = db.rawQuery("SELECT password_hash FROM users WHERE id = ? LIMIT 1", arrayOf(userId))
            .use { if (it.moveToFirst()) it.getString(0) else null }

        val wasSet = existingHash.isNullOrBlank()
        if (!wasSet) {
            if (currentPassword.isNullOrBlank() || !CryptoUtils.verifyPassword(currentPassword, existingHash)) {
                return@withContext Result.failure(IllegalArgumentException("Current password is incorrect."))
            }
            if (CryptoUtils.verifyPassword(newPassword, existingHash)) {
                return@withContext Result.failure(IllegalArgumentException("New password must differ from current password."))
            }
        }

        val now = nowIso()
        db.execSQL(
            "UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?",
            arrayOf(CryptoUtils.hashPassword(newPassword), now, userId)
        )
        if (!wasSet) {
            revokeOtherSessions(userId, keepSessionToken)
        }
        Result.success(wasSet)
    }

    suspend fun verifyCurrentPassword(userId: String, password: String): Boolean =
        withContext(Dispatchers.IO) {
            val hash = dbHelper.readableDatabase
                .rawQuery("SELECT password_hash FROM users WHERE id = ? LIMIT 1", arrayOf(userId))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            CryptoUtils.verifyPassword(password, hash)
        }

    suspend fun updatePresence(userId: String, isOnline: Boolean) = withContext(Dispatchers.IO) {
        val now = nowIso()
        runCatching {
            dbHelper.writableDatabase.execSQL(
                "UPDATE profiles SET is_online = ?, last_seen = ? WHERE id = ?",
                arrayOf<Any>(if (isOnline) 1 else 0, now, userId)
            )
        }
    }

    // --- Social Handles (per user in app_settings) ---

    suspend fun getSocialHandles(userId: String): List<SocialHandleItem> =
        withContext(Dispatchers.IO) {
            val raw = dbHelper.readableDatabase
                .rawQuery("SELECT value FROM app_settings WHERE key = ? LIMIT 1", arrayOf("social_handles_$userId"))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            if (raw.isNullOrBlank()) return@withContext defaultSocialHandles()
            runCatching {
                val arr = JSONArray(raw)
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    SocialHandleItem(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        handle = o.optString("handle"),
                        url = o.optString("url"),
                        enabled = o.optBoolean("enabled", true)
                    )
                }
            }.getOrDefault(defaultSocialHandles())
        }

    suspend fun saveSocialHandles(userId: String, handles: List<SocialHandleItem>) =
        withContext(Dispatchers.IO) {
            val arr = JSONArray()
            handles.forEach { h ->
                arr.put(
                    JSONObject()
                        .put("id", h.id)
                        .put("name", h.name)
                        .put("handle", h.handle)
                        .put("url", h.url)
                        .put("enabled", h.enabled)
                )
            }
            val now = nowIso()
            dbHelper.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
                arrayOf("social_handles_$userId", arr.toString(), userId, now)
            )
        }

    // --- Warnings & Problem Reports & Account Deletion ---

    suspend fun listWarnings(userId: String): List<WarningItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<WarningItem>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, reason, rule_broken, acknowledged, created_at FROM user_warnings WHERE user_id = ? ORDER BY created_at DESC",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    WarningItem(
                        id = c.getString(0),
                        reason = c.getString(1),
                        ruleBroken = c.getString(2),
                        acknowledged = c.getInt(3) == 1,
                        createdAt = c.getString(4)
                    )
                )
            }
        }
        list
    }

    suspend fun submitProblemReport(userId: String, category: String, description: String): Result<String> =
        withContext(Dispatchers.IO) {
            val cleanDesc = description.trim()
            if (cleanDesc.length < 10) {
                return@withContext Result.failure(IllegalArgumentException("Please describe the problem (at least 10 characters)."))
            }
            val id = CryptoUtils.generateId("pr")
            val now = nowIso()
            val values = ContentValues().apply {
                put("id", id)
                put("user_id", userId)
                put("category", category)
                put("description", cleanDesc.take(3000))
                put("status", "submitted")
                put("created_at", now)
            }
            dbHelper.writableDatabase.insert("problem_reports", null, values)
            Result.success(id)
        }

    suspend fun scheduleAccountDeletion(userId: String): Result<String> = withContext(Dispatchers.IO) {
        val scheduledAt = isoPlusDays(30)
        val now = nowIso()
        val db = dbHelper.writableDatabase
        db.execSQL(
            "UPDATE users SET status = 'deactivated', scheduled_deletion_at = ?, updated_at = ? WHERE id = ?",
            arrayOf(scheduledAt, now, userId)
        )
        revokeOtherSessions(userId, keepToken = null)
        Result.success(scheduledAt)
    }

    // --- Best-effort Firestore Sync (exact collection schema) ---

    private suspend fun syncPrivateUserToFirestore(uid: String, email: String) {
        runCatching {
            val fs = FirebaseClient.getFirestore(context) ?: return@runCatching
            val doc = hashMapOf(
                "id" to uid,
                "email" to email,
                "role" to "user",
                "adminRole" to "none",
                "isVerified" to false,
                "status" to "active",
                "strikeCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            fs.collection(FirestoreCollections.USERS).document(uid)
                .collection(FirestoreCollections.USER_PRIVATE).document("info")
                .set(doc, SetOptions.merge()).await()
        }
    }

    private suspend fun syncPublicProfileToFirestore(
        uid: String,
        username: String,
        displayName: String,
        avatarUrl: String?,
        bio: String,
        gender: String,
        country: String,
        isPrivate: Boolean,
        phoneHash: String?
    ) {
        runCatching {
            val fs = FirebaseClient.getFirestore(context) ?: return@runCatching
            val profileDoc = mutableMapOf<String, Any>(
                "id" to uid,
                "username" to username,
                "displayName" to displayName,
                "bio" to bio.take(300),
                "gender" to gender,
                "country" to country,
                "isOnline" to true,
                "isPublic" to true,
                "isPrivate" to isPrivate,
                "lastSeen" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!avatarUrl.isNullOrBlank()) profileDoc["avatarUrl"] = avatarUrl
            fs.collection(FirestoreCollections.PUBLIC_PROFILES).document(uid).set(profileDoc, SetOptions.merge()).await()
            fs.collection(FirestoreCollections.USERNAMES).document(username).set(
                mapOf("uid" to uid, "username" to username, "createdAt" to FieldValue.serverTimestamp()),
                SetOptions.merge()
            ).await()
            if (!phoneHash.isNullOrBlank()) {
                fs.collection(FirestoreCollections.PHONE_CLAIMS).document(phoneHash).set(
                    mapOf("uid" to uid, "phoneHash" to phoneHash, "createdAt" to FieldValue.serverTimestamp()),
                    SetOptions.merge()
                ).await()
            }
        }
    }

    private fun parseIsoMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(iso)?.time ?: 0L
        }.getOrDefault(0L)
    }
}

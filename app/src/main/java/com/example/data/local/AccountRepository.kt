package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import com.example.chat.BannedWordsCheck
import com.example.config.ApiConfig
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.DeviceSessionItem
import com.example.data.model.PendingSignupVerification
import com.example.data.model.PendingVerificationMode
import com.example.data.model.SavedLoginHint
import com.example.data.model.SignupFormPayload
import com.example.data.model.SocialHandleItem
import com.example.data.model.StepUpEmailDispatch
import com.example.data.model.UserAccount
import com.example.data.model.UserProfile
import com.example.data.model.WarningItem
import com.example.data.model.defaultSocialHandles
import com.example.security.CryptoUtils
import com.example.security.KeyMaterial
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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
    private val bannedWords = BannedWordsCheck(context)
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
            val localFree = if (excludeUserId.isNullOrBlank()) {
                db.rawQuery("SELECT id FROM profiles WHERE LOWER(username) = ? LIMIT 1", arrayOf(clean))
            } else {
                db.rawQuery("SELECT id FROM profiles WHERE LOWER(username) = ? AND id != ? LIMIT 1", arrayOf(clean, excludeUserId))
            }.use { !it.moveToFirst() }
            if (!localFree) return@withContext false
            runCatching {
                val fs = FirebaseClient.getFirestore(context) ?: return@runCatching true
                val doc = fs.collection(FirestoreCollections.USERNAMES).document(clean).get().await()
                if (!doc.exists()) true
                else {
                    val owner = doc.getString("uid").orEmpty()
                    !excludeUserId.isNullOrBlank() && owner == excludeUserId
                }
            }.getOrDefault(true)
        }

    suspend fun suggestAvailableUsername(base: String): String = withContext(Dispatchers.IO) {
        val cleaned = base.lowercase()
            .replace(Regex("[^a-z0-9_]"), "")
            .trim('_')
            .ifBlank { "liveuser" }
            .take(24)
        val root = if (cleaned.length < 3) "${cleaned}_user" else cleaned
        if (isUsernameAvailable(root)) return@withContext root
        repeat(8) { idx ->
            val candidate = "${root.take(24)}_${(100..9999).random()}"
            if (idx >= 0 && isUsernameAvailable(candidate)) return@withContext candidate
        }
        "${root.take(18)}_${System.currentTimeMillis() % 100000}"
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

    // --- Server/Local Precheck + OTP & Email Link Verification (SMTP_DAILY_OTP_LIMIT = 250) ---

    suspend fun precheckSignup(payload: SignupFormPayload): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanEmail = payload.email.trim().lowercase()
        val cleanUser = payload.username.trim().lowercase()
        val cleanName = payload.displayName.trim()
        val cleanPhone = payload.phoneE164.replace("\\s+".toRegex(), "").trim()

        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (payload.password.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
        }
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Display name is required."))
        }
        if (!cleanUser.matches(Regex("^[a-z0-9_]{3,32}$"))) {
            return@withContext Result.failure(IllegalArgumentException("Username must be 3–32 characters (a-z, 0-9, _)."))
        }
        if (payload.age < 18 || payload.age > 120) {
            return@withContext Result.failure(IllegalArgumentException("You must be 18 or older to join LiveConnect."))
        }
        if (!cleanPhone.startsWith("+") || cleanPhone.drop(1).filter(Char::isDigit).length < 7) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid phone number with country dial code."))
        }
        val textToCheck = "$cleanName $cleanUser ${payload.bio}"
        if (bannedWords.inspect(textToCheck) is BannedWordsCheck.CheckResult.Blocked) {
            return@withContext Result.failure(IllegalArgumentException("Name, username, or bio contains a restricted word."))
        }
        val db = dbHelper.readableDatabase
        db.rawQuery("SELECT id FROM users WHERE LOWER(email) = ? LIMIT 1", arrayOf(cleanEmail)).use { c ->
            if (c.moveToFirst()) {
                return@withContext Result.failure(IllegalStateException("An account with this email already exists."))
            }
        }
        if (!isUsernameAvailable(cleanUser)) {
            return@withContext Result.failure(IllegalStateException("Username @$cleanUser is already taken. Try a suggestion."))
        }
        if (!isPhoneAvailable(cleanPhone)) {
            return@withContext Result.failure(IllegalStateException("This phone number is already linked to another account."))
        }
        // Check Firestore phone claim when reachable
        val pHash = hashPhone(cleanPhone)
        val phoneTakenRemote = runCatching {
            val fs = FirebaseClient.getFirestore(context) ?: return@runCatching false
            fs.collection(FirestoreCollections.PHONE_CLAIMS).document(pHash).get().await().exists()
        }.getOrDefault(false)
        if (phoneTakenRemote) {
            return@withContext Result.failure(IllegalStateException("This phone number is already registered."))
        }
        // Optional backend precheck when reachable
        runCatching {
            val body = JSONObject()
                .put("email", cleanEmail)
                .put("username", cleanUser)
                .put("displayName", cleanName)
                .put("phoneNumber", cleanPhone)
                .put("age", payload.age)
                .put("bio", payload.bio)
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/precheck"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 400 || resp.code == 409) {
                    val err = runCatching { JSONObject(resp.body?.string().orEmpty()).optString("error") }.getOrNull()
                    if (!err.isNullOrBlank()) return@withContext Result.failure(IllegalStateException(err))
                }
            }
        }
        Result.success(Unit)
    }

    suspend fun startEmailSignupVerification(
        email: String,
        password: String,
        profilePayload: SignupFormPayload? = null,
        dailyLimit: Int = 250
    ): Result<PendingSignupVerification> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        if (profilePayload != null) {
            val pre = precheckSignup(profilePayload)
            if (pre.isFailure) return@withContext Result.failure(pre.exceptionOrNull()!!)
        } else {
            if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid email address."))
            }
            if (password.length < 8) {
                return@withContext Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
            }
            dbHelper.readableDatabase.rawQuery("SELECT id FROM users WHERE LOWER(email) = ? LIMIT 1", arrayOf(cleanEmail)).use { c ->
                if (c.moveToFirst()) {
                    return@withContext Result.failure(IllegalStateException("An account with this email already exists."))
                }
            }
        }

        val db = dbHelper.writableDatabase
        val todayPrefix = nowIso().take(10)
        val sentToday = db.rawQuery(
            "SELECT COUNT(*) FROM user_otps WHERE created_at LIKE ?",
            arrayOf("$todayPrefix%")
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        var mode = if (sentToday >= dailyLimit) PendingVerificationMode.Link else PendingVerificationMode.Otp
        val otpCode = if (mode == PendingVerificationMode.Otp) {
            (100000..999999).random().toString()
        } else {
            CryptoUtils.generateToken().take(24)
        }
        val otpId = CryptoUtils.generateId("otp")
        val now = nowIso()
        val expiresAt = isoPlusMinutes(10)

        // Best-effort request to backend SMTP endpoint; if backend explicitly reports smtpConfigured=false or limitReached, switch to Link mode.
        runCatching {
            val payload = JSONObject()
                .put("email", cleanEmail)
                .put("mode", if (mode == PendingVerificationMode.Otp) "otp" else "link")
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/otp/send"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val j = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
                    if (j?.optString("mode") == "link" || j?.optBoolean("limitReached") == true) {
                        mode = PendingVerificationMode.Link
                    }
                }
            }
        }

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

        Result.success(
            PendingSignupVerification(
                email = cleanEmail,
                password = password,
                mode = mode,
                otpId = otpId,
                expiresAtMillis = System.currentTimeMillis() + 10 * 60_000L,
                dailyCountUsed = sentToday + 1,
                dailyLimit = dailyLimit,
                profilePayload = profilePayload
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
        val p = pending.profilePayload
        val cleanPhone = p?.phoneE164?.replace("\\s+".toRegex(), "")?.trim()
        val phoneHash = if (!cleanPhone.isNullOrBlank()) hashPhone(cleanPhone) else null

        db.beginTransaction()
        try {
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
            val userRow = db.insert("users", null, userValues)
            check(userRow != -1L) { "Could not create user account." }

            if (p != null) {
                val profValues = ContentValues().apply {
                    put("id", uid)
                    put("username", p.username.trim().lowercase())
                    put("display_name", p.displayName.trim())
                    put("avatar_url", p.avatarUrl)
                    put("bio", p.bio.trim().take(300))
                    put("gender", p.gender.trim())
                    put("country", p.country.trim())
                    put("email", pending.email)
                    put("phone_number", cleanPhone)
                    if (phoneHash != null) put("phone_hash", phoneHash)
                    put("age", p.age)
                    put("is_private", 0)
                    put("find_friends_enabled", 1)
                    put("use_my_location", 1)
                    put("is_online", 1)
                    put("is_verified", 0)
                    put("last_seen", now)
                    put("created_at", now)
                    put("updated_at", now)
                }
                val profRow = db.insert("profiles", null, profValues)
                check(profRow != -1L) { "Could not create profile record." }
            }
            db.setTransactionSuccessful()
        } catch (t: Throwable) {
            return@withContext Result.failure(t)
        } finally {
            db.endTransaction()
        }

        val sessionToken = createSession(uid)
        val account = getUserById(uid)!!
        syncPrivateUserToFirestore(uid, pending.email, cleanPhone, phoneHash, p?.age)
        if (p != null) {
            syncPublicProfileToFirestore(
                uid = uid,
                username = p.username.trim().lowercase(),
                displayName = p.displayName.trim(),
                avatarUrl = p.avatarUrl,
                bio = p.bio.trim(),
                gender = p.gender.trim(),
                country = p.country.trim(),
                isPrivate = false,
                phoneHash = phoneHash
            )
        }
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

    suspend fun loginWithPasskeyHintLookup(email: String): Result<UserAccount> = withContext(Dispatchers.IO) {
        val clean = email.trim().lowercase()
        if (clean.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No saved account email."))
        }
        val userId = dbHelper.readableDatabase.rawQuery(
            "SELECT id FROM users WHERE LOWER(email) = ? AND status != 'deactivated' LIMIT 1",
            arrayOf(clean)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
            ?: return@withContext Result.failure(IllegalArgumentException("Account not found on this device."))
        val account = getUserById(userId)
            ?: return@withContext Result.failure(IllegalStateException("Account record unavailable."))
        Result.success(account)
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
        restoreAuthoritativeProfileFromFirestore(targetUid)
        val account = getUserById(targetUid)!!
        Result.success(account to token)
    }

    // --- Password Reset & 2-Step Email OTP ---

    suspend fun requestPasswordReset(
        identifier: String,
        savedHint: SavedLoginHint? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val clean = identifier.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter your email or username first."))
        }
        val db = dbHelper.readableDatabase
        val resolvedEmail: String? = when {
            clean.contains("@") -> clean.lowercase()
            else -> {
                val uname = clean.lowercase().removePrefix("@")
                val fromDb = db.rawQuery(
                    "SELECT u.email FROM profiles p INNER JOIN users u ON u.id = p.id WHERE LOWER(p.username) = ? LIMIT 1",
                    arrayOf(uname)
                ).use { if (it.moveToFirst()) it.getString(0) else null }
                fromDb ?: if (savedHint != null && savedHint.username?.lowercase() == uname) savedHint.email else null
            }
        }
        if (resolvedEmail.isNullOrBlank()) {
            return@withContext Result.failure(IllegalArgumentException("No email found for \"$clean\". Try entering your email address."))
        }
        runCatching { Firebase.auth.sendPasswordResetEmail(resolvedEmail).await() }
        runCatching {
            val body = JSONObject().put("email", resolvedEmail).toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/forgot-password"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().close()
        }
        Result.success(resolvedEmail)
    }

    suspend fun sendTwoStepEmailCode(userId: String, email: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val otpCode = (100000..999999).random().toString()
        val otpId = CryptoUtils.generateId("2fa")
        val now = nowIso()
        val values = ContentValues().apply {
            put("id", otpId)
            put("email", cleanEmail)
            put("otp_code", CryptoUtils.sha256Hex(otpCode))
            put("type", "2fa:$userId")
            put("verified", 0)
            put("expires_at", isoPlusMinutes(10))
            put("created_at", now)
        }
        dbHelper.writableDatabase.insert("user_otps", null, values)
        runCatching {
            val body = JSONObject().put("userId", userId).put("email", cleanEmail).toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/2fa/send"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().close()
        }
        Result.success(otpId)
    }

    suspend fun verifyTwoStepEmailCode(userId: String, enteredCode: String): Boolean = withContext(Dispatchers.IO) {
        val clean = enteredCode.filter(Char::isDigit)
        if (clean.length != 6) return@withContext false
        val db = dbHelper.writableDatabase
        val row = db.rawQuery(
            "SELECT id, otp_code, expires_at, attempts FROM user_otps WHERE type = ? AND verified = 0 ORDER BY created_at DESC LIMIT 1",
            arrayOf("2fa:$userId")
        ).use { c ->
            if (!c.moveToFirst()) null
            else listOf(c.getString(0), c.getString(1), c.getString(2), c.getInt(3).toString())
        } ?: return@withContext false
        val otpId = row[0]
        if ((row[3].toIntOrNull() ?: 0) >= 5) return@withContext false
        db.execSQL("UPDATE user_otps SET attempts = attempts + 1 WHERE id = ?", arrayOf(otpId))
        val expMs = parseIsoMillis(row[2])
        if (expMs > 0 && System.currentTimeMillis() > expMs) return@withContext false
        val ok = CryptoUtils.constantTimeEquals(CryptoUtils.sha256Hex(clean), row[1])
        if (ok) db.execSQL("UPDATE user_otps SET verified = 1 WHERE id = ?", arrayOf(otpId))
        ok
    }

    suspend fun dispatchStepUpEmailChallenge(
        userId: String,
        email: String,
        purpose: String = "security_action",
        dailyLimit: Int = 250
    ): Result<StepUpEmailDispatch> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val db = dbHelper.writableDatabase
        val todayPrefix = nowIso().take(10)
        val sentToday = db.rawQuery(
            "SELECT COUNT(*) FROM user_otps WHERE created_at LIKE ?",
            arrayOf("$todayPrefix%")
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        var mode = if (sentToday >= dailyLimit) "link" else "otp"
        val now = nowIso()
        val expires = isoPlusMinutes(10)
        val challengeId = CryptoUtils.generateId("su")

        if (mode == "otp") {
            runCatching {
                val body = JSONObject()
                    .put("userId", userId)
                    .put("email", cleanEmail)
                    .put("purpose", purpose)
                    .toString()
                    .toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url(ApiConfig.endpoint(context, "/api/auth/2fa/send"))
                    .post(body)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val j = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
                        if (j?.optString("mode") == "link" || j?.optBoolean("limitReached") == true) {
                            mode = "link"
                        }
                    }
                }
            }
        }

        if (mode == "otp") {
            val otpCode = (100000..999999).random().toString()
            val values = ContentValues().apply {
                put("id", challengeId)
                put("email", cleanEmail)
                put("otp_code", CryptoUtils.sha256Hex(otpCode))
                put("type", "stepup:$userId:$purpose")
                put("verified", 0)
                put("expires_at", expires)
                put("created_at", now)
            }
            db.insert("user_otps", null, values)
        } else {
            val secretToken = CryptoUtils.generateToken()
            val values = ContentValues().apply {
                put("id", challengeId)
                put("user_id", userId)
                put("purpose", purpose)
                put("email", cleanEmail)
                put("secret_hash", CryptoUtils.sha256Hex(secretToken))
                put("verified", 0)
                put("expires_at", expires)
                put("created_at", now)
            }
            db.insert("step_up_link_challenges", null, values)
            runCatching {
                val body = JSONObject()
                    .put("challengeId", challengeId)
                    .put("userId", userId)
                    .put("email", cleanEmail)
                    .put("purpose", purpose)
                    .toString()
                    .toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url(ApiConfig.endpoint(context, "/api/auth/step-up/link"))
                    .post(body)
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }

        Result.success(
            StepUpEmailDispatch(
                challengeId = challengeId,
                mode = mode,
                email = cleanEmail,
                dailyCountUsed = sentToday + 1,
                dailyLimit = dailyLimit
            )
        )
    }

    suspend fun verifyStepUpEmailCode(userId: String, challengeId: String, enteredCode: String): Boolean =
        withContext(Dispatchers.IO) {
            val clean = enteredCode.filter(Char::isDigit)
            if (clean.length != 6) return@withContext false
            val db = dbHelper.writableDatabase
            val row = db.rawQuery(
                "SELECT otp_code, expires_at, attempts, type FROM user_otps WHERE id = ? AND verified = 0 LIMIT 1",
                arrayOf(challengeId)
            ).use { c ->
                if (!c.moveToFirst()) null
                else listOf(c.getString(0), c.getString(1), c.getInt(2).toString(), c.getString(3))
            } ?: return@withContext false

            if (!row[3].startsWith("stepup:$userId:")) return@withContext false
            if ((row[2].toIntOrNull() ?: 0) >= 5) return@withContext false
            db.execSQL("UPDATE user_otps SET attempts = attempts + 1 WHERE id = ?", arrayOf(challengeId))
            val expMs = parseIsoMillis(row[1])
            if (expMs > 0 && System.currentTimeMillis() > expMs) return@withContext false

            val remoteOk = runCatching {
                val body = JSONObject().put("userId", userId).put("code", clean)
                    .toString().toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url(ApiConfig.endpoint(context, "/api/auth/2fa/verify"))
                    .post(body)
                    .build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)

            val ok = remoteOk || CryptoUtils.constantTimeEquals(CryptoUtils.sha256Hex(clean), row[0])
            if (ok) db.execSQL("UPDATE user_otps SET verified = 1 WHERE id = ?", arrayOf(challengeId))
            ok
        }

    suspend fun verifyStepUpEmailLink(userId: String, challengeId: String): Boolean =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val row = db.rawQuery(
                "SELECT expires_at FROM step_up_link_challenges WHERE id = ? AND user_id = ? LIMIT 1",
                arrayOf(challengeId, userId)
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: return@withContext false

            val expMs = parseIsoMillis(row)
            if (expMs > 0 && System.currentTimeMillis() > expMs) return@withContext false
            db.execSQL(
                "UPDATE step_up_link_challenges SET verified = 1, verified_at = ? WHERE id = ? AND user_id = ?",
                arrayOf(nowIso(), challengeId, userId)
            )
            true
        }

    // --- Authoritative Firestore Profile Restore (for fresh SQLite / cross-device sync) ---

    suspend fun restoreAuthoritativeProfileFromFirestore(uid: String) = withContext(Dispatchers.IO) {
        runCatching {
            val fs = FirebaseClient.getFirestore(context) ?: return@runCatching
            val pubDoc = fs.collection(FirestoreCollections.PUBLIC_PROFILES).document(uid).get().await()
            val privDoc = fs.collection(FirestoreCollections.USERS).document(uid)
                .collection(FirestoreCollections.USER_PRIVATE).document("info").get().await()
            val db = dbHelper.writableDatabase
            val now = nowIso()

            if (privDoc.exists()) {
                val status = privDoc.getString("status")
                val banReason = privDoc.getString("banReason")
                val strikeCount = (privDoc.get("strikeCount") as? Number)?.toInt()
                val isVerified = privDoc.getBoolean("isVerified")
                val adminRole = privDoc.getString("adminRole")
                if (!status.isNullOrBlank()) {
                    db.execSQL(
                        "UPDATE users SET status = ?, ban_reason = COALESCE(?, ban_reason), strike_count = COALESCE(?, strike_count), is_verified = COALESCE(?, is_verified), admin_role = COALESCE(?, admin_role), updated_at = ? WHERE id = ?",
                        arrayOf<Any>(
                            status,
                            banReason ?: "",
                            strikeCount ?: 0,
                            if (isVerified == true) 1 else 0,
                            adminRole ?: "none",
                            now,
                            uid
                        )
                    )
                }
            }

            if (pubDoc.exists()) {
                val uname = pubDoc.getString("username").orEmpty().lowercase()
                val dName = pubDoc.getString("displayName").orEmpty()
                if (uname.isNotBlank() && dName.isNotBlank()) {
                    val existing = getProfileById(uid)
                    val email = privDoc.getString("email") ?: getUserById(uid)?.email.orEmpty()
                    val phone = privDoc.getString("phoneNumber") ?: existing?.phoneNumber
                    val phoneHash = privDoc.getString("phoneHash") ?: phone?.let { hashPhone(it) }
                    val age = (privDoc.get("age") as? Number)?.toInt() ?: existing?.age
                    val isVerified = pubDoc.getBoolean("isVerified") ?: privDoc.getBoolean("isVerified") ?: existing?.isVerified ?: false
                    val isPrivate = pubDoc.getBoolean("isPrivate") ?: existing?.isPrivate ?: false
                    val findFriends = pubDoc.getBoolean("findFriendsEnabled") ?: existing?.findFriendsEnabled ?: true
                    val useLoc = pubDoc.getBoolean("useMyLocation") ?: existing?.useMyLocation ?: true
                    val values = ContentValues().apply {
                        put("id", uid)
                        put("username", uname)
                        put("display_name", dName)
                        put("avatar_url", pubDoc.getString("avatarUrl") ?: existing?.avatarUrl)
                        put("bio", pubDoc.getString("bio") ?: existing?.bio.orEmpty())
                        put("gender", pubDoc.getString("gender") ?: existing?.gender)
                        put("country", pubDoc.getString("country") ?: existing?.country)
                        put("email", email)
                        put("phone_number", phone)
                        if (!phoneHash.isNullOrBlank()) put("phone_hash", phoneHash)
                        if (age != null) put("age", age)
                        put("is_private", if (isPrivate) 1 else 0)
                        put("find_friends_enabled", if (findFriends) 1 else 0)
                        put("use_my_location", if (useLoc) 1 else 0)
                        put("is_verified", if (isVerified) 1 else 0)
                        put("is_online", 1)
                        put("last_seen", now)
                        put("created_at", existing?.createdAt?.ifBlank { now } ?: now)
                        put("updated_at", now)
                    }
                    db.insertWithOnConflict("profiles", null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                    val bubble = pubDoc.getString("chatBubbleStyle") ?: pubDoc.getString("bubbleStyle")
                    if (!bubble.isNullOrBlank()) {
                        db.execSQL(
                            "INSERT OR REPLACE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
                            arrayOf("chat_bubble_style_$uid", bubble, uid, now)
                        )
                    }
                }
            }
        }
    }

    // --- Sessions & Devices ---

    fun createSession(userId: String): String {
        val db = dbHelper.writableDatabase
        val token = CryptoUtils.generateToken()
        val now = nowIso()
        val expires = isoPlusDays(30)
        val country = db.rawQuery("SELECT country FROM profiles WHERE id = ? LIMIT 1", arrayOf(userId))
            .use { if (it.moveToFirst()) it.getString(0) else null }
        val values = ContentValues().apply {
            put("token", token)
            put("user_id", userId)
            put("expires_at", expires)
            put("created_at", now)
            put("token_scope", "full")
            put("device_id", "${Build.BOARD}_${Build.HARDWARE}".take(48))
            put("device_name", deviceLabel())
            put("platform", "Android ${Build.VERSION.RELEASE}")
            if (!country.isNullOrBlank()) put("city", country)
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

        val sessRow = db.rawQuery(
            "SELECT user_id, expires_at, created_at FROM sessions WHERE token = ? LIMIT 1",
            arrayOf(token)
        ).use { c ->
            if (!c.moveToFirst()) null
            else Triple(c.getString(0), c.getString(1), c.getString(2))
        } ?: return@withContext null

        val exp = parseIsoMillis(sessRow.second)
        if (exp > 0 && exp <= System.currentTimeMillis()) return@withContext null

        val forceLogoutAfter = db.rawQuery(
            "SELECT force_logout_after FROM users WHERE id = ? LIMIT 1",
            arrayOf(sessRow.first)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val forceMs = parseIsoMillis(forceLogoutAfter)
        val createdMs = parseIsoMillis(sessRow.third)
        if (forceMs > 0 && createdMs > 0 && createdMs < forceMs) {
            return@withContext null
        }

        getUserById(sessRow.first)
    }

    suspend fun listDevices(userId: String, currentToken: String?): List<DeviceSessionItem> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.readableDatabase
            val forceLogoutAfter = db.rawQuery(
                "SELECT force_logout_after FROM users WHERE id = ? LIMIT 1",
                arrayOf(userId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }
            val forceMs = parseIsoMillis(forceLogoutAfter)

            val out = mutableListOf<DeviceSessionItem>()
            db.rawQuery(
                "SELECT token, device_name, platform, last_active_at, created_at, city, ip FROM sessions WHERE user_id = ? ORDER BY last_active_at DESC, created_at DESC",
                arrayOf(userId)
            ).use { c ->
                while (c.moveToNext()) {
                    val tok = c.getString(0)
                    val created = c.getString(4) ?: ""
                    val createdMs = parseIsoMillis(created)
                    if (tok != currentToken && forceMs > 0 && createdMs > 0 && createdMs < forceMs) continue
                    val city = c.getString(5).orEmpty().trim()
                    val ip = c.getString(6).orEmpty().trim()
                    val loc = listOf(city, ip).filter { it.isNotBlank() }.joinToString(" · ")
                    out.add(
                        DeviceSessionItem(
                            token = tok,
                            deviceName = c.getString(1) ?: "Android device",
                            platform = c.getString(2) ?: "Android",
                            lastActiveAt = c.getString(3) ?: created,
                            createdAt = created,
                            isCurrent = tok == currentToken,
                            locationLabel = loc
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
        runCatching {
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/sessions/revoke-others"))
                .post(JSONObject().put("userId", userId).toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().close()
        }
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
        val cleanBio = bio.trim().take(300)
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Display name is required."))
        }
        if (!cleanUser.matches(Regex("^[a-z0-9_]{3,32}$"))) {
            return@withContext Result.failure(IllegalArgumentException("Username must be 3–32 characters (a-z, 0-9, _)."))
        }
        if (bannedWords.inspect("$cleanName $cleanUser $cleanBio") is BannedWordsCheck.CheckResult.Blocked) {
            return@withContext Result.failure(IllegalArgumentException("Display name, username, or bio contains a restricted word."))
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
        val oldUsername = existing?.username?.lowercase().orEmpty()
        val resolvedAvatar: String? = when {
            avatarUrl == null -> existing?.avatarUrl
            avatarUrl.isBlank() -> null
            else -> avatarUrl
        }
        val now = nowIso()
        val phoneHash = if (!cleanPhone.isNullOrBlank()) hashPhone(cleanPhone) else null
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("id", userId)
            put("username", cleanUser)
            put("display_name", cleanName)
            if (resolvedAvatar != null) put("avatar_url", resolvedAvatar) else putNull("avatar_url")
            put("bio", cleanBio)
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

        if (oldUsername.isNotBlank() && oldUsername != cleanUser) {
            runCatching {
                val fs = FirebaseClient.getFirestore(context)
                fs?.collection(FirestoreCollections.USERNAMES)?.document(oldUsername)?.delete()?.await()
            }
        }
        syncPublicProfileToFirestore(userId, cleanUser, cleanName, resolvedAvatar, cleanBio, gender, country, existing?.isPrivate == true, phoneHash)
        if (resolvedAvatar == null) {
            runCatching {
                val fs = FirebaseClient.getFirestore(context)
                fs?.collection(FirestoreCollections.PUBLIC_PROFILES)?.document(userId)
                    ?.update("avatarUrl", FieldValue.delete())?.await()
            }
        }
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
        runCatching {
            if (Firebase.auth.currentUser?.uid == userId) {
                val fs = FirebaseClient.getFirestore(context)
                fs?.collection(FirestoreCollections.PUBLIC_PROFILES)?.document(userId)?.update(
                    mapOf(
                        "isPrivate" to isPrivate,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )?.await()
            }
        }
        runCatching {
            val body = JSONObject()
                .put("userId", userId)
                .put("isPrivate", isPrivate)
                .put("findFriendsEnabled", findFriends)
                .put("useMyLocation", useMyLocation)
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/users/privacy"))
                .patch(body)
                .build()
            httpClient.newCall(req).execute().close()
        }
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
        db.execSQL(
            """INSERT INTO user_security (user_id, two_step_enabled, updated_at, password_updated_at)
               VALUES (?, 0, ?, ?)
               ON CONFLICT(user_id) DO UPDATE SET password_updated_at = excluded.password_updated_at, updated_at = excluded.updated_at""",
            arrayOf(userId, now, now)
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
        val fs = FirebaseClient.getFirestore(context)
        val fbUid = Firebase.auth.currentUser?.uid
        if (fs != null && fbUid == userId) {
            runCatching {
                fs.collection(FirestoreCollections.PUBLIC_PROFILES)
                    .document(userId)
                    .update(
                        mapOf(
                            "isOnline" to isOnline,
                            "lastSeen" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }
        }
        val apiClient = com.example.data.remote.CallsAndNotificationsApiClient(context) { null }
        if (isOnline) apiClient.sendPresenceHeartbeat() else apiClient.sendPresenceOffline()
    }

    suspend fun upsertPublicProfilePresence(
        id: String,
        username: String,
        displayName: String,
        avatarUrl: String?,
        bio: String,
        gender: String?,
        country: String?,
        isOnline: Boolean,
        isVerified: Boolean,
        isPrivate: Boolean,
        lastSeenIso: String,
        createdAtIso: String,
        updatedAtIso: String
    ) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val existing = db.rawQuery("SELECT id FROM profiles WHERE id = ?", arrayOf(id)).use { it.moveToFirst() }
        if (!existing) {
            db.execSQL(
                """INSERT OR IGNORE INTO profiles
                   (id, username, display_name, avatar_url, bio, gender, country, is_online, is_verified, is_private, find_friends_enabled, last_seen, created_at, updated_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)""",
                arrayOf<Any>(
                    id, username, displayName, avatarUrl.orEmpty(), bio,
                    gender.orEmpty(), country.orEmpty(),
                    if (isOnline) 1 else 0, if (isVerified) 1 else 0, if (isPrivate) 1 else 0,
                    lastSeenIso, createdAtIso, updatedAtIso
                )
            )
        } else {
            db.execSQL(
                """UPDATE profiles SET display_name = ?, username = ?, avatar_url = COALESCE(NULLIF(?, ''), avatar_url),
                   bio = ?, gender = COALESCE(NULLIF(?, ''), gender), country = COALESCE(NULLIF(?, ''), country),
                   is_online = ?, is_verified = ?, is_private = ?, last_seen = ?, updated_at = ?
                   WHERE id = ?""",
                arrayOf<Any>(
                    displayName, username, avatarUrl.orEmpty(), bio,
                    gender.orEmpty(), country.orEmpty(),
                    if (isOnline) 1 else 0, if (isVerified) 1 else 0, if (isPrivate) 1 else 0,
                    lastSeenIso, updatedAtIso, id
                )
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

    private suspend fun syncPrivateUserToFirestore(
        uid: String,
        email: String,
        phoneNumber: String? = null,
        phoneHash: String? = null,
        age: Int? = null
    ) {
        runCatching {
            val fs = FirebaseClient.getFirestore(context) ?: return@runCatching
            val doc = hashMapOf<String, Any>(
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
            if (!phoneNumber.isNullOrBlank()) doc["phoneNumber"] = phoneNumber
            if (!phoneHash.isNullOrBlank()) doc["phoneHash"] = phoneHash
            if (age != null) doc["age"] = age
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

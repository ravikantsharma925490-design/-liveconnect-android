package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.config.ApiConfig
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.model.PasskeyItem
import com.example.data.model.SecurityAlertItem
import com.example.data.model.TwoStepState
import com.example.security.CryptoUtils
import com.example.security.KeyMaterial
import com.example.security.PasskeyAssertionResult
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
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
 * Manages Security Alerts, Passkeys, WebAuthn Challenges, 2-Step Verification (Google/Email/Password/TOTP
 * with AES-256-GCM encrypted secrets), single-use HMAC-SHA256 Backup Codes, and owner-only Firestore
 * security vault sync (`users/{uid}/security/two_step` and `users/{uid}/security/credentials`).
 */
class SecurityRepository(private val context: Context) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date())

    private fun deviceLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android device" }

    // --- Security Alerts ---

    suspend fun recordAlert(
        userId: String,
        type: String,
        title: String,
        detail: String
    ) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("id", CryptoUtils.generateId("sa"))
            put("user_id", userId)
            put("type", type)
            put("title", title)
            put("detail", detail)
            put("device_label", deviceLabel())
            put("created_at", nowIso())
        }
        dbHelper.writableDatabase.insert("security_alerts", null, values)
    }

    suspend fun listAlerts(userId: String): List<SecurityAlertItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<SecurityAlertItem>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, type, title, detail, device_label, created_at, read_at FROM security_alerts WHERE user_id = ? ORDER BY created_at DESC LIMIT 100",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SecurityAlertItem(
                        id = c.getString(0),
                        type = c.getString(1),
                        title = c.getString(2),
                        detail = c.getString(3) ?: "",
                        deviceLabel = c.getString(4) ?: "Android device",
                        createdAt = c.getString(5),
                        isRead = !c.getString(6).isNullOrBlank()
                    )
                )
            }
        }
        list
    }

    suspend fun markAllAlertsRead(userId: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "UPDATE security_alerts SET read_at = ? WHERE user_id = ? AND read_at IS NULL",
            arrayOf(nowIso(), userId)
        )
    }

    // --- 2-Step Verification (never disables itself automatically) ---

    suspend fun getTwoStepState(userId: String): TwoStepState = withContext(Dispatchers.IO) {
        val db = dbHelper.readableDatabase
        val row = db.rawQuery(
            "SELECT two_step_enabled, two_step_method, totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1",
            arrayOf(userId)
        ).use { c ->
            if (!c.moveToFirst()) null
            else Triple(c.getInt(0) == 1, c.getString(1) ?: "email", !c.getString(2).isNullOrBlank())
        }
        val unusedCodes = db.rawQuery(
            "SELECT COUNT(*) FROM backup_codes WHERE user_id = ? AND used_at IS NULL",
            arrayOf(userId)
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        TwoStepState(
            enabled = row?.first ?: false,
            method = row?.second ?: "email",
            hasTotpSecret = row?.third ?: false,
            unusedBackupCodesCount = unusedCodes
        )
    }

    suspend fun enableTwoStep(
        userId: String,
        method: String,
        totpSecretPlain: String? = null
    ): TwoStepState = withContext(Dispatchers.IO) {
        val safeMethod = if (method in listOf("google", "email", "password", "totp")) method else "email"
        val encSecret = if (safeMethod == "totp" && !totpSecretPlain.isNullOrBlank()) {
            CryptoUtils.encryptAesGcm(totpSecretPlain, KeyMaterial.totpAesKey(context))
        } else null
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            """INSERT INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at)
               VALUES (?, 1, ?, ?, ?)
               ON CONFLICT(user_id) DO UPDATE SET
                 two_step_enabled = 1,
                 two_step_method = excluded.two_step_method,
                 totp_secret_enc = COALESCE(excluded.totp_secret_enc, user_security.totp_secret_enc),
                 updated_at = excluded.updated_at""",
            arrayOf(userId, safeMethod, encSecret, now)
        )
        recordAlert(
            userId = userId,
            type = "two_step_on",
            title = "2-Step Verification turned on",
            detail = "Method: ${safeMethod.uppercase()}"
        )
        syncTwoStepToFirestore(userId)
        getTwoStepState(userId)
    }

    suspend fun disableTwoStep(userId: String): TwoStepState = withContext(Dispatchers.IO) {
        val now = nowIso()
        dbHelper.writableDatabase.execSQL(
            """INSERT INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, updated_at)
               VALUES (?, 0, NULL, NULL, ?)
               ON CONFLICT(user_id) DO UPDATE SET
                 two_step_enabled = 0,
                 two_step_method = NULL,
                 totp_secret_enc = NULL,
                 updated_at = excluded.updated_at""",
            arrayOf(userId, now)
        )
        recordAlert(
            userId = userId,
            type = "two_step_off",
            title = "2-Step Verification turned off",
            detail = "Disabled manually after step-up confirmation."
        )
        syncTwoStepToFirestore(userId)
        getTwoStepState(userId)
    }

    suspend fun verifyTotpForUser(userId: String, code: String): Boolean = withContext(Dispatchers.IO) {
        val enc = dbHelper.readableDatabase.rawQuery(
            "SELECT totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1",
            arrayOf(userId)
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val plain = CryptoUtils.decryptAesGcm(enc, KeyMaterial.totpAesKey(context)) ?: return@withContext false
        CryptoUtils.verifyTotpCode(plain, code)
    }

    // --- Backup Codes (10 single-use codes, HMAC-SHA256 hashed only) ---

    suspend fun regenerateBackupCodes(userId: String): List<String> = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val codes = CryptoUtils.generateBackupCodes(10)
        val secret = KeyMaterial.phoneHmacSecret(context)
        val now = nowIso()
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM backup_codes WHERE user_id = ?", arrayOf(userId))
            for (code in codes) {
                val clean = code.replace("-", "").uppercase()
                val hash = CryptoUtils.hmacSha256Hex("$userId:$clean", secret)
                val values = ContentValues().apply {
                    put("id", CryptoUtils.generateId("bc"))
                    put("user_id", userId)
                    put("code_hash", hash)
                    put("created_at", now)
                }
                db.insert("backup_codes", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        recordAlert(
            userId = userId,
            type = "backup_codes_regenerated",
            title = "Backup codes regenerated",
            detail = "10 new single-use backup codes were generated. Previous codes no longer work."
        )
        syncTwoStepToFirestore(userId)
        codes
    }

    suspend fun consumeBackupCode(userId: String, enteredCode: String): Boolean = withContext(Dispatchers.IO) {
        val clean = enteredCode.replace("-", "").replace(" ", "").uppercase()
        if (clean.length != 8) return@withContext false
        val secret = KeyMaterial.phoneHmacSecret(context)
        val targetHash = CryptoUtils.hmacSha256Hex("$userId:$clean", secret)
        val db = dbHelper.writableDatabase
        val matchedId = db.rawQuery(
            "SELECT id, code_hash FROM backup_codes WHERE user_id = ? AND used_at IS NULL",
            arrayOf(userId)
        ).use { c ->
            var found: String? = null
            while (c.moveToNext()) {
                if (CryptoUtils.constantTimeEquals(c.getString(1), targetHash)) {
                    found = c.getString(0)
                    break
                }
            }
            found
        } ?: return@withContext false

        db.execSQL("UPDATE backup_codes SET used_at = ? WHERE id = ?", arrayOf(nowIso(), matchedId))
        syncTwoStepToFirestore(userId)
        true
    }

    // --- Passkeys (passkeys & webauthn_challenges tables + ECDSA challenge signing) ---

    suspend fun listPasskeys(userId: String): List<PasskeyItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<PasskeyItem>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, credential_id, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY created_at DESC",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PasskeyItem(
                        id = c.getString(0),
                        credentialId = c.getString(1),
                        name = c.getString(2),
                        createdAt = c.getString(3),
                        lastUsedAt = c.getString(4)
                    )
                )
            }
        }
        out
    }

    suspend fun createPasskeyChallenge(userId: String?, type: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            val now = nowIso()
            val challengeId = CryptoUtils.generateId("ch")
            val challenge = CryptoUtils.generateToken()
            db.execSQL(
                "INSERT INTO webauthn_challenges (id, user_id, challenge, type, expires_at, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf(challengeId, userId, challenge, type, now, now)
            )
            challengeId to challenge
        }

    suspend fun addPasskey(
        userId: String,
        name: String,
        challengeId: String? = null,
        assertion: PasskeyAssertionResult? = null
    ): PasskeyItem = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        val id = CryptoUtils.generateId("pk")
        val credId = CryptoUtils.generateToken()
        val publicKey = assertion?.publicKeyB64 ?: CryptoUtils.sha256Hex("pk:$userId:$credId")
        val transports = assertion?.transports ?: "internal,hybrid"
        val cleanName = name.trim().ifBlank { "${deviceLabel()} Passkey" }.take(64)
        val values = ContentValues().apply {
            put("id", id)
            put("user_id", userId)
            put("credential_id", credId)
            put("public_key", publicKey)
            put("counter", 0)
            put("transports", transports)
            put("name", cleanName)
            put("created_at", now)
        }
        db.insert("passkeys", null, values)
        if (!challengeId.isNullOrBlank()) {
            db.execSQL("DELETE FROM webauthn_challenges WHERE id = ?", arrayOf(challengeId))
        }
        runCatching {
            val body = JSONObject()
                .put("userId", userId)
                .put("credentialId", credId)
                .put("publicKey", publicKey)
                .put("name", cleanName)
                .put("transports", transports)
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/auth/passkey/register/verify"))
                .post(body)
                .build()
            httpClient.newCall(req).execute().close()
        }
        db.execSQL(
            """INSERT INTO user_security (user_id, two_step_enabled, updated_at, passkeys_updated_at)
               VALUES (?, 0, ?, ?)
               ON CONFLICT(user_id) DO UPDATE SET passkeys_updated_at = excluded.passkeys_updated_at, updated_at = excluded.updated_at""",
            arrayOf(userId, now, now)
        )
        recordAlert(
            userId = userId,
            type = "passkey_added",
            title = "Passkey added",
            detail = "Registered \"$cleanName\""
        )
        syncCredentialsToFirestore(userId)
        PasskeyItem(id = id, credentialId = credId, name = cleanName, createdAt = now, lastUsedAt = null)
    }

    suspend fun markPasskeyUsed(userId: String, passkeyId: String, challengeId: String?) = withContext(Dispatchers.IO) {
        val now = nowIso()
        val db = dbHelper.writableDatabase
        db.execSQL(
            "UPDATE passkeys SET last_used_at = ?, counter = counter + 1 WHERE id = ? AND user_id = ?",
            arrayOf(now, passkeyId, userId)
        )
        if (!challengeId.isNullOrBlank()) {
            db.execSQL("DELETE FROM webauthn_challenges WHERE id = ?", arrayOf(challengeId))
        }
        syncCredentialsToFirestore(userId)
    }

    suspend fun renamePasskey(userId: String, passkeyId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().take(64)
        if (clean.isEmpty()) return@withContext
        dbHelper.writableDatabase.execSQL(
            "UPDATE passkeys SET name = ? WHERE id = ? AND user_id = ?",
            arrayOf(clean, passkeyId, userId)
        )
        syncCredentialsToFirestore(userId)
    }

    suspend fun removePasskey(userId: String, passkeyId: String, label: String) = withContext(Dispatchers.IO) {
        dbHelper.writableDatabase.execSQL(
            "DELETE FROM passkeys WHERE id = ? AND user_id = ?",
            arrayOf(passkeyId, userId)
        )
        recordAlert(
            userId = userId,
            type = "passkey_removed",
            title = "Passkey removed",
            detail = "Removed \"$label\""
        )
        syncCredentialsToFirestore(userId)
    }

    // --- Owner-Only Firestore Security Vault (`users/{uid}/security/{two_step|credentials}`) ---

    suspend fun syncTwoStepToFirestore(userId: String) = withContext(Dispatchers.IO) {
        try {
            if (Firebase.auth.currentUser?.uid != userId) return@withContext
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            val db = dbHelper.readableDatabase
            val row = db.rawQuery(
                "SELECT two_step_enabled, two_step_method, totp_secret_enc FROM user_security WHERE user_id = ? LIMIT 1",
                arrayOf(userId)
            ).use { c ->
                if (!c.moveToFirst()) null
                else Triple(c.getInt(0) == 1, c.getString(1), c.getString(2))
            }
            val hashes = mutableListOf<String>()
            db.rawQuery(
                "SELECT code_hash FROM backup_codes WHERE user_id = ? AND used_at IS NULL LIMIT 10",
                arrayOf(userId)
            ).use { c ->
                while (c.moveToNext()) {
                    val h = c.getString(0)
                    if (!h.isNullOrBlank()) hashes.add(h)
                }
            }

            val payload = hashMapOf<String, Any>(
                "userId" to userId,
                "enabled" to (row?.first ?: false),
                "backupCodeHashes" to hashes,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val method = row?.second
            if (!method.isNullOrBlank() && method in listOf("google", "email", "password", "totp")) {
                payload["method"] = method
            }
            val totpEnc = row?.third
            if (!totpEnc.isNullOrBlank() && totpEnc.length <= 512) {
                payload["totpSecretEnc"] = totpEnc
            }

            fs.collection(FirestoreCollections.USERS)
                .document(userId)
                .collection(FirestoreCollections.USER_SECURITY)
                .document("two_step")
                .set(payload)
                .await()

            dbHelper.writableDatabase.execSQL(
                "UPDATE user_security SET cloud_synced_at = ? WHERE user_id = ?",
                arrayOf(nowIso(), userId)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("SecurityRepo", "syncTwoStepToFirestore skipped: ${t.message}")
        }
    }

    suspend fun syncCredentialsToFirestore(userId: String) = withContext(Dispatchers.IO) {
        try {
            if (Firebase.auth.currentUser?.uid != userId) return@withContext
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            val db = dbHelper.readableDatabase

            val passwordHash = db.rawQuery(
                "SELECT password_hash FROM users WHERE id = ? LIMIT 1",
                arrayOf(userId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }

            val passwordUpdatedAt = db.rawQuery(
                "SELECT password_updated_at FROM user_security WHERE user_id = ? LIMIT 1",
                arrayOf(userId)
            ).use { if (it.moveToFirst()) it.getString(0) else null }

            val arr = JSONArray()
            var count = 0
            db.rawQuery(
                "SELECT id, credential_id, public_key, counter, transports, name, created_at, last_used_at FROM passkeys WHERE user_id = ? ORDER BY created_at DESC LIMIT 20",
                arrayOf(userId)
            ).use { c ->
                while (c.moveToNext()) {
                    count++
                    arr.put(
                        JSONObject()
                            .put("id", c.getString(0))
                            .put("credentialId", c.getString(1))
                            .put("publicKey", c.getString(2))
                            .put("counter", c.getInt(3))
                            .put("transports", c.getString(4) ?: "internal")
                            .put("name", c.getString(5))
                            .put("createdAt", c.getString(6))
                            .apply {
                                val lu = c.getString(7)
                                if (!lu.isNullOrBlank()) put("lastUsedAt", lu)
                            }
                    )
                }
            }

            val aesKey = KeyMaterial.totpAesKey(context)
            val payload = hashMapOf<String, Any>(
                "userId" to userId,
                "passkeysCount" to count.coerceIn(0, 20),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!passwordHash.isNullOrBlank()) {
                val encPw = CryptoUtils.encryptAesGcm(passwordHash, aesKey)
                if (encPw.length <= 1024) payload["passwordHashEnc"] = encPw
            }
            if (!passwordUpdatedAt.isNullOrBlank()) {
                payload["passwordUpdatedAt"] = passwordUpdatedAt.take(64)
            }
            if (count > 0) {
                val encPk = CryptoUtils.encryptAesGcm(arr.toString(), aesKey)
                if (encPk.length <= 16384) payload["passkeysEnc"] = encPk
            }

            fs.collection(FirestoreCollections.USERS)
                .document(userId)
                .collection(FirestoreCollections.USER_SECURITY)
                .document("credentials")
                .set(payload)
                .await()

            dbHelper.writableDatabase.execSQL(
                """INSERT INTO user_security (user_id, two_step_enabled, updated_at, credentials_cloud_synced_at)
                   VALUES (?, 0, ?, ?)
                   ON CONFLICT(user_id) DO UPDATE SET credentials_cloud_synced_at = excluded.credentials_cloud_synced_at""",
                arrayOf(userId, nowIso(), nowIso())
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("SecurityRepo", "syncCredentialsToFirestore skipped: ${t.message}")
        }
    }

    suspend fun restoreSecurityFromFirestore(userId: String) = withContext(Dispatchers.IO) {
        try {
            if (Firebase.auth.currentUser?.uid != userId) return@withContext
            val fs = FirebaseClient.getFirestore(context) ?: return@withContext
            val secRef = fs.collection(FirestoreCollections.USERS)
                .document(userId)
                .collection(FirestoreCollections.USER_SECURITY)
            val twoStepDoc = secRef.document("two_step").get().await()
            val credsDoc = secRef.document("credentials").get().await()
            val db = dbHelper.writableDatabase
            val now = nowIso()

            if (twoStepDoc.exists()) {
                val enabled = twoStepDoc.getBoolean("enabled") == true
                val method = twoStepDoc.getString("method")
                val totpEnc = twoStepDoc.getString("totpSecretEnc")
                db.execSQL(
                    """INSERT INTO user_security (user_id, two_step_enabled, two_step_method, totp_secret_enc, cloud_synced_at, updated_at)
                       VALUES (?, ?, ?, ?, ?, ?)
                       ON CONFLICT(user_id) DO UPDATE SET
                         two_step_enabled = excluded.two_step_enabled,
                         two_step_method = excluded.two_step_method,
                         totp_secret_enc = COALESCE(excluded.totp_secret_enc, user_security.totp_secret_enc),
                         cloud_synced_at = excluded.cloud_synced_at,
                         updated_at = excluded.updated_at""",
                    arrayOf<Any?>(userId, if (enabled) 1 else 0, method, totpEnc, now, now)
                )
                val remoteHashes = (twoStepDoc.get("backupCodeHashes") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val localActiveHashes = db.rawQuery(
                    "SELECT COUNT(*) FROM backup_codes WHERE user_id = ? AND used_at IS NULL",
                    arrayOf(userId)
                ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
                if (remoteHashes.isNotEmpty() && localActiveHashes == 0) {
                    db.beginTransaction()
                    try {
                        db.execSQL("DELETE FROM backup_codes WHERE user_id = ?", arrayOf(userId))
                        remoteHashes.forEach { hash ->
                            val cv = ContentValues().apply {
                                put("id", CryptoUtils.generateId("bc"))
                                put("user_id", userId)
                                put("code_hash", hash)
                                put("created_at", now)
                            }
                            db.insert("backup_codes", null, cv)
                        }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
            }

            if (credsDoc.exists()) {
                val aesKey = KeyMaterial.totpAesKey(context)
                val pwEnc = credsDoc.getString("passwordHashEnc")
                val decPwHash = CryptoUtils.decryptAesGcm(pwEnc, aesKey)
                if (!decPwHash.isNullOrBlank()) {
                    val localPw = db.rawQuery("SELECT password_hash FROM users WHERE id = ? LIMIT 1", arrayOf(userId))
                        .use { if (it.moveToFirst()) it.getString(0) else null }
                    if (localPw.isNullOrBlank()) {
                        db.execSQL("UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?", arrayOf(decPwHash, now, userId))
                    }
                }
                val pkEnc = credsDoc.getString("passkeysEnc")
                val pkJson = CryptoUtils.decryptAesGcm(pkEnc, aesKey)
                if (!pkJson.isNullOrBlank()) {
                    runCatching {
                        val arr = JSONArray(pkJson)
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val pkId = o.optString("id")
                            val credId = o.optString("credentialId")
                            val pkName = o.optString("name")
                            if (pkId.isNotBlank() && credId.isNotBlank()) {
                                val cv = ContentValues().apply {
                                    put("id", pkId)
                                    put("user_id", userId)
                                    put("credential_id", credId)
                                    put("public_key", o.optString("publicKey"))
                                    put("counter", o.optInt("counter", 0))
                                    put("transports", o.optString("transports", "internal"))
                                    put("name", pkName.ifBlank { "Saved Passkey" })
                                    put("created_at", o.optString("createdAt", now))
                                    val lu = o.optString("lastUsedAt")
                                    if (lu.isNotBlank()) put("last_used_at", lu)
                                }
                                db.insertWithOnConflict("passkeys", null, cv, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
                            }
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("SecurityRepo", "restoreSecurityFromFirestore skipped: ${t.message}")
        }
    }
}

package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import com.example.data.model.PasskeyItem
import com.example.data.model.SecurityAlertItem
import com.example.data.model.TwoStepState
import com.example.security.CryptoUtils
import com.example.security.KeyMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Manages Security Alerts, Passkeys, WebAuthn Challenges, 2-Step Verification (Email/Password/TOTP with AES-256-GCM),
 * and single-use HMAC-SHA256 Backup Codes in liveconnect.db.
 */
class SecurityRepository(private val context: Context) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)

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
        val safeMethod = if (method in listOf("email", "password", "totp")) method else "email"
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
            detail = "Disabled manually after confirmation."
        )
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
        true
    }

    // --- Passkeys (passkeys & webauthn_challenges tables) ---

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

    suspend fun addPasskey(userId: String, name: String): PasskeyItem = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val now = nowIso()
        val challengeId = CryptoUtils.generateId("ch")
        val challenge = CryptoUtils.generateToken()
        db.execSQL(
            "INSERT INTO webauthn_challenges (id, user_id, challenge, type, expires_at, created_at) VALUES (?, ?, ?, 'register', ?, ?)",
            arrayOf(challengeId, userId, challenge, now, now)
        )
        val id = CryptoUtils.generateId("pk")
        val credId = CryptoUtils.generateToken()
        val publicKey = CryptoUtils.sha256Hex("pk:$userId:$credId")
        val cleanName = name.trim().ifBlank { "${deviceLabel()} Passkey" }.take(64)
        val values = ContentValues().apply {
            put("id", id)
            put("user_id", userId)
            put("credential_id", credId)
            put("public_key", publicKey)
            put("counter", 0)
            put("transports", "internal,hybrid")
            put("name", cleanName)
            put("created_at", now)
        }
        db.insert("passkeys", null, values)
        db.execSQL("DELETE FROM webauthn_challenges WHERE id = ?", arrayOf(challengeId))
        recordAlert(
            userId = userId,
            type = "passkey_added",
            title = "Passkey added",
            detail = "Registered \"$cleanName\""
        )
        PasskeyItem(id = id, credentialId = credId, name = cleanName, createdAt = now, lastUsedAt = null)
    }

    suspend fun renamePasskey(userId: String, passkeyId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().take(64)
        if (clean.isEmpty()) return@withContext
        dbHelper.writableDatabase.execSQL(
            "UPDATE passkeys SET name = ? WHERE id = ? AND user_id = ?",
            arrayOf(clean, passkeyId, userId)
        )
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
    }
}

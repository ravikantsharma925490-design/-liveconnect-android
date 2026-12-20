package com.example.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic primitives for passwords, HMAC claims, backup codes, TOTP, and AES-256-GCM.
 */
object CryptoUtils {
    private val random = SecureRandom()
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun generateId(prefix: String = ""): String {
        val raw = java.util.UUID.randomUUID().toString()
        return if (prefix.isEmpty()) raw else "${prefix}_${raw.replace("-", "").take(20)}"
    }

    fun generateToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return "lc_${Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)}"
    }

    fun hashPassword(password: String): String {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        val derived = SecretKeyFactory.getInstance(PBKDF2_ALGO).generateSecret(spec).encoded
        return "${toHex(salt)}:${toHex(derived)}"
    }

    fun verifyPassword(password: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank() || !storedHash.contains(':')) return false
        val parts = storedHash.split(':', limit = 2)
        val saltHex = parts.getOrNull(0) ?: return false
        val expectedHex = parts.getOrNull(1) ?: return false
        return try {
            val salt = fromHex(saltHex)
            val expected = fromHex(expectedHex)
            val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, expected.size * 8)
            val derived = SecretKeyFactory.getInstance(PBKDF2_ALGO).generateSecret(spec).encoded
            MessageDigest.isEqual(expected, derived)
        } catch (_: Throwable) {
            false
        }
    }

    fun hmacSha256Hex(value: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keyBytes = secret.toByteArray(Charsets.UTF_8)
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        return toHex(mac.doFinal(value.toByteArray(Charsets.UTF_8)))
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return toHex(digest.digest(value.toByteArray(Charsets.UTF_8)))
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8)
        )
    }

    fun deriveAesKey(secretSeed: String): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(secretSeed.toByteArray(Charsets.UTF_8))
    }

    fun encryptAesGcm(plainText: String, keyBytes: ByteArray): String {
        val iv = ByteArray(12)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ivB64.$ctB64"
    }

    fun decryptAesGcm(payload: String?, keyBytes: ByteArray): String? {
        if (payload.isNullOrBlank() || !payload.contains('.')) return null
        return try {
            val parts = payload.split('.', limit = 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    fun generateBackupCodes(count: Int = 10): List<String> {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return List(count) {
            val part1 = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
            val part2 = (1..4).map { chars[random.nextInt(chars.length)] }.joinToString("")
            "$part1-$part2"
        }
    }

    fun generateTotpSecret(byteCount: Int = 20): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return base32Encode(bytes)
    }

    fun buildOtpAuthUri(accountEmail: String, secretBase32: String, issuer: String = "LiveConnect"): String {
        val encodedIssuer = java.net.URLEncoder.encode(issuer, "UTF-8")
        val encodedAccount = java.net.URLEncoder.encode(accountEmail, "UTF-8")
        return "otpauth://totp/$encodedIssuer:$encodedAccount?secret=$secretBase32&issuer=$encodedIssuer&digits=6&period=30"
    }

    fun verifyTotpCode(secretBase32: String, code: String, windowSteps: Int = 1): Boolean {
        val clean = code.filter { it.isDigit() }
        if (clean.length != 6) return false
        val key = base32Decode(secretBase32) ?: return false
        val stepNow = System.currentTimeMillis() / 1000L / 30L
        for (offset in -windowSteps..windowSteps) {
            val candidate = generateTotpAtStep(key, stepNow + offset)
            if (constantTimeEquals(candidate, clean)) return true
        }
        return false
    }

    private fun generateTotpAtStep(key: ByteArray, step: Long): String {
        val buffer = ByteArray(8)
        var value = step
        for (i in 7 downTo 0) {
            buffer[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(buffer)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1_000_000
        return otp.toString().padStart(6, '0')
    }

    private fun base32Encode(data: ByteArray): String {
        val sb = StringBuilder()
        var current = 0
        var bits = 0
        for (b in data) {
            current = (current shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(BASE32_ALPHABET[(current ushr (bits - 5)) and 0x1F])
                bits -= 5
            }
        }
        if (bits > 0) {
            sb.append(BASE32_ALPHABET[(current shl (5 - bits)) and 0x1F])
        }
        return sb.toString()
    }

    private fun base32Decode(input: String): ByteArray? {
        val clean = input.uppercase().replace("=", "").replace(" ", "").trim()
        if (clean.isEmpty()) return null
        val out = ArrayList<Byte>()
        var current = 0
        var bits = 0
        for (c in clean) {
            val idx = BASE32_ALPHABET.indexOf(c)
            if (idx < 0) return null
            current = (current shl 5) or idx
            bits += 5
            if (bits >= 8) {
                out.add(((current ushr (bits - 8)) and 0xFF).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun toHex(bytes: ByteArray): String {
        val hex = CharArray(bytes.size * 2)
        val alphabet = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = alphabet[v ushr 4]
            hex[i * 2 + 1] = alphabet[v and 0x0F]
        }
        return String(hex)
    }

    private fun fromHex(hex: String): ByteArray {
        val len = hex.length
        require(len % 2 == 0) { "Invalid hex length" }
        return ByteArray(len / 2) { i ->
            ((Character.digit(hex[i * 2], 16) shl 4) + Character.digit(hex[i * 2 + 1], 16)).toByte()
        }
    }
}

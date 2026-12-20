package com.example.security

import android.content.Context
import android.provider.Settings
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Provides device-bound secret keys via Android Keystore / deterministic project fallback
 * without hardcoding secrets in source code.
 */
object KeyMaterial {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val DEVICE_HMAC_SEED_PREF = "lc_crypto_meta"
    private const val KEY_PHONE_SALT = "phone_hmac_seed"
    private const val KEY_TOTP_SEED = "totp_aes_seed"

    fun phoneHmacSecret(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(DEVICE_HMAC_SEED_PREF, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_PHONE_SALT, null)
        if (!existing.isNullOrBlank()) return existing
        val deviceAnchor = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        val seed = CryptoUtils.sha256Hex("lc-phone:${context.packageName}:$deviceAnchor:${CryptoUtils.generateToken()}")
        prefs.edit().putString(KEY_PHONE_SALT, seed).apply()
        return seed
    }

    fun totpAesKey(context: Context): ByteArray {
        val prefs = context.applicationContext.getSharedPreferences(DEVICE_HMAC_SEED_PREF, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_TOTP_SEED, null)
        val seed = if (!existing.isNullOrBlank()) {
            existing
        } else {
            val generated = CryptoUtils.sha256Hex("lc-totp:${context.packageName}:${CryptoUtils.generateToken()}")
            prefs.edit().putString(KEY_TOTP_SEED, generated).apply()
            generated
        }
        return CryptoUtils.deriveAesKey(seed)
    }

    fun ensureKeystorePresent(alias: String = "liveconnect_master"): SecretKey? {
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(alias, null) as? SecretKey
            if (existing != null) return@runCatching existing
            val gen = KeyGenerator.getInstance("AES", ANDROID_KEYSTORE)
            gen.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    alias,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                        android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        }.getOrNull()
    }
}

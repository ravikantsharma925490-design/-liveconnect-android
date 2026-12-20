package com.example.social

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.security.CryptoUtils
import com.example.security.KeyMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads device phone contacts strictly after READ_CONTACTS permission is granted.
 * Immediately computes HMAC-SHA256 hashes of normalized numbers so raw phone numbers
 * are NEVER stored or displayed in matched results.
 */
object DeviceContactsHelper {
    data class HashedContactEntry(
        val displayName: String,
        val phoneHash: String
    )

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun readHashedContacts(
        context: Context,
        defaultCountryDial: String = "+91"
    ): List<HashedContactEntry> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission(context)) return@withContext emptyList()
        val secret = KeyMaterial.phoneHmacSecret(context)
        val seenHashes = LinkedHashSet<String>()
        val results = ArrayList<HashedContactEntry>()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val normalized = FriendsHelpers.normalizePhoneDigits(rawNum, defaultCountryDial)
                    if (normalized.isEmpty()) continue
                    val hash = CryptoUtils.hmacSha256Hex(normalized, secret)
                    if (seenHashes.add(hash)) {
                        results.add(
                            HashedContactEntry(
                                displayName = name.ifBlank { "Contact" },
                                phoneHash = hash
                            )
                        )
                    }
                }
            }
        }
        results
    }
}

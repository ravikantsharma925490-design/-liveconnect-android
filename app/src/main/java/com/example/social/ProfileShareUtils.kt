package com.example.social

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.config.ApiConfig
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream

/**
 * Builds and parses /u/{userId} profile links, generates scannable QR bitmaps (ZXing),
 * copies links, shares via native Android share sheet, and saves QR codes to Gallery.
 */
object ProfileShareUtils {
    private val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{3,128}$")
    private val URL_UID_REGEX = Regex("/u/([a-zA-Z0-9_\\-]{3,128})")
    private val SCHEME_UID_REGEX = Regex("^liveconnect://u/([a-zA-Z0-9_\\-]{3,128})")
    private val QUERY_PROFILE_REGEX = Regex("[?&]profile=@?([a-zA-Z0-9_]{3,32})")

    fun buildProfileUrl(context: Context, userId: String): String {
        val base = ApiConfig.baseUrl(context).trimEnd('/')
        return "$base/u/$userId"
    }

    fun buildUsernameProfileUrl(context: Context, username: String): String {
        val base = ApiConfig.baseUrl(context).trimEnd('/')
        val clean = username.trim().lowercase().removePrefix("@")
        return "$base/?profile=$clean"
    }

    fun buildInviteText(context: Context, displayName: String, username: String, userId: String): String {
        val url = if (username.isNotBlank()) buildUsernameProfileUrl(context, username) else buildProfileUrl(context, userId)
        return "Connect with $displayName (@$username) on LiveConnect: $url"
    }

    fun buildAppInviteMessage(context: Context): String {
        val base = ApiConfig.baseUrl(context).trimEnd('/')
        return "Join me on LiveConnect for fast chat, audio, and video calls! $base"
    }

    /**
     * Parses a scanned QR string, deep link (?profile=username or /u/id), or user ID into a target.
     */
    sealed class ParsedTarget {
        data class UserId(val id: String) : ParsedTarget()
        data class Username(val username: String) : ParsedTarget()
        data object Invalid : ParsedTarget()
    }

    fun parseProfileTarget(rawInput: String?): ParsedTarget {
        val raw = rawInput?.trim().orEmpty()
        if (raw.isEmpty()) return ParsedTarget.Invalid

        QUERY_PROFILE_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { uname ->
            val clean = uname.lowercase()
            if (clean.matches(Regex("^[a-z0-9_]{3,32}$"))) return ParsedTarget.Username(clean)
        }
        SCHEME_UID_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { id ->
            if (ID_REGEX.matches(id)) return ParsedTarget.UserId(id)
        }
        URL_UID_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { id ->
            if (ID_REGEX.matches(id)) return ParsedTarget.UserId(id)
        }
        if (raw.startsWith("@") && raw.length in 4..33) {
            val uname = raw.removePrefix("@").lowercase()
            if (uname.matches(Regex("^[a-z0-9_]{3,32}$"))) {
                return ParsedTarget.Username(uname)
            }
        }
        if (ID_REGEX.matches(raw) && !raw.contains(" ")) {
            return ParsedTarget.UserId(raw)
        }
        return ParsedTarget.Invalid
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(context: Context, text: String, chooserTitle: String = "Share via") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun saveQrToGallery(context: Context, bitmap: Bitmap, username: String): Result<Uri> = runCatching {
        val filename = "liveconnect_qr_${username.take(24)}_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LiveConnect")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create gallery entry")
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: error("Unable to write QR image")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            val file = File(context.cacheDir, filename)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }
}

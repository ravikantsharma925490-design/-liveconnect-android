package com.example.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.security.CryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Compresses images, prepares local cache entries in `media_files`, and uploads media
 * via Cloudinary signed upload (/api/media/sign — ready for multi-account rotation).
 */
class MediaUploadService(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    data class UploadResult(
        val mediaId: String,
        val localPath: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val cloudinaryPublicId: String? = null,
        val remoteUrl: String? = null
    )

    suspend fun prepareAndUpload(
        uri: Uri,
        mediaKind: String, // image | document | audio
        onProgress: (Float) -> Unit = {}
    ): Result<UploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.15f)
            val resolvedName = queryFileName(uri) ?: "${mediaKind}_${System.currentTimeMillis()}"
            val mime = context.contentResolver.getType(uri) ?: when (mediaKind) {
                "image" -> "image/jpeg"
                "audio" -> "audio/mp4"
                else -> "application/octet-stream"
            }

            val mediaDir = File(context.filesDir, "liveconnect_media").apply { mkdirs() }
            val ext = when {
                mediaKind == "image" -> "jpg"
                mediaKind == "audio" -> "m4a"
                resolvedName.contains(".") -> resolvedName.substringAfterLast(".").take(8)
                else -> "bin"
            }
            val destFile = File(mediaDir, "${CryptoUtils.generateId("m")}.$ext")

            if (mediaKind == "image") {
                compressImageToFile(uri, destFile)
            } else {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                } ?: error("Unable to read selected file")
            }

            onProgress(0.55f)
            val size = destFile.length()
            val mediaId = CryptoUtils.generateId("media")

            // Persist in exact SQLite media_files table
            dbHelper.writableDatabase.execSQL(
                """INSERT OR REPLACE INTO media_files (id, mime_type, file_name, size, file_path, mp3_path, created_at)
                   VALUES (?, ?, ?, ?, ?, NULL, ?)""",
                arrayOf<Any>(mediaId, mime, resolvedName, size, destFile.absolutePath, Instant.now().toString())
            )

            // Request signed Cloudinary upload params from backend (supports multi-account rotation)
            val cloudPair = tryCloudinarySignedUpload(destFile, mime, mediaKind)
            onProgress(1f)

            UploadResult(
                mediaId = mediaId,
                localPath = destFile.absolutePath,
                fileName = resolvedName,
                mimeType = mime,
                sizeBytes = size,
                cloudinaryPublicId = cloudPair?.first,
                remoteUrl = cloudPair?.second
            )
        }
    }

    suspend fun registerLocalFile(
        file: File,
        mimeType: String,
        displayName: String
    ): UploadResult = withContext(Dispatchers.IO) {
        val mediaId = CryptoUtils.generateId("media")
        val size = file.length()
        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO media_files (id, mime_type, file_name, size, file_path, mp3_path, created_at)
               VALUES (?, ?, ?, ?, ?, NULL, ?)""",
            arrayOf<Any>(mediaId, mimeType, displayName, size, file.absolutePath, Instant.now().toString())
        )
        val cloudPair = tryCloudinarySignedUpload(file, mimeType, "audio")
        UploadResult(
            mediaId = mediaId,
            localPath = file.absolutePath,
            fileName = displayName,
            mimeType = mimeType,
            sizeBytes = size,
            cloudinaryPublicId = cloudPair?.first,
            remoteUrl = cloudPair?.second
        )
    }

    private fun tryCloudinarySignedUpload(file: File, mime: String, kind: String): Pair<String, String>? {
        return runCatching {
            val signReq = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/media/sign?resourceType=$kind"))
                .get()
                .build()
            val signJson = client.newCall(signReq).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                JSONObject(resp.body?.string() ?: return@runCatching null)
            }
            val cloudName = signJson.optString("cloudName").takeIf { it.isNotBlank() } ?: return null
            val apiKey = signJson.optString("apiKey").takeIf { it.isNotBlank() } ?: return null
            val signature = signJson.optString("signature").takeIf { it.isNotBlank() } ?: return null
            val timestamp = signJson.optString("timestamp").takeIf { it.isNotBlank() } ?: return null
            val folder = signJson.optString("folder", "liveconnect")
            val resourceType = if (kind == "image") "image" else if (kind == "audio") "video" else "raw"

            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("api_key", apiKey)
                .addFormDataPart("timestamp", timestamp)
                .addFormDataPart("signature", signature)
                .addFormDataPart("folder", folder)
                .addFormDataPart("file", file.name, file.asRequestBody(mime.toMediaTypeOrNull()))
                .build()

            val uploadReq = Request.Builder()
                .url("https://api.cloudinary.com/v1_1/$cloudName/$resourceType/upload")
                .post(body)
                .build()
            client.newCall(uploadReq).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string() ?: return@runCatching null)
                val pubId = json.optString("public_id")
                val secUrl = json.optString("secure_url")
                if (pubId.isNotBlank() && secUrl.isNotBlank()) pubId to secUrl else null
            }
        }.getOrNull()
    }

    private fun compressImageToFile(uri: Uri, dest: File) {
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: error("Could not decode image")
        val maxDim = 1280
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat())
        val finalBmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
        } else raw
        FileOutputStream(dest).use { out ->
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        if (finalBmp != raw) finalBmp.recycle()
        raw.recycle()
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}

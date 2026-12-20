package com.example.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.security.CryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Category-based media size limits and image compression constraints.
 * Mirrors the exact server-side validation rules (zero raw base64 stored in Firestore).
 */
enum class MediaCategory(
    val wire: String,
    val maxBytes: Long,
    val maxLabel: String,
    val maxDimensionPx: Int
) {
    PROFILE("profile", 1L * 1024 * 1024, "1 MB", 720),
    CHAT_PHOTO("chat-photo", 2L * 1024 * 1024, "2 MB", 1280),
    CHAT_VIDEO("chat-video", 50L * 1024 * 1024, "50 MB", 0),
    CHAT_VOICE_NOTE("chat-voice-note", 10L * 1024 * 1024, "10 MB", 0);

    companion object {
        fun fromKind(kind: String): MediaCategory = when (kind.lowercase()) {
            "profile", "avatar" -> PROFILE
            "video", "chat-video" -> CHAT_VIDEO
            "audio", "voice", "chat-voice-note" -> CHAT_VOICE_NOTE
            else -> CHAT_PHOTO
        }
    }
}

/**
 * Compresses images, enforces strict category size limits, caches metadata in SQLite `media_files`,
 * and uploads via server-signed Cloudinary (with server-proxy `/api/media/upload` fallback and
 * optional Backblaze B2 metadata). Keeps all cloud secrets strictly on the backend.
 */
class MediaUploadService(
    private val context: Context,
    tokenProvider: () -> String?
) {
    private val dbHelper = LiveConnectDatabaseHelper.getInstance(context)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .build()

    data class UploadResult(
        val mediaId: String,
        val localPath: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val category: MediaCategory = MediaCategory.CHAT_PHOTO,
        val cloudinaryPublicId: String? = null,
        val remoteUrl: String? = null,
        val b2FileId: String? = null,
        val b2FileName: String? = null
    )

    private data class CloudUploadMeta(
        val publicId: String?,
        val secureUrl: String?,
        val b2FileId: String? = null,
        val b2FileName: String? = null
    )

    suspend fun prepareAndUpload(
        uri: Uri,
        mediaKind: String, // profile | image | chat-photo | video | chat-video | audio | chat-voice-note | document
        onProgress: (Float) -> Unit = {}
    ): Result<UploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.10f)
            val category = MediaCategory.fromKind(mediaKind)
            val isDocument = mediaKind.equals("document", ignoreCase = true)
            val resolvedName = queryFileName(uri) ?: "${category.wire}_${System.currentTimeMillis()}"
            val mime = context.contentResolver.getType(uri) ?: when (category) {
                MediaCategory.PROFILE, MediaCategory.CHAT_PHOTO -> "image/jpeg"
                MediaCategory.CHAT_VIDEO -> "video/mp4"
                MediaCategory.CHAT_VOICE_NOTE -> "audio/mp4"
            }
            val isGif = mime.equals("image/gif", ignoreCase = true)
            val isImageCategory = !isDocument && (category == MediaCategory.PROFILE || category == MediaCategory.CHAT_PHOTO)

            // Pre-flight size check for non-compressed files (videos, voice notes, GIFs, documents)
            val declaredSize = queryFileSize(uri)
            if (declaredSize != null && declaredSize > category.maxBytes && (!isImageCategory || isGif)) {
                error("${friendlyCategoryLabel(category)} must be under ${category.maxLabel}.")
            }

            val mediaDir = File(context.filesDir, "liveconnect_media").apply { mkdirs() }
            val ext = when {
                isImageCategory && !isGif -> "jpg"
                isGif -> "gif"
                category == MediaCategory.CHAT_VOICE_NOTE -> "m4a"
                category == MediaCategory.CHAT_VIDEO -> "mp4"
                resolvedName.contains(".") -> resolvedName.substringAfterLast(".").take(8)
                else -> "bin"
            }
            val destFile = File(mediaDir, "${CryptoUtils.generateId("m")}.$ext")

            if (isImageCategory && !isGif) {
                compressImageForCategory(uri, destFile, category)
            } else {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                } ?: error("Unable to read selected file.")
            }

            onProgress(0.55f)
            val size = destFile.length()
            if (size <= 0L) {
                destFile.delete()
                error("Selected file is empty.")
            }
            if (size > category.maxBytes) {
                destFile.delete()
                error("${friendlyCategoryLabel(category)} must be under ${category.maxLabel}.")
            }

            val finalMime = if (isImageCategory && !isGif) "image/jpeg" else mime
            val mediaId = CryptoUtils.generateId("media")

            dbHelper.writableDatabase.execSQL(
                """INSERT OR REPLACE INTO media_files (id, mime_type, file_name, size, file_path, mp3_path, created_at)
                   VALUES (?, ?, ?, ?, ?, NULL, ?)""",
                arrayOf<Any>(mediaId, finalMime, resolvedName, size, destFile.absolutePath, Instant.now().toString())
            )

            // Transcode webm/opus/ogg voice notes server-side for cross-platform playback
            val mp3Url = if (category == MediaCategory.CHAT_VOICE_NOTE && needsTranscode(finalMime)) {
                requestAudioTranscode(destFile, finalMime, resolvedName, mediaId)
            } else null

            // Primary: signed Cloudinary upload (secrets remain strictly on backend)
            // Fallback: server proxy POST /api/media/upload (Cloudinary / optional B2)
            val cloudMeta = tryCloudinarySignedUpload(destFile, finalMime, category)
                ?: tryServerProxyUpload(destFile, finalMime, resolvedName, category)

            onProgress(1f)
            UploadResult(
                mediaId = mediaId,
                localPath = destFile.absolutePath,
                fileName = resolvedName,
                mimeType = finalMime,
                sizeBytes = size,
                category = category,
                cloudinaryPublicId = cloudMeta?.publicId,
                remoteUrl = mp3Url ?: cloudMeta?.secureUrl,
                b2FileId = cloudMeta?.b2FileId,
                b2FileName = cloudMeta?.b2FileName
            )
        }
    }

    suspend fun registerLocalFile(
        file: File,
        mimeType: String,
        displayName: String
    ): UploadResult = withContext(Dispatchers.IO) {
        val category = MediaCategory.CHAT_VOICE_NOTE
        val size = file.length()
        require(size in 1L..category.maxBytes) {
            "Voice note must be under ${category.maxLabel}."
        }
        val mediaId = CryptoUtils.generateId("media")
        dbHelper.writableDatabase.execSQL(
            """INSERT OR REPLACE INTO media_files (id, mime_type, file_name, size, file_path, mp3_path, created_at)
               VALUES (?, ?, ?, ?, ?, NULL, ?)""",
            arrayOf<Any>(mediaId, mimeType, displayName, size, file.absolutePath, Instant.now().toString())
        )
        val transcodedUrl = if (needsTranscode(mimeType)) {
            requestAudioTranscode(file, mimeType, displayName, mediaId)
        } else null
        val cloudMeta = tryCloudinarySignedUpload(file, mimeType, category)
            ?: tryServerProxyUpload(file, mimeType, displayName, category)
        UploadResult(
            mediaId = mediaId,
            localPath = file.absolutePath,
            fileName = displayName,
            mimeType = mimeType,
            sizeBytes = size,
            category = category,
            cloudinaryPublicId = cloudMeta?.publicId,
            remoteUrl = transcodedUrl ?: cloudMeta?.secureUrl,
            b2FileId = cloudMeta?.b2FileId,
            b2FileName = cloudMeta?.b2FileName
        )
    }

    /**
     * Best-effort cleanup of replaced or deleted cloud assets via the backend proxy.
     * Never exposes cloud API secrets on the client.
     */
    suspend fun deleteCloudAsset(
        cloudinaryPublicId: String? = null,
        b2FileId: String? = null,
        b2FileName: String? = null,
        remoteUrl: String? = null,
        resourceType: String = "image"
    ) = withContext(Dispatchers.IO) {
        if (cloudinaryPublicId.isNullOrBlank() && b2FileId.isNullOrBlank() && remoteUrl.isNullOrBlank()) return@withContext
        runCatching {
            val payload = JSONObject().apply {
                if (!cloudinaryPublicId.isNullOrBlank()) put("publicId", cloudinaryPublicId)
                if (!b2FileId.isNullOrBlank()) put("b2FileId", b2FileId)
                if (!b2FileName.isNullOrBlank()) put("b2FileName", b2FileName)
                if (!remoteUrl.isNullOrBlank() && remoteUrl.startsWith("https://")) put("url", remoteUrl)
                put("resourceType", resourceType)
            }.toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/media/delete"))
                .post(payload)
                .build()
            client.newCall(req).execute().close()
        }
    }

    private fun tryCloudinarySignedUpload(file: File, mime: String, category: MediaCategory): CloudUploadMeta? {
        val resourceType = when (category) {
            MediaCategory.PROFILE, MediaCategory.CHAT_PHOTO -> "image"
            MediaCategory.CHAT_VIDEO, MediaCategory.CHAT_VOICE_NOTE -> "video"
        }
        return runCatching {
            val signReq = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/media/sign?resourceType=$resourceType&category=${category.wire}"))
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
            val folder = signJson.optString("folder", "liveconnect/${category.wire}")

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
                val pubId = json.optString("public_id").takeIf { it.isNotBlank() }
                val secUrl = json.optString("secure_url").takeIf { it.isNotBlank() }
                if (secUrl != null) CloudUploadMeta(pubId, secUrl) else null
            }
        }.getOrNull()
    }

    private fun tryServerProxyUpload(
        file: File,
        mime: String,
        fileName: String,
        category: MediaCategory
    ): CloudUploadMeta? {
        // Avoid loading very large videos (>12 MB) into a JSON base64 payload in memory on mobile
        if (file.length() > 12L * 1024 * 1024) return null
        return runCatching {
            val base64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val body = JSONObject()
                .put("data", base64)
                .put("mimeType", mime)
                .put("fileName", fileName)
                .put("mediaType", category.wire)
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/media/upload"))
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string() ?: return@runCatching null)
                CloudUploadMeta(
                    publicId = json.optString("cloudinary_public_id").takeIf { it.isNotBlank() },
                    secureUrl = json.optString("url").takeIf { it.isNotBlank() },
                    b2FileId = json.optString("b2_file_id").takeIf { it.isNotBlank() },
                    b2FileName = json.optString("b2_file_name").takeIf { it.isNotBlank() }
                )
            }
        }.getOrNull()
    }

    private fun requestAudioTranscode(file: File, mime: String, fileName: String, mediaId: String): String? {
        if (file.length() > MediaCategory.CHAT_VOICE_NOTE.maxBytes) return null
        return runCatching {
            val base64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val body = JSONObject()
                .put("mediaId", mediaId)
                .put("data", base64)
                .put("mimeType", mime)
                .put("fileName", fileName)
                .put("targetMime", "audio/mpeg")
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(ApiConfig.endpoint(context, "/api/media/transcode"))
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string() ?: return@runCatching null)
                val url = json.optString("url").takeIf { it.isNotBlank() }
                if (url != null) {
                    dbHelper.writableDatabase.execSQL(
                        "UPDATE media_files SET mp3_path = ? WHERE id = ?",
                        arrayOf(url, mediaId)
                    )
                }
                url
            }
        }.getOrNull()
    }

    private fun needsTranscode(mime: String): Boolean {
        val m = mime.lowercase()
        return m.contains("webm") || m.contains("opus") || m.contains("ogg")
    }

    private fun compressImageForCategory(uri: Uri, dest: File, category: MediaCategory) {
        val maxDim = category.maxDimensionPx.coerceAtLeast(720)
        // Decode bounds first to compute safe inSampleSize and avoid OOM on large camera shots
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: error("Could not decode selected image.")
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat())
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else raw

        val qualitySteps = if (category == MediaCategory.PROFILE) {
            listOf(85, 78, 70, 62, 55, 50)
        } else {
            listOf(82, 72, 62)
        }
        for (q in qualitySteps) {
            FileOutputStream(dest).use { out ->
                resized.compress(Bitmap.CompressFormat.JPEG, q, out)
            }
            if (dest.length() <= category.maxBytes) break
        }

        if (resized != raw) resized.recycle()
        raw.recycle()
    }

    private fun friendlyCategoryLabel(category: MediaCategory): String = when (category) {
        MediaCategory.PROFILE -> "Profile picture"
        MediaCategory.CHAT_PHOTO -> "Chat photo"
        MediaCategory.CHAT_VIDEO -> "Video"
        MediaCategory.CHAT_VOICE_NOTE -> "Voice note"
    }

    private fun queryFileName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun queryFileSize(uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }.getOrNull()
}

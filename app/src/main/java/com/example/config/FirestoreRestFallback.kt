package com.example.config

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class FirestoreRestResult(
    val reachable: Boolean,
    val httpCode: Int?,
    val detail: String
)

/**
 * REST v1 fallback targeting the exact named LiveConnect Firestore database
 * used when the Firestore SDK connection fails or times out.
 */
class FirestoreRestFallback(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultClient()
) {
    fun documentUrl(documentPath: String): String {
        val projectId = FirebaseClient.projectId(context)
        val databaseId = FirebaseClient.databaseId(context)
        val cleanPath = documentPath.trimStart('/')
        return "https://firestore.googleapis.com/v1/projects/$projectId/databases/$databaseId/documents/$cleanPath"
    }

    suspend fun probeConnection(idToken: String? = null): FirestoreRestResult =
        withContext(Dispatchers.IO) {
            val url = documentUrl("test/connection")
            val requestBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
            if (!idToken.isNullOrBlank()) {
                requestBuilder.header("Authorization", "Bearer $idToken")
            }

            try {
                httpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val code = response.code
                    val reachable = code in 200..299 || code == 401 || code == 403 || code == 404
                    val detail = when (code) {
                        in 200..299 -> "Connected via REST fallback"
                        401, 403 -> "Reachable (auth required by firestore.rules)"
                        404 -> "Reachable (database found, probe doc absent)"
                        else -> "HTTP $code from Firestore REST endpoint"
                    }
                    FirestoreRestResult(reachable = reachable, httpCode = code, detail = detail)
                }
            } catch (t: Throwable) {
                FirestoreRestResult(
                    reachable = false,
                    httpCode = null,
                    detail = t.message ?: "Network unreachable"
                )
            }
        }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }
}

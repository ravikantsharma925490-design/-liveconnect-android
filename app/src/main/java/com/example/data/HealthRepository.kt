package com.example.data

import android.content.Context
import com.example.config.ApiConfig
import com.example.config.AuthHeaderInterceptor
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.config.FirestoreRestFallback
import com.example.data.local.LiveConnectDatabaseHelper
import com.example.data.local.LiveConnectSchema
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class CheckState {
    Checking,
    Ready,
    Warning,
    Error
}

data class ServiceCheckStatus(
    val id: String,
    val title: String,
    val detail: String,
    val state: CheckState
)

data class FoundationStatusSnapshot(
    val sqlite: ServiceCheckStatus,
    val firestore: ServiceCheckStatus,
    val backendApi: ServiceCheckStatus,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

class HealthRepository(
    private val context: Context,
    private val tokenProvider: () -> String?
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(AuthHeaderInterceptor(tokenProvider))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val restFallback = FirestoreRestFallback(context, httpClient)

    suspend fun runAllChecks(): FoundationStatusSnapshot = withContext(Dispatchers.IO) {
        val sqliteStatus = checkSqlite()
        val firestoreStatus = checkFirestore()
        val backendStatus = checkBackendHealth()
        FoundationStatusSnapshot(
            sqlite = sqliteStatus,
            firestore = firestoreStatus,
            backendApi = backendStatus
        )
    }

    private fun checkSqlite(): ServiceCheckStatus {
        return try {
            val helper = LiveConnectDatabaseHelper.getInstance(context)
            val tableCount = helper.countUserTables()
            val wal = if (helper.isWalEnabled()) "WAL" else "default"
            ServiceCheckStatus(
                id = "sqlite",
                title = "Local SQLite (liveconnect.db)",
                detail = "$tableCount/${LiveConnectSchema.EXPECTED_TABLE_COUNT} tables active ($wal mode)",
                state = if (tableCount >= LiveConnectSchema.EXPECTED_TABLE_COUNT) CheckState.Ready else CheckState.Warning
            )
        } catch (t: Throwable) {
            ServiceCheckStatus(
                id = "sqlite",
                title = "Local SQLite (liveconnect.db)",
                detail = t.message ?: "Initialization failed",
                state = CheckState.Error
            )
        }
    }

    private suspend fun checkFirestore(): ServiceCheckStatus {
        val dbId = FirebaseClient.databaseId(context)
        val firestore = FirebaseClient.getFirestore(context)
        if (firestore == null) {
            val rest = restFallback.probeConnection()
            return ServiceCheckStatus(
                id = "firestore",
                title = "Cloud Firestore (Named DB)",
                detail = "REST fallback: ${rest.detail}",
                state = if (rest.reachable) CheckState.Warning else CheckState.Error
            )
        }

        return try {
            // Probe the exact named database using the rules-defined test/connection document.
            firestore.collection("test").document("connection").get().await()
            ServiceCheckStatus(
                id = "firestore",
                title = "Cloud Firestore (${dbId.take(22)}…)",
                detail = "Connected · ${FirestoreCollections.TOTAL_ROOT_AND_SUB_COLLECTIONS} paths mapped",
                state = CheckState.Ready
            )
        } catch (e: FirebaseFirestoreException) {
            val rest = restFallback.probeConnection()
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                ServiceCheckStatus(
                    id = "firestore",
                    title = "Cloud Firestore (Named DB)",
                    detail = "Rules enforced (sign-in pending) · ${FirestoreCollections.TOTAL_ROOT_AND_SUB_COLLECTIONS} paths mapped",
                    state = CheckState.Ready
                )
            } else {
                ServiceCheckStatus(
                    id = "firestore",
                    title = "Cloud Firestore (Named DB)",
                    detail = if (rest.reachable) "REST fallback reachable: ${rest.detail}" else (e.message ?: "Connection failed"),
                    state = if (rest.reachable) CheckState.Warning else CheckState.Error
                )
            }
        } catch (t: Throwable) {
            val rest = restFallback.probeConnection()
            ServiceCheckStatus(
                id = "firestore",
                title = "Cloud Firestore (Named DB)",
                detail = if (rest.reachable) "REST fallback: ${rest.detail}" else (t.message ?: "Connection failed"),
                state = if (rest.reachable) CheckState.Warning else CheckState.Error
            )
        }
    }

    private fun checkBackendHealth(): ServiceCheckStatus {
        val url = ApiConfig.endpoint(context, ApiConfig.HEALTH_PATH)
        return try {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> ServiceCheckStatus(
                        id = "api",
                        title = "Backend API (/api/health)",
                        detail = "Online · HTTP ${response.code} · Render host",
                        state = CheckState.Ready
                    )
                    else -> ServiceCheckStatus(
                        id = "api",
                        title = "Backend API (/api/health)",
                        detail = "HTTP ${response.code} from ${ApiConfig.baseUrl(context)}",
                        state = CheckState.Warning
                    )
                }
            }
        } catch (t: Throwable) {
            ServiceCheckStatus(
                id = "api",
                title = "Backend API (/api/health)",
                detail = "Unreachable right now (${t.javaClass.simpleName})",
                state = CheckState.Warning
            )
        }
    }
}

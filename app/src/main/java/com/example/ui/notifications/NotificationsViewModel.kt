package com.example.ui.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MainActivity
import com.example.R
import com.example.config.FirebaseClient
import com.example.config.FirestoreCollections
import com.example.data.local.NotificationsRepository
import com.example.data.model.NotificationItem
import com.example.data.model.NotificationSettings
import com.example.data.model.NotificationType
import com.example.ui.components.ToastTone
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NotificationsUiState(
    val items: List<NotificationItem> = emptyList(),
    val unreadCount: Int = 0,
    val settings: NotificationSettings = NotificationSettings(),
    val showCenterModal: Boolean = false,
    val pushBannerDismissed: Boolean = false
)

class NotificationsViewModel(application: Application) : AndroidViewModel(application) {
    private var tokenProvider: () -> String? = { null }
    private val repo = NotificationsRepository(application) { tokenProvider() }

    private val _state = MutableStateFlow(NotificationsUiState())
    val state: StateFlow<NotificationsUiState> = _state.asStateFlow()

    private var activeUserId: String? = null
    private var fsListener: ListenerRegistration? = null
    private var onToastCallback: ((String, ToastTone) -> Unit)? = null
    private var isAppInForeground: Boolean = true
    private var initialSnapshotProcessed: Boolean = false
    private val knownNotificationIds = HashSet<String>()

    companion object {
        const val CHANNEL_ID = "liveconnect_alerts"
    }

    init {
        ensureNotificationChannel(application)
    }

    fun setAppForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    fun attachSession(
        userId: String?,
        tokenGetter: () -> String?,
        toastCallback: (String, ToastTone) -> Unit
    ) {
        tokenProvider = tokenGetter
        onToastCallback = toastCallback
        val changed = activeUserId != userId
        activeUserId = userId
        if (userId == null) {
            fsListener?.remove()
            fsListener = null
            initialSnapshotProcessed = false
            knownNotificationIds.clear()
            _state.value = NotificationsUiState()
            return
        }
        if (changed) {
            initialSnapshotProcessed = false
            knownNotificationIds.clear()
            refresh()
            viewModelScope.launch {
                val settings = repo.getSettings(userId)
                _state.update { it.copy(settings = settings) }
            }
            listenRealtime(userId)
        }
    }

    fun refresh() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            val list = repo.listNotifications(uid)
            knownNotificationIds.addAll(list.map { it.id })
            _state.update { it.copy(items = list, unreadCount = list.count { n -> !n.isRead }) }
        }
    }

    fun openCenter() {
        _state.update { it.copy(showCenterModal = true) }
        refresh()
    }

    fun closeCenter() {
        _state.update { it.copy(showCenterModal = false) }
    }

    fun dismissPushBanner() {
        _state.update { it.copy(pushBannerDismissed = true) }
    }

    fun markRead(notificationId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.markRead(uid, notificationId)
            refresh()
        }
    }

    fun markAllRead() {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.markAllRead(uid)
            refresh()
            onToastCallback?.invoke("All notifications marked read", ToastTone.Success)
        }
    }

    fun deleteNotification(notificationId: String) {
        val uid = activeUserId ?: return
        viewModelScope.launch {
            repo.deleteNotification(uid, notificationId)
            refresh()
        }
    }

    fun updateSettings(next: NotificationSettings) {
        val uid = activeUserId ?: return
        _state.update { it.copy(settings = next) }
        viewModelScope.launch {
            repo.saveSettings(uid, next)
            onToastCallback?.invoke("Notification preferences saved", ToastTone.Success)
        }
    }

    fun postLocalAlertIfAllowed(title: String, body: String, notificationId: Int) {
        val ctx = getApplication<Application>()
        if (!_state.value.settings.pushAlerts) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val launchIntent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                ctx,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(notificationId, notification)
        }
    }

    private fun listenRealtime(userId: String) {
        fsListener?.remove()
        val fs = FirebaseClient.getFirestore(getApplication()) ?: return
        if (FirebaseAuth.getInstance().currentUser == null) return
        fsListener = fs.collection(FirestoreCollections.USERS)
            .document(userId)
            .collection(FirestoreCollections.USER_NOTIFICATIONS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val remoteItems = snap.documents.map { doc ->
                    val createdIso = doc.getTimestamp(
                        "createdAt",
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.toDate()?.toInstant()?.toString()
                        ?: doc.getString("createdAt")
                        ?: ""
                    NotificationItem(
                        id = doc.getString("id") ?: doc.id,
                        userId = doc.getString("userId") ?: userId,
                        actorId = doc.getString("actorId"),
                        actorDisplayName = doc.getString("actorDisplayName") ?: "LiveConnect",
                        actorUsername = doc.getString("actorUsername").orEmpty(),
                        actorAvatarUrl = doc.getString("actorAvatarUrl"),
                        type = NotificationType.fromWire(doc.getString("type")),
                        title = doc.getString("title").orEmpty(),
                        message = doc.getString("message").orEmpty(),
                        referenceId = doc.getString("referenceId"),
                        isRead = doc.getBoolean("isRead") == true,
                        createdAt = createdIso
                    )
                }

                if (initialSnapshotProcessed) {
                    for (item in remoteItems) {
                        if (!item.isRead && item.id !in knownNotificationIds) {
                            val isHighSignal = item.type == NotificationType.MESSAGE ||
                                item.type == NotificationType.CALL_AUDIO ||
                                item.type == NotificationType.CALL_VIDEO ||
                                item.type == NotificationType.FAMILY_MENTION ||
                                item.type == NotificationType.FAMILY_INVITE ||
                                item.type == NotificationType.FOLLOW_REQUEST ||
                                item.type == NotificationType.OFFICIAL_CHAT
                            if (!isAppInForeground && isHighSignal) {
                                postLocalAlertIfAllowed(
                                    title = item.title.ifBlank { item.actorDisplayName },
                                    body = item.message,
                                    notificationId = item.id.hashCode()
                                )
                            }
                        }
                    }
                }
                initialSnapshotProcessed = true
                knownNotificationIds.addAll(remoteItems.map { it.id })

                viewModelScope.launch {
                    repo.reconcileRemoteNotifications(userId, remoteItems)
                    val merged = repo.listNotifications(userId)
                    // Prefer rich actor metadata directly from Firestore snapshot where available
                    val remoteMap = remoteItems.associateBy { it.id }
                    val finalItems = merged.map { local ->
                        val rem = remoteMap[local.id]
                        if (rem != null) {
                            local.copy(
                                actorDisplayName = rem.actorDisplayName.ifBlank { local.actorDisplayName },
                                actorUsername = rem.actorUsername.ifBlank { local.actorUsername },
                                actorAvatarUrl = rem.actorAvatarUrl ?: local.actorAvatarUrl,
                                createdAt = rem.createdAt.ifBlank { local.createdAt }
                            )
                        } else local
                    }
                    _state.update {
                        it.copy(
                            items = finalItems,
                            unreadCount = finalItems.count { n -> !n.isRead }
                        )
                    }
                }
            }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "LiveConnect Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Calls, messages, follows, and account alerts"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onCleared() {
        super.onCleared()
        fsListener?.remove()
    }
}

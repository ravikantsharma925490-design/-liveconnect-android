package com.example.config

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

/**
 * Exact Firestore collection paths matching the existing LiveConnect project & firestore.rules.
 */
object FirestoreCollections {
    const val PUBLIC_PROFILES = "public_profiles"
    const val USERNAMES = "usernames"
    const val PHONE_CLAIMS = "phone_claims"
    const val USERS = "users"
    const val USER_PRIVATE = "private"
    const val USER_SECURITY = "security"
    const val USER_INBOX = "inbox"
    const val USER_INBOX_MESSAGES = "messages"
    const val USER_NOTIFICATIONS = "notifications"
    const val USER_DELETED_CALLS = "deleted_calls"
    const val USER_FAMILY_MEMBERSHIPS = "family_memberships"
    const val USER_FAMILY_INVITES = "family_invites"
    const val USER_FAMILY_DAILY_INVITES = "family_daily_invites"
    const val USER_OFFICIAL_CHAT_STATE = "official_chat_state"
    const val USER_OFFICIAL_DELETED_MESSAGES = "official_deleted_messages"

    const val FOLLOWS = "follows"
    const val FOLLOW_REQUESTS = "follow_requests"
    const val BLOCKS = "blocks"
    const val CONVERSATIONS = "conversations"
    const val CONVERSATION_MEMBERS = "members"
    const val CONVERSATION_TYPING = "typing"
    const val CALLS = "calls"
    const val CALL_ICE_CANDIDATES = "ice_candidates"
    const val FAMILIES = "families"
    const val FAMILY_MEMBERS = "members"
    const val FAMILY_MESSAGES = "messages"
    const val FAMILY_REQUESTS = "requests"
    const val FAMILY_TYPING = "typing"
    const val FAMILY_READS = "reads"
    const val FAMILY_INVITE_LINKS = "family_invite_links"

    const val PROBLEM_REPORTS = "problem_reports"
    const val USER_REPORTS = "user_reports"
    const val BANS = "bans"
    const val APPEALS = "appeals"
    const val AUDIT_LOGS = "audit_logs"
    const val ADMINS = "admins"
    const val APP_CONFIG = "app_config"
    const val BANNED_WORDS = "banned_words"
    const val OFFICIAL_MESSAGES = "official_messages"
    const val ANNOUNCEMENTS = "announcements"
    const val SUPPORT_TICKETS = "support_tickets"
    const val SUPPORT_TICKET_REPLIES = "replies"
    const val USER_WARNINGS = "user_warnings"
    const val VERIFICATION_REQUESTS = "verification_requests"

    const val TOTAL_ROOT_AND_SUB_COLLECTIONS = 39
}

/**
 * Initializes Firebase Firestore against the existing named LiveConnect database.
 * NEVER uses parameterless FirebaseFirestore.getInstance().
 */
object FirebaseClient {
    private const val TAG = "LiveConnectFirebase"

    @Volatile
    private var firestoreInstance: FirebaseFirestore? = null

    fun projectId(context: Context): String =
        context.getString(R.string.firebase_project_id)

    fun databaseId(context: Context): String =
        context.getString(R.string.firestore_database_id)

    fun ensureInitialized(context: Context): Boolean {
        return try {
            val appCtx = context.applicationContext
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx) != null
            } else {
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase initialization check failed: ${t.message}")
            false
        }
    }

    fun getFirestore(context: Context): FirebaseFirestore? {
        firestoreInstance?.let { return it }
        synchronized(this) {
            firestoreInstance?.let { return it }
            return try {
                val appCtx = context.applicationContext
                if (!ensureInitialized(appCtx)) return null
                val dbId = databaseId(appCtx)
                val instance = FirebaseFirestore.getInstance(dbId)
                val settings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder().build()
                    )
                    .build()
                instance.firestoreSettings = settings
                firestoreInstance = instance
                instance
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize named Firestore DB: ${t.message}", t)
                null
            }
        }
    }
}

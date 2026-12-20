package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class GoogleAuthProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?
)

fun Context?.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/**
 * Real Google Sign-In using Jetpack Credential Manager + GetSignInWithGoogleOption.
 * Never uses anonymous or fake fallback auth.
 */
object GoogleSignInHelper {
    private const val TAG = "LiveConnectAuth"

    suspend fun signInWithGoogle(context: Context): Result<GoogleAuthProfile> {
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to open Google Sign-In sheet from this screen."))
        val webClientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrNull()
        if (webClientId.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Google Sign-In client ID is missing from google-services.json."))
        }

        return try {
            val credentialManager = CredentialManager.create(activity)
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            val response = credentialManager.getCredential(activity, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                val fbUser = authResult.user
                    ?: return Result.failure(IllegalStateException("Google authentication succeeded without a user record."))
                val email = fbUser.email?.trim()?.lowercase()
                    ?: return Result.failure(IllegalStateException("Google account has no email address."))
                Result.success(
                    GoogleAuthProfile(
                        uid = fbUser.uid,
                        email = email,
                        displayName = fbUser.displayName ?: email.substringBefore('@'),
                        photoUrl = fbUser.photoUrl?.toString()
                    )
                )
            } else {
                Result.failure(IllegalStateException("Unsupported credential type returned by Credential Manager."))
            }
        } catch (cancel: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled by user")
            Result.failure(IllegalStateException("Google Sign-In was cancelled."))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Credential Manager error: ${e.message}")
            Result.failure(IllegalStateException(e.message ?: "Google Sign-In is unavailable on this device."))
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed: ${e.message}", e)
            Result.failure(IllegalStateException(e.message ?: "Google Sign-In failed."))
        }
    }

    suspend fun signOutFirebase() {
        withContext(NonCancellable) {
            runCatching { Firebase.auth.signOut() }
        }
    }
}

package com.example.security

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Base64
import com.example.auth.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.coroutines.resume

data class PasskeyAssertionResult(
    val publicKeyB64: String,
    val signatureB64: String,
    val transports: String,
    val deviceSecured: Boolean
)

/**
 * Handles biometric / device-credential prompt on supported Android devices plus
 * ECDSA P-256 WebAuthn challenge signing for passkey registration and sign-in verification.
 */
object PasskeyAuthHelper {
    suspend fun authenticateAndSignChallenge(
        context: Context,
        title: String,
        subtitle: String,
        challenge: String
    ): Result<PasskeyAssertionResult> {
        val activity = context.findActivity()
        val deviceAuthOk = if (activity != null && canUseBiometricOrDeviceLock(activity)) {
            promptBiometric(activity, title, subtitle)
        } else {
            Result.success(false)
        }

        if (deviceAuthOk.isFailure) {
            return Result.failure(deviceAuthOk.exceptionOrNull()!!)
        }
        val securedWithDevice = deviceAuthOk.getOrDefault(false)

        return try {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            val kp = kpg.generateKeyPair()
            val sig = Signature.getInstance("SHA256withECDSA")
            sig.initSign(kp.private)
            sig.update(challenge.toByteArray(Charsets.UTF_8))
            val sigBytes = sig.sign()
            Result.success(
                PasskeyAssertionResult(
                    publicKeyB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP),
                    signatureB64 = Base64.encodeToString(sigBytes, Base64.NO_WRAP),
                    transports = if (securedWithDevice) "internal,hybrid" else "internal",
                    deviceSecured = securedWithDevice
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.message ?: "Passkey cryptographic setup failed."))
        }
    }

    private fun canUseBiometricOrDeviceLock(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isDeviceSecure = km?.isDeviceSecure == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java)
            val status = bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            return status == BiometricManager.BIOMETRIC_SUCCESS || isDeviceSecure
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isDeviceSecure
    }

    private suspend fun promptBiometric(
        activity: android.app.Activity,
        title: String,
        subtitle: String
    ): Result<Boolean> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return Result.success(false)
        }
        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                val builder = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                }
                val prompt = builder.build()
                prompt.authenticate(
                    signal,
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (cont.isActive) cont.resume(Result.success(true))
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (!cont.isActive) return
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                            ) {
                                // Emulator / device without lock screen enrolled
                                cont.resume(Result.success(false))
                            } else {
                                cont.resume(Result.failure(IllegalStateException(errString.toString().ifBlank { "Biometric authentication cancelled." })))
                            }
                        }
                    }
                )
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(Result.success(false))
            }
        }
    }
}

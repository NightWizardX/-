package com.nwx.expensetracker.security

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Fingerprint or face unlock through the system's BiometricPrompt, at the "strong" (class 3) level.
 * BiometricPrompt has to be made in the activity's onCreate, so MainActivity makes this.
 */
class Biometrics(private val activity: FragmentActivity) {
    private var pending: ((Boolean) -> Unit)? = null

    private val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = finish(true)

            // Cancelled, "use PIN", too many tries... (a finger that doesn't match keeps the prompt open)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = finish(false)
        },
    )

    private fun finish(ok: Boolean) {
        val callback = pending
        pending = null
        callback?.invoke(ok)
    }

    /** Whether the phone has a strong fingerprint or face unlock set up. */
    fun available(): Boolean =
        BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    /** [negative]: the button that closes the prompt; on the lock screen it leads to the PIN pad. */
    fun authenticate(title: String, negative: String = "ใช้ PIN", onResult: (Boolean) -> Unit) {
        pending = onResult
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(negative)
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .build()
        )
    }
}

/** Null outside MainActivity (previews). */
val LocalBiometrics = staticCompositionLocalOf<Biometrics?> { null }

/** Whether the phone itself has a PIN, pattern or password: then "forgot PIN" can be confirmed with it. */
fun deviceIsSecure(context: Context): Boolean =
    context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

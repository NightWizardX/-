package com.nwx.expensetracker.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Asks the phone who is holding it: a fingerprint or face, or the phone's own screen lock. An
 * interface, so that tests can answer in the phone's place.
 */
interface DeviceAuth {
    /** Whether the phone has a strong fingerprint or face unlock set up. */
    fun biometricAvailable(): Boolean

    /** Fingerprint or face only. [negative]: the button that closes the prompt; on the lock screen it leads to the PIN pad. */
    fun askBiometric(title: String, negative: String = "ใช้ PIN", onResult: (Boolean) -> Unit)

    /** What [askScreenLock] would accept on this phone right now. */
    fun screenLock(): ScreenLock

    /** The phone's own PIN, pattern or password. With [ScreenLock.OR_BIOMETRIC], a fingerprint or face as well. */
    fun askScreenLock(title: String, message: String, onResult: (Boolean) -> Unit)
}

enum class ScreenLock {
    /** The phone has no PIN, pattern or password. */
    NONE,

    /**
     * Android 8–10 with a fingerprint or face set up: the system takes that in place of the screen
     * lock, and doesn't tell the app which of the two it was.
     */
    OR_BIOMETRIC,

    /** Only the PIN, pattern or password is accepted. */
    ONLY,
}

/** The system's own prompts. BiometricPrompt has to be made in the activity's onCreate, so MainActivity makes this. */
class SystemDeviceAuth(private val activity: FragmentActivity) : DeviceAuth {
    private var pending: ((Boolean) -> Unit)? = null
    private var screenLockAsked = false

    private val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                finish(!screenLockAsked || result.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL)

            // Cancelled, "use PIN", too many tries... (a finger that doesn't match keeps the prompt open)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (screenLockAsked && errorCode !in CANCELLED) Toast.makeText(activity, errString, Toast.LENGTH_LONG).show()
                finish(false)
            }
        },
    )

    /** Asks for the screen lock before Android 11, where BiometricPrompt can't ask for it alone. */
    private val confirmScreenLock = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finish(it.resultCode == Activity.RESULT_OK)
    }

    private fun finish(ok: Boolean) {
        val callback = pending
        pending = null
        callback?.invoke(ok)
    }

    override fun biometricAvailable(): Boolean = canUse(BIOMETRIC_STRONG)

    private fun canUse(authenticators: Int): Boolean =
        BiometricManager.from(activity).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    override fun askBiometric(title: String, negative: String, onResult: (Boolean) -> Unit) {
        pending = onResult
        screenLockAsked = false
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText(negative)
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .build()
        )
    }

    override fun screenLock(): ScreenLock = when {
        !deviceIsSecure(activity) -> ScreenLock.NONE
        Build.VERSION.SDK_INT >= 30 -> ScreenLock.ONLY
        canUse(BIOMETRIC_WEAK) -> ScreenLock.OR_BIOMETRIC
        else -> ScreenLock.ONLY
    }

    override fun askScreenLock(title: String, message: String, onResult: (Boolean) -> Unit) {
        pending = onResult
        screenLockAsked = true
        if (Build.VERSION.SDK_INT >= 30) {
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(message)
                    .setAllowedAuthenticators(DEVICE_CREDENTIAL)
                    .build()
            )
        } else {
            @Suppress("DEPRECATION") // the only way to ask for the screen lock on these versions
            val intent = activity.getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(title, message)
            if (intent != null) confirmScreenLock.launch(intent) else finish(false)
        }
    }

    private companion object {
        /** The user closed the prompt, or left the app: nothing to explain. */
        val CANCELLED = setOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
        )
    }
}

/** Null outside MainActivity (previews). */
val LocalDeviceAuth = staticCompositionLocalOf<DeviceAuth?> { null }

/** Whether the phone itself has a PIN, pattern or password: then "forgot PIN" can be confirmed with it. */
fun deviceIsSecure(context: Context): Boolean =
    context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

package com.nwx.expensetracker.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** HMAC-SHA256 with a secret key; the app lock stores only HMAC(salt, PIN). */
interface PinMac {
    fun mac(data: ByteArray): ByteArray

    /** Forgets the key (lock turned off, or all data deleted). */
    fun delete()
}

/**
 * The key lives in the Android Keystore (the secure element when the phone has one) and can't be
 * exported, so guessing the PIN needs this phone and goes through the app's waits.
 */
internal class KeystorePinMac : PinMac {
    override fun mac(data: ByteArray): ByteArray =
        Mac.getInstance(ALGORITHM).apply { init(key()) }.doFinal(data)

    override fun delete() {
        runCatching { keyStore().deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return generate(strongBox = true).also { Mac.getInstance(ALGORITHM).apply { init(it) }.doFinal(ByteArray(1)) }
            } catch (e: Exception) {
                // No secure element (StrongBoxUnavailableException), or one that can't do this: use the TEE.
                delete()
            }
        }
        return generate(strongBox = false)
    }

    private fun generate(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .apply { if (strongBox && Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "pin-mac"
        const val ALGORITHM = "HmacSHA256"
    }
}

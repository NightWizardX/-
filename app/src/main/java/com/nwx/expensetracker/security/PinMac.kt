package com.nwx.expensetracker.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.KeyStoreException
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** HMAC-SHA256 with a secret key; the app lock stores only HMAC(salt, PIN). */
interface PinMac {
    /**
     * With the key of the PIN that is set. Throws if the key is gone or the Keystore fails: that
     * says nothing about whether a PIN is right.
     */
    fun mac(data: ByteArray): ByteArray

    /** For setting a PIN: makes a key if there is none, and replaces one that no longer works. */
    fun macForNewPin(data: ByteArray): ByteArray

    /** Forgets the key (lock turned off, or all data deleted). */
    fun delete()
}

/**
 * The key lives in the Android Keystore (the secure element when the phone has one) and can't be
 * exported, so guessing the PIN needs this phone and goes through the app's waits.
 */
internal class KeystorePinMac : PinMac {
    override fun mac(data: ByteArray): ByteArray = hmac(existingKey() ?: throw KeyStoreException("the PIN's key is gone"), data)

    override fun macForNewPin(data: ByteArray): ByteArray {
        // A key that works stays: until the new PIN is saved, the old one must still open the app.
        runCatching { existingKey()?.let { return hmac(it, data) } }
        delete()
        return hmac(newKey(), data)
    }

    override fun delete() {
        runCatching { keyStore().deleteEntry(ALIAS) }
    }

    private fun hmac(key: SecretKey, data: ByteArray): ByteArray = Mac.getInstance(ALGORITHM).apply { init(key) }.doFinal(data)

    private fun existingKey(): SecretKey? = keyStore().getKey(ALIAS, null) as? SecretKey

    private fun newKey(): SecretKey {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return generate(strongBox = true).also { hmac(it, ByteArray(1)) }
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

package com.nwx.expensetracker.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The database key: 32 random bytes, kept only wrapped (AES-256-GCM) by a key that never leaves the
 * Android Keystore. The wrapped copy lives in noBackupFilesDir, so it is never backed up or transferred,
 * and a copy of the app's files is useless without this phone's Keystore.
 */
internal object DbKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "db-key-wrap"
    private const val FILE = "db.key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** File layout: format byte, 12-byte IV, the wrapped key with its 16-byte tag. */
    private const val FORMAT: Byte = 1
    private const val KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val FILE_BYTES = 1 + IV_BYTES + KEY_BYTES + TAG_BITS / 8

    /** The stored key can't be unwrapped: the Keystore lost its key, or the key file is damaged. */
    class UnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, FILE))

    fun exists(context: Context): Boolean = file(context).baseFile.exists()

    /**
     * Unwraps the stored key. Never makes a new one in its place: a new key can't open the
     * database the old one encrypted.
     */
    fun load(context: Context): ByteArray {
        val blob = try {
            file(context).readFully()
        } catch (e: IOException) {
            throw UnavailableException("can't read the key file", e)
        }
        if (blob.size != FILE_BYTES || blob[0] != FORMAT) throw UnavailableException("unexpected key file")
        try {
            val wrapKey = keyStore().getKey(ALIAS, null) as? SecretKey
                ?: throw UnavailableException("the Keystore key is gone")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(TAG_BITS, blob, 1, IV_BYTES))
            cipher.updateAAD(blob, 0, 1)
            return cipher.doFinal(blob, 1 + IV_BYTES, blob.size - 1 - IV_BYTES)
        } catch (e: UnavailableException) {
            throw e
        } catch (e: Exception) {
            // AEADBadTagException, KeyPermanentlyInvalidatedException, a Keystore that fails (ProviderException)...
            throw UnavailableException("the Keystore can't unwrap the key", e)
        }
    }

    /**
     * Makes a new random key and stores it wrapped, replacing any earlier one. Only for when there
     * is no database that needs the earlier key.
     */
    fun create(context: Context): ByteArray {
        val key = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val blob = wrap(key, newWrappingKey())
        val file = file(context)
        val out = file.startWrite()
        try {
            out.write(blob)
            file.finishWrite(out) // flushes to disk before it replaces the old file
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
        return key
    }

    /** "Delete all data": once the Keystore key is gone, nothing can open the old database again. */
    fun destroy(context: Context) {
        runCatching { keyStore().deleteEntry(ALIAS) }
        file(context).delete()
    }

    private fun wrap(key: ByteArray, wrapKey: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey) // the Keystore picks a fresh random IV
        cipher.updateAAD(byteArrayOf(FORMAT))
        val sealed = cipher.doFinal(key)
        check(cipher.iv.size == IV_BYTES) { "unexpected IV size" }
        return byteArrayOf(FORMAT) + cipher.iv + sealed
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    /** A new wrapping key, in the phone's secure element (StrongBox) when it has one that works. */
    private fun newWrappingKey(): SecretKey {
        runCatching { keyStore().deleteEntry(ALIAS) }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return generate(strongBox = true).also(::selfTest)
            } catch (e: Exception) {
                // StrongBoxUnavailableException (no secure element), or one that can't do AES-GCM:
                // the Keystore in the phone's trusted environment (TEE) is used instead.
                runCatching { keyStore().deleteEntry(ALIAS) }
            }
        }
        return generate(strongBox = false).also(::selfTest)
    }

    private fun generate(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .apply { if (strongBox && Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    /** Wraps and unwraps a throwaway key, so a key the hardware can't really use is caught now. */
    private fun selfTest(wrapKey: SecretKey) {
        val probe = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val blob = wrap(probe, wrapKey)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(TAG_BITS, blob, 1, IV_BYTES))
        cipher.updateAAD(blob, 0, 1)
        check(cipher.doFinal(blob, 1 + IV_BYTES, blob.size - 1 - IV_BYTES).contentEquals(probe)) { "self-test failed" }
    }
}

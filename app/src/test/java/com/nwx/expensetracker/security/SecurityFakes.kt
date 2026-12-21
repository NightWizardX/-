package com.nwx.expensetracker.security

import java.security.KeyStoreException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Clocks that move only when a test moves them. */
internal class FakeClock : LockClock {
    var wall = 1_764_045_000_000L
    var elapsed = 5_000_000L
    var boot = 7
    override fun wallMs() = wall
    override fun elapsedMs() = elapsed
    override fun bootCount() = boot
    fun advance(ms: Long) {
        wall += ms
        elapsed += ms
    }
}

/** Stands in for the Keystore, which only a phone has. */
internal class SoftwareMac : PinMac {
    private var made = 0
    private var key: SecretKeySpec? = null

    /** Thrown instead of an answer, like a Keystore that doesn't work. */
    var failure: Exception? = null

    override fun mac(data: ByteArray): ByteArray {
        failure?.let { throw it }
        return hmac(key ?: throw KeyStoreException("no key"), data)
    }

    override fun macForNewPin(data: ByteArray): ByteArray {
        failure?.let { throw it }
        return hmac(key ?: SecretKeySpec(ByteArray(32) { (++made + it).toByte() }, "HmacSHA256").also { key = it }, data)
    }

    override fun delete() {
        key = null
    }

    private fun hmac(key: SecretKeySpec, data: ByteArray) = Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(data)
}

/** Answers for the phone's fingerprint reader and screen lock. */
internal class FakeDeviceAuth(
    var biometrics: Boolean = false,
    var lock: ScreenLock = ScreenLock.ONLY,
) : DeviceAuth {
    /** The prompts on screen, with the callback that closes each. */
    var biometricPrompt: ((Boolean) -> Unit)? = null
    var screenLockPrompt: ((Boolean) -> Unit)? = null

    override fun biometricAvailable() = biometrics

    override fun askBiometric(title: String, negative: String, onResult: (Boolean) -> Unit) {
        biometricPrompt = onResult
    }

    override fun screenLock() = lock

    override fun askScreenLock(title: String, message: String, onResult: (Boolean) -> Unit) {
        screenLockPrompt = onResult
    }
}

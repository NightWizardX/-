package com.nwx.expensetracker.security

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStoreException

/** The PIN check with the real Keystore HMAC key. */
@RunWith(AndroidJUnit4::class)
class AppLockDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("app_lock_device_test", Context.MODE_PRIVATE)
    private val mac = KeystorePinMac()

    private val clock = object : LockClock {
        override fun wallMs() = System.currentTimeMillis()
        override fun elapsedMs() = SystemClock.elapsedRealtime()
        override fun bootCount() = 1
    }

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
        mac.delete()
    }

    @After
    fun tearDown() = setUp()

    @Test
    fun thePinOpensTheLockAndAWrongOneDoesNot() {
        val lock = AppLock(prefs, mac, clock)
        lock.setPin("482915")
        lock.lockNow()
        assertTrue(lock.tryPin("482916") is AppLock.Result.Wrong)
        assertTrue(lock.locked.value)
        assertEquals(AppLock.Result.Unlocked, lock.tryPin("482915"))
        assertFalse(lock.locked.value)

        // A new process, the same Keystore key.
        val again = AppLock(prefs, KeystorePinMac(), clock)
        assertTrue(again.locked.value)
        assertEquals(AppLock.Result.Unlocked, again.tryPin("482915"))
    }

    @Test
    fun theStoredValueDependsOnTheKeystoreKey() {
        val pin = "482915".toByteArray()
        val first = mac.macForNewPin(pin)
        assertEquals(32, first.size)
        assertTrue(first.contentEquals(mac.mac(pin)))
        // Setting another PIN keeps a key that works, so the old PIN is good until the new one is saved.
        assertTrue(first.contentEquals(mac.macForNewPin(pin)))
        // Turning the lock off deletes the key: the old stored value is worth nothing.
        mac.delete()
        assertThrows(KeyStoreException::class.java) { mac.mac(pin) }
        assertNotEquals(first.toList(), mac.macForNewPin(pin).toList())
    }
}

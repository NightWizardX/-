package com.nwx.expensetracker.security

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.ProviderException

/** The app lock's PIN checks and waits. The Keystore is replaced by an ordinary HMAC key. */
@RunWith(RobolectricTestRunner::class)
class AppLockTest {
    private lateinit var prefs: SharedPreferences
    private val clock = FakeClock()
    private val mac = SoftwareMac()

    @Before
    fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("lock-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    /** The same stored settings in a new process. */
    private fun newProcess() = AppLock(prefs, mac, clock)

    private fun wrong(lock: AppLock, times: Int) = List(times) { lock.tryPin("000001") }.last()

    @Test
    fun offUntilAPinIsSetThenEveryNewProcessStartsLocked() {
        val lock = newProcess()
        assertFalse(lock.enabled)
        assertFalse(lock.locked.value)
        lock.setPin("482915")
        assertTrue(lock.enabled)
        assertFalse("setting the PIN doesn't lock the user out", lock.locked.value)

        val restarted = newProcess()
        assertTrue(restarted.locked.value)
        assertTrue(restarted.tryPin("482915") is AppLock.Result.Unlocked)
        assertFalse(restarted.locked.value)
    }

    @Test
    fun thePinItselfIsNotStored() {
        newProcess().setPin("482915")
        assertTrue(prefs.all.values.none { it.toString().contains("482915") })
    }

    @Test
    fun wrongPinsMakeTheUserWaitLongerAndLonger() {
        val lock = newProcess().apply { setPin("482915") }
        lock.lockNow()
        assertEquals(AppLock.Result.Wrong(triesLeft = 3, waitMs = 0), lock.tryPin("482916"))
        assertEquals(AppLock.Result.Wrong(triesLeft = 0, waitMs = 0), wrong(lock, 3))
        assertEquals(AppLock.Result.Wrong(triesLeft = 0, waitMs = 30_000), lock.tryPin("123123"))

        // While waiting not even the right PIN is checked.
        assertEquals(AppLock.Result.Wait(30_000), lock.tryPin("482915"))
        assertTrue(lock.locked.value)
        clock.advance(29_999)
        assertEquals(AppLock.Result.Wait(1), lock.tryPin("482915"))

        clock.advance(1)
        assertEquals(60_000L, (lock.tryPin("000000") as AppLock.Result.Wrong).waitMs)
        clock.advance(60_000)
        assertEquals(5 * 60_000L, (lock.tryPin("000000") as AppLock.Result.Wrong).waitMs)
        clock.advance(5 * 60_000)
        assertEquals(15 * 60_000L, (lock.tryPin("000000") as AppLock.Result.Wrong).waitMs)
        clock.advance(15 * 60_000)
        assertEquals(15 * 60_000L, (lock.tryPin("000000") as AppLock.Result.Wrong).waitMs)

        // The right PIN starts the count again.
        clock.advance(15 * 60_000)
        assertEquals(AppLock.Result.Unlocked, lock.tryPin("482915"))
        assertEquals(AppLock.Result.Wrong(triesLeft = 3, waitMs = 0), lock.tryPin("000000"))
    }

    @Test
    fun closingTheAppDoesNotEndTheWait() {
        val lock = newProcess().apply { setPin("482915") }
        wrong(lock, AppLock.FREE_TRIES + 1)
        clock.advance(10_000)
        assertEquals(20_000L, newProcess().waitRemainingMs())
    }

    @Test
    fun afterARestartTheClockCountsButNeverForLongerThanTheWait() {
        val lock = newProcess().apply { setPin("482915") }
        wrong(lock, AppLock.FREE_TRIES + 1) // 30 s
        clock.boot++
        clock.elapsed = 1_000
        clock.wall += 10_000
        assertEquals(20_000L, newProcess().waitRemainingMs())
        // Setting the clock back a day doesn't make the wait a day long...
        clock.wall -= 86_400_000
        assertEquals(30_000L, newProcess().waitRemainingMs())
        // ...and forward only helps after a restart, where the clock is all there is.
        clock.wall += 86_400_000 + 20_000
        assertEquals(0L, newProcess().waitRemainingMs())
    }

    @Test
    fun locksAgainAfterAMinuteInTheBackground() {
        val lock = newProcess().apply { setPin("482915") }
        lock.onBackground()
        clock.advance(59_000)
        lock.onForeground()
        assertFalse(lock.locked.value)

        lock.onBackground()
        clock.advance(60_000)
        lock.onForeground()
        assertTrue(lock.locked.value)
    }

    @Test
    fun immediatelyLocksAsSoonAsTheAppIsLeft() {
        val lock = newProcess().apply { setPin("482915") }
        lock.timeoutMs = 0
        lock.onBackground()
        assertTrue(lock.locked.value)
    }

    @Test
    fun withoutAPinNothingLocks() {
        val lock = newProcess()
        lock.onBackground()
        clock.advance(3_600_000)
        lock.onForeground()
        lock.lockNow()
        assertFalse(lock.locked.value)
    }

    @Test
    fun turningTheLockOffForgetsThePin() {
        val lock = newProcess().apply { setPin("482915") }
        lock.biometricEnabled = true
        lock.disable()
        assertFalse(lock.enabled)
        assertFalse(lock.biometricEnabled)
        assertFalse(newProcess().locked.value)
        assertTrue(prefs.all.keys.none { it.startsWith("pin_") })
    }

    @Test
    fun aNewPinReplacesTheOldOne() {
        val lock = newProcess().apply { setPin("482915") }
        lock.setPin("730264")
        lock.lockNow()
        assertTrue(lock.tryPin("482915") is AppLock.Result.Wrong)
        assertEquals(AppLock.Result.Unlocked, lock.tryPin("730264"))
    }

    @Test
    fun aFailingKeystoreIsNotAWrongPin() {
        val lock = newProcess().apply { setPin("482915") }
        lock.lockNow()
        mac.failure = ProviderException("Keystore operation failed")
        repeat(AppLock.FREE_TRIES + 2) { assertEquals(AppLock.Result.Unavailable, lock.tryPin("482915")) }
        assertTrue(lock.locked.value)

        // No wait has started, and the PIN works again as soon as the Keystore does.
        mac.failure = null
        assertEquals(0L, lock.waitRemainingMs())
        assertEquals(AppLock.Result.Unlocked, lock.tryPin("482915"))
    }

    @Test
    fun aLostKeyOpensNothingUntilANewPinIsSet() {
        // E.g. the app's files copied to another phone, which has none of this one's keys.
        newProcess().setPin("482915")
        mac.delete()
        val lock = newProcess()
        assertEquals(AppLock.Result.Unavailable, lock.tryPin("482915"))
        assertTrue(lock.locked.value)
        lock.setPin("730264")
        lock.lockNow()
        assertTrue(lock.tryPin("482915") is AppLock.Result.Wrong)
        assertEquals(AppLock.Result.Unlocked, lock.tryPin("730264"))
    }

    @Test
    fun biometricUnlocksAndClearsTheCount() {
        val lock = newProcess().apply { setPin("482915") }
        lock.lockNow()
        wrong(lock, AppLock.FREE_TRIES + 1)
        lock.unlockWithBiometric()
        assertFalse(lock.locked.value)
        assertEquals(0L, lock.waitRemainingMs())
    }

    @Test
    fun weakAndMalformedPins() {
        listOf("000000", "111111", "123456", "234567", "987654", "654321").forEach { assertTrue(it, AppLock.isWeakPin(it)) }
        listOf("482915", "112233", "135790", "123457").forEach { assertFalse(it, AppLock.isWeakPin(it)) }
        listOf("12345", "1234567", "12345a", "١٢٣٤٥٦", "").forEach { assertFalse(it, AppLock.isValidPin(it)) }
    }

    @Test
    fun resetForgetsEverything() {
        val lock = newProcess().apply { setPin("482915") }
        lock.blockScreenshots = true
        lock.asked = true
        lock.reset()
        assertFalse(lock.enabled)
        assertFalse(lock.blockScreenshots)
        assertFalse(lock.asked)
        assertTrue(prefs.all.isEmpty())
    }
}

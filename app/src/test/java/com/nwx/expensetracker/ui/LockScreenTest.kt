package com.nwx.expensetracker.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.FakeClock
import com.nwx.expensetracker.security.FakeDeviceAuth
import com.nwx.expensetracker.security.LocalDeviceAuth
import com.nwx.expensetracker.security.ScreenLock
import com.nwx.expensetracker.security.SoftwareMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What opens the app, and what doesn't: the PIN pad, fingerprint or face, and "forgot PIN". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class LockScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val auth = FakeDeviceAuth()
    private lateinit var lock: AppLock
    private var deleted = false

    @Before
    fun setUp() {
        val prefs = rule.activity.getSharedPreferences("lock-screen-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        lock = AppLock(prefs, SoftwareMac(), FakeClock())
        lock.setPin(PIN)
        lock.lockNow()
    }

    private fun show() = rule.setContent {
        AppTheme {
            CompositionLocalProvider(LocalDeviceAuth provides auth) {
                val locked by lock.locked.collectAsState()
                if (locked) LockScreen(lock, onDeleteEverything = { deleted = true }) else Text(THE_APP)
            }
        }
    }

    private fun waitFor(text: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun isShown(text: String): Boolean {
        rule.waitForIdle()
        return rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun type(pin: String) = pin.forEach { rule.onNodeWithText(it.toString()).performClick() }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()

    private fun answer(prompt: ((Boolean) -> Unit)?, ok: Boolean) = rule.runOnUiThread { checkNotNull(prompt)(ok) }

    @Test
    fun onlyTheRightPinOpensTheApp() {
        show()
        type("111222")
        waitFor("PIN ไม่ถูกต้อง")
        assertFalse(isShown(THE_APP))
        type(PIN)
        waitFor(THE_APP)
    }

    @Test
    fun forgotPinStaysLockedUntilTheNewPinIsSaved() {
        show()
        tap("ลืม PIN?")
        answer(auth.screenLockPrompt, ok = true)
        waitFor("ตั้ง PIN ใหม่")
        assertTrue("the phone's screen lock alone doesn't open the app", lock.locked.value)

        type(NEW_PIN)
        waitFor("ใส่ PIN เดิมอีกครั้ง")
        assertTrue(lock.locked.value)
        type(NEW_PIN)
        waitFor(THE_APP)

        rule.runOnUiThread { lock.lockNow() }
        assertTrue(lock.tryPin(PIN) is AppLock.Result.Wrong)
        assertEquals(AppLock.Result.Unlocked, lock.tryPin(NEW_PIN))
    }

    @Test
    fun cancellingTheNewPinGoesBackToTheLock() {
        show()
        tap("ลืม PIN?")
        answer(auth.screenLockPrompt, ok = true)
        waitFor("ตั้ง PIN ใหม่")
        tap("ยกเลิก")
        waitFor("ใส่ PIN เพื่อเปิดบันทึกรายจ่าย")
        assertTrue(lock.locked.value)

        tap("ลืม PIN?")
        answer(auth.screenLockPrompt, ok = true)
        waitFor("ตั้ง PIN ใหม่")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("ใส่ PIN เพื่อเปิดบันทึกรายจ่าย")
        assertTrue(lock.locked.value)
        assertFalse(isShown(THE_APP))
    }

    @Test
    fun aRefusedScreenLockChangesNothing() {
        show()
        tap("ลืม PIN?")
        answer(auth.screenLockPrompt, ok = false)
        assertFalse(isShown("ตั้ง PIN ใหม่"))
        assertTrue(lock.locked.value)
    }

    @Test
    fun leavingTheAppForgetsThatTheScreenLockWasGiven() {
        show()
        tap("ลืม PIN?")
        answer(auth.screenLockPrompt, ok = true)
        waitFor("ตั้ง PIN ใหม่")
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("ใส่ PIN เพื่อเปิดบันทึกรายจ่าย")
        assertTrue(lock.locked.value)
    }

    /** Android 8–10 take a fingerprint instead of the screen lock, even one the app was told not to accept. */
    @Test
    fun aFingerprintTheAppDoesNotAcceptCannotSetANewPin() {
        auth.lock = ScreenLock.OR_BIOMETRIC
        show()
        tap("ลืม PIN?")
        waitFor("ลบลายนิ้วมือและใบหน้าที่ลงทะเบียนไว้")
        assertNull(auth.screenLockPrompt)
        tap("ยกเลิก")

        // With fingerprint unlock on, the fingerprint opens the app anyway.
        lock.biometricEnabled = true
        tap("ลืม PIN?")
        assertNotNull(auth.screenLockPrompt)
    }

    @Test
    fun withoutAScreenLockTheOnlyWayOnIsDeletingEverything() {
        auth.lock = ScreenLock.NONE
        show()
        tap("ลืม PIN?")
        waitFor("เครื่องนี้ไม่ได้ตั้งรหัสล็อกหน้าจอ")
        assertNull(auth.screenLockPrompt)
        tap("ลบข้อมูลทั้งหมด")
        waitFor("ลบข้อมูลทั้งหมดถาวร?")
        assertFalse(deleted)
        tap("ลบทั้งหมด")
        rule.waitForIdle()
        assertTrue(deleted)
    }

    @Test
    fun fingerprintIsAskedForOnlyWhenTurnedOn() {
        auth.biometrics = true
        show()
        rule.waitForIdle()
        assertNull(auth.biometricPrompt)
    }

    @Test
    fun aFingerprintOpensTheAppWhenTurnedOn() {
        auth.biometrics = true
        lock.biometricEnabled = true
        show()
        rule.waitForIdle()
        answer(auth.biometricPrompt, ok = true)
        waitFor(THE_APP)
    }

    private companion object {
        const val PIN = "482915"
        const val NEW_PIN = "730264"
        const val THE_APP = "THE APP"
    }
}

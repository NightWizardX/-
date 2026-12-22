package com.nwx.expensetracker.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.FakeClock
import com.nwx.expensetracker.security.FakeDeviceAuth
import com.nwx.expensetracker.security.LocalDeviceAuth
import com.nwx.expensetracker.security.SoftwareMac
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings that decide who can open the app are changed only by someone who knows the PIN. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class SecurityScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val auth = FakeDeviceAuth(biometrics = true)
    private lateinit var lock: AppLock

    @Before
    fun setUp() {
        val prefs = rule.activity.getSharedPreferences("security-screen-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        lock = AppLock(prefs, SoftwareMac(), FakeClock())
        lock.setPin("482915")
        rule.setContent {
            AppTheme {
                CompositionLocalProvider(LocalDeviceAuth provides auth) {
                    SecurityScreen(lock, onBack = {}, onSetPin = {})
                }
            }
        }
    }

    private fun waitFor(text: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun type(pin: String) = pin.forEach { rule.onNodeWithText(it.toString()).performClick() }

    @Test
    fun fingerprintUnlockIsTurnedOnOnlyWithThePin() {
        rule.onNodeWithText("ปลดล็อกด้วยลายนิ้วมือหรือใบหน้า", substring = true).performClick()
        rule.waitForIdle()
        assertNull("a fingerprint alone must not turn it on", auth.biometricPrompt)

        type("111222")
        waitFor("PIN ไม่ถูกต้อง")
        assertNull(auth.biometricPrompt)
        assertFalse(lock.biometricEnabled)

        type("482915")
        rule.waitUntil(10_000) { auth.biometricPrompt != null }
        assertFalse("not before the fingerprint has worked once", lock.biometricEnabled)
        rule.runOnUiThread { auth.biometricPrompt!!(true) }
        assertTrue(lock.biometricEnabled)
    }
}

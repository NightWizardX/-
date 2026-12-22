package com.nwx.expensetracker

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
import com.nwx.expensetracker.data.toMillis
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.FakeClock
import com.nwx.expensetracker.security.SoftwareMac
import com.nwx.expensetracker.ui.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Moving between the screens: what is kept, what is lost, and what the back gesture does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class AppTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val restoration = StateRestorationTester(rule)

    private lateinit var repo: Repository
    private lateinit var lock: AppLock
    private val today = LocalDate.now()
    private val request = mutableStateOf<Request?>(null)
    private var covered by mutableStateOf(false)

    /** The photo picker: how often it was opened, and what the user picks. */
    private var pickerOpened = 0
    private var picked: Uri? = null
    private val photoPicker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                pickerOpened++
                dispatchResult(requestCode, picked)
            }
        }
    }

    @Before
    fun setUp() {
        repo = testRepository(rule.activity)
        repo.planCardDismissed = Repository.INVITE_DISMISSED
        val prefs = rule.activity.getSharedPreferences("app-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        lock = AppLock(prefs, SoftwareMac(), FakeClock())
        lock.asked = true
    }

    private fun start() {
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides photoPicker) {
                AppTheme {
                    // As in Root: while the lock screen covers the app only its saved state is kept.
                    val holder = rememberSaveableStateHolder()
                    if (covered) {
                        Text(LOCKED)
                    } else {
                        holder.SaveableStateProvider("app") { App(repo, lock, request, mutableToday, onDeleteEverything = {}) }
                    }
                }
            }
        }
        waitFor(DASHBOARD)
    }

    private val mutableToday = mutableStateOf(today)

    private fun isShown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.waitForIdle(); isShown(text) }
        rule.waitForIdle()
    }

    private fun addExpenses(count: Int) = repeat(count) { i ->
        repo.saveExpense(Expense(amount = 1_000, categoryId = 1, note = "รายการที่ $i", time = today.atTime(23 - i / 60, 59 - i % 60).toMillis()))
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription("ตั้งค่า").performClick()
        waitFor(SECURITY)
    }

    private fun pressBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun theListIsWhereItWasWhenComingBack() {
        addExpenses(40)
        start()
        waitFor("฿400")
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("รายการที่ 30"))
        val top = rule.onNodeWithText("รายการที่ 30").fetchSemanticsNode().boundsInRoot.top
        openSettings()
        assertFalse(isShown("รายการที่ 30"))

        // In the first frame that shows the dashboard again, not only once the expenses have been read again.
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        repeat(10) { if (!isShown(DASHBOARD)) rule.mainClock.advanceTimeByFrame() }
        assertTrue(isShown(DASHBOARD))
        assertTrue(isShown("รายการที่ 30"))
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(top, rule.onNodeWithText("รายการที่ 30").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        assertFalse(isShown(SECURITY))
    }

    @Test
    fun aChangeMadeOnAnotherScreenShowsAfterwards() {
        addExpenses(1)
        start()
        waitFor("฿10")
        openSettings()
        repo.saveExpense(Expense(amount = 2_500, categoryId = 1, note = "ใหม่", time = today.atTime(8, 0).toMillis()))
        pressBack()
        waitFor("฿35")
    }

    @Test
    fun whatWasTypedSurvivesTheLockScreenAndARestart() {
        start()
        rule.onNodeWithContentDescription(ADD).performClick()
        waitFor(NOTE)
        rule.onNodeWithText(NOTE).performScrollTo().performTextInput("ข้าวมันไก่")

        covered = true
        waitFor(LOCKED)
        assertFalse(isShown("ข้าวมันไก่"))
        covered = false
        waitFor("ข้าวมันไก่")

        restoration.emulateSavedInstanceStateRestore()
        waitFor("ข้าวมันไก่")
        pressBack()
        assertTrue(isShown(DASHBOARD))
        assertFalse(isShown("ข้าวมันไก่"))
    }

    @Test
    fun aNewFormIsEmptyRightAfterClosingAnother() {
        start()
        rule.onNodeWithContentDescription(ADD).performClick()
        waitFor(NOTE)
        rule.onNodeWithText(NOTE).performScrollTo().performTextInput("ข้าวมันไก่")
        // Before the first one has left the screen.
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(100)
        val add = rule.onNodeWithContentDescription(ADD).fetchSemanticsNode()
        rule.runOnUiThread { add.config.getOrNull(SemanticsActions.OnClick)!!.action!!() }
        rule.mainClock.autoAdvance = true
        waitFor(NOTE)
        assertFalse(isShown("ข้าวมันไก่"))
    }

    @Test
    fun aDoubleTapOpensAScreenOnce() {
        start()
        val settings = rule.onNodeWithContentDescription("ตั้งค่า").fetchSemanticsNode()
        rule.runOnUiThread { repeat(2) { settings.config.getOrNull(SemanticsActions.OnClick)!!.action!!() } }
        waitFor(SECURITY)
        pressBack()
        assertTrue(isShown(DASHBOARD))
        assertFalse(isShown(SECURITY))
    }

    @Test
    fun theBackGestureShowsWhatIsBehindAndCanBeCancelled() {
        start()
        openSettings()
        val gesture = DirectNavigationEventInput()
        fun swipe(progress: Float) = NavigationEvent(NavigationEvent.EDGE_LEFT, progress, touchX = 300f * progress, touchY = 400f)
        rule.runOnUiThread { rule.activity.navigationEventDispatcher.addInput(gesture) }

        rule.runOnUiThread { gesture.backStarted(swipe(0f)); gesture.backProgressed(swipe(0.4f)) }
        rule.waitForIdle()
        assertTrue(isShown(DASHBOARD))
        assertTrue(isShown(SECURITY))
        val settingsLeft = rule.onNodeWithText("ตั้งค่า").fetchSemanticsNode().boundsInRoot.left
        assertTrue("$settingsLeft", settingsLeft > 200f) // it follows the finger

        rule.runOnUiThread { gesture.backCancelled() }
        rule.waitForIdle()
        assertFalse(isShown(DASHBOARD))
        assertTrue(isShown(SECURITY))

        rule.runOnUiThread { gesture.backStarted(swipe(0f)); gesture.backProgressed(swipe(0.6f)); gesture.backCompleted() }
        rule.waitForIdle()
        assertTrue(isShown(DASHBOARD))
        assertFalse(isShown(SECURITY))
        // Nothing is behind the dashboard, so there the gesture leaves the app.
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test
    fun changingThePinHasToStartAgainAfterLeavingTheApp() {
        lock.setPin(PIN)
        start()
        openSettings()
        rule.onNodeWithText(SECURITY).performScrollTo().performClick()
        waitFor("เปลี่ยน PIN")
        rule.onNodeWithText("เปลี่ยน PIN").performClick()
        waitFor("ใส่ PIN ปัจจุบันก่อนเปลี่ยน")
        PIN.forEach { rule.onNodeWithText(it.toString()).performClick() }
        waitFor("ตั้ง PIN ใหม่")

        // Whoever picks up the phone now must not get to choose a PIN without knowing the current one.
        leaveAndComeBack()
        waitFor("เปลี่ยน PIN")
        assertFalse(isShown("ตั้ง PIN ใหม่"))
    }

    @Test
    fun theFirstPinCanStillBeSetAfterLeavingTheApp() {
        start()
        openSettings()
        rule.onNodeWithText(SECURITY).performScrollTo().performClick()
        waitFor("ตั้ง PIN และเปิดล็อก")
        rule.onNodeWithText("ตั้ง PIN และเปิดล็อก").performClick()
        waitFor("ตั้ง PIN สำหรับเปิดแอป")
        leaveAndComeBack()
        assertTrue(isShown("ตั้ง PIN สำหรับเปิดแอป"))
    }

    private fun leaveAndComeBack() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
    }

    @Test
    fun aSharedSlipOpensOnceOverTheOpenScreen() {
        start()
        openSettings()
        repeat(2) {
            request.value = Request.ReadSlip("content://nowhere/slip")
            rule.waitUntil(5_000) { rule.waitForIdle(); request.value == null }
        }
        waitFor(NOTE)
        pressBack()
        assertTrue(isShown(SECURITY))
        assertFalse(isShown(NOTE))
    }

    @Test
    fun aPickedSlipOpensInTheForm() {
        start()
        rule.onNode(hasContentDescription("บันทึกจากรูปสลิป")).performClick()
        rule.waitForIdle()
        assertEquals(1, pickerOpened)
        assertFalse(isShown(NOTE)) // nothing picked

        picked = Uri.parse("content://nowhere/slip")
        rule.onNode(hasContentDescription("บันทึกจากรูปสลิป")).performClick()
        waitFor(NOTE)
    }

    private fun ask(wanted: Request) {
        request.value = wanted
        rule.waitUntil(5_000) { rule.waitForIdle(); request.value == null }
        rule.waitForIdle()
    }

    @Test
    fun theShortcutOpensAnEmptyForm() {
        start()
        openSettings()
        ask(Request.AddExpense)
        waitFor(NOTE)
        rule.onNodeWithText(NOTE).performScrollTo().performTextInput("ข้าวมันไก่")

        // Pressed again meanwhile: what has been typed stays, and there is one form to close.
        ask(Request.AddExpense)
        assertTrue(isShown("ข้าวมันไก่"))
        pressBack()
        assertFalse(isShown(NOTE))
        assertTrue(isShown(SECURITY))
    }

    @Test
    fun theShortcutForSlipsOpensThePicker() {
        start()
        picked = Uri.parse("content://nowhere/slip")
        ask(Request.PickSlip)
        assertEquals(1, pickerOpened)
        waitFor(NOTE)
        pressBack()
        assertTrue(isShown(DASHBOARD))
    }

    /** Not before the app has been of any use: after the third expense. */
    @Test
    fun theLockIsOfferedOnce() {
        lock.asked = false
        addExpenses(2)
        start()
        waitFor("฿20")
        assertFalse(isShown("ล็อกแอปด้วย PIN ไหม?"))

        rule.onNodeWithContentDescription(ADD).performClick()
        waitFor(NOTE)
        rule.onNodeWithText("จำนวนเงิน (บาท)", substring = true).performTextInput("7")
        rule.onNodeWithText("บันทึก").performClick()
        waitFor("ล็อกแอปด้วย PIN ไหม?")
        rule.onNodeWithText("ตั้ง PIN").performClick()
        waitFor("ตั้ง PIN สำหรับเปิดแอป")
        assertTrue(lock.asked)
        assertFalse(isShown("ล็อกแอปด้วย PIN ไหม?"))
        pressBack()
        assertTrue(isShown(DASHBOARD))
        assertFalse(isShown("ล็อกแอปด้วย PIN ไหม?"))
        assertNull(request.value)
    }

    private companion object {
        const val DASHBOARD = "รายจ่ายของฉัน"
        const val SECURITY = "ล็อกแอปและความปลอดภัย" // one of the settings, and the title of its screen
        const val ADD = "บันทึกรายจ่าย"
        const val NOTE = "บันทึกช่วยจำ (ไม่บังคับ)"
        const val LOCKED = "ล็อกอยู่"
        const val PIN = "130759"
    }
}

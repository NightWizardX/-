package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.nwx.expensetracker.data.Bill
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.ExpenseDb
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanMath
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.toLocalDateTime
import com.nwx.expensetracker.data.toMillis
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class EditExpenseScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val restoration = StateRestorationTester(rule)

    private lateinit var db: ExpenseDb
    private lateinit var repo: Repository
    private val today = LocalDate.of(2026, 12, 21)
    private var done = 0

    @Before
    fun setUp() {
        db = ExpenseDb(rule.activity, null, FrameworkSQLiteOpenHelperFactory())
        repo = Repository(rule.activity, db)
    }

    private fun start(expenseId: Long? = null, date: LocalDate = today) {
        restoration.setContent {
            AppTheme { EditExpenseScreen(repo, expenseId, defaultDate = date, slipUri = null, today = today, onDone = { done++ }) }
        }
        // The categories have been read, and one of them is chosen.
        waitUntil { rule.onAllNodes(isSelectable()).fetchSemanticsNodes().any { it.config[SemanticsProperties.Selected] } }
    }

    /** ฿1,000 for ten days from today on, of which ฿200 are held back for a bill, or for that and [saving]: ฿80 a day. */
    private fun startPlan(vararg saving: String) = repo.plans.save(
        Plan(
            start = today, end = today.plusDays(9), cycle = Cycle.Monthly(31), startingMoney = 100_000L + saving.size * 30_000, target = saving.size * 30_000L,
            reserve = 0, mode = LeftoverMode.ROLLOVER,
        ),
        listOf(Bill(name = "ค่าเน็ต", amount = 20_000)),
        saving.map { Pot(name = it, amount = 30_000) },
    )

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitUntil(condition: () -> Boolean) {
        rule.waitUntil(10_000) { rule.waitForIdle(); condition() }
        rule.waitForIdle()
    }

    private fun waitFor(text: String) = waitUntil { isShown(text) }

    private fun waitForToast(text: String) = waitUntil { ShadowToast.getTextOfLatestToast() == text }

    private val amount get() = rule.onNodeWithText("จำนวนเงิน (บาท)", substring = true)

    private fun save(): Expense {
        rule.onNodeWithText("บันทึก").performClick()
        waitUntil { done == 1 }
        return repo.allExpenses().single()
    }

    @Test
    fun savesOnceHoweverOftenTheButtonIsTapped() {
        start()
        amount.performTextInput("๑๒๐.๕")
        rule.mainClock.autoAdvance = false // both taps land before the screen reacts
        rule.onNodeWithText("บันทึก").performClick().performClick()
        rule.mainClock.autoAdvance = true
        waitForToast("บันทึก ฿120.50 แล้ว")
        assertEquals(listOf(12_050L), repo.allExpenses().map { it.amount })
        assertEquals(1, done)
    }

    /** A full disk, say: the entry stays on the screen, ready to be saved again. */
    @Test
    fun aFailedSaveKeepsTheForm() {
        start()
        amount.performTextInput("99")
        db.close()
        rule.onNodeWithText("บันทึก").performClick()
        waitForToast(SAVE_FAILED)
        assertEquals(0, done)
        rule.onNodeWithText("99", substring = true).assertExists()
        rule.onNodeWithText("บันทึก").assertIsEnabled()
    }

    @Test
    fun withoutAnAmountItSaysWhatIsMissing() {
        start()
        rule.onNodeWithText("บันทึก").performClick()
        waitFor("กรุณาใส่จำนวนเงินที่มากกว่า 0")
        amount.performTextInput("5")
        rule.waitForIdle()
        assertFalse(isShown("กรุณาใส่จำนวนเงินที่มากกว่า 0"))
        assertEquals(0, done)
    }

    @Test
    fun theCategoryIsOneTapAway() {
        start()
        rule.onNodeWithText("อาหาร").assertIsSelected()
        amount.performTextInput("15")
        rule.onNodeWithText("เดินทาง").assertIsNotSelected().performClick().assertIsSelected()
        rule.onNodeWithText("อาหาร").assertIsNotSelected()
        assertEquals("เดินทาง", repo.categories().single { it.id == save().categoryId }.name)
    }

    @Test
    fun yesterdayIsTwoTapsAway() {
        start()
        amount.performTextInput("15")
        rule.onNodeWithText("วันนี้ ", substring = true).performClick()
        rule.onNodeWithText("วันนี้").assertIsSelected() // the one in the menu
        rule.onNodeWithText("เมื่อวาน").assertIsNotSelected().performClick()
        waitFor("เมื่อวาน ")
        assertEquals(today.minusDays(1), save().time.toLocalDateTime().toLocalDate())
    }

    @Test
    fun theMenuLeadsToOtherDaysAndTimes() {
        start(date = LocalDate.of(2025, 12, 5))
        rule.onNodeWithText("5 ธ.ค. 68 ", substring = true).performClick()
        rule.onNodeWithText("เลือกวันอื่น").assertIsSelected().performClick()
        waitFor("เลือกวัน")
        rule.onNodeWithText("ยกเลิก").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("5 ธ.ค. 68 ", substring = true).performClick()
        rule.onNodeWithText("เปลี่ยนเวลา").performClick()
        waitFor("เลือกเวลา")
    }

    @Test
    fun withoutAPlanNothingIsSaidAboutABudget() {
        start()
        amount.performTextInput("40")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertFalse(isShown("งบ"))
        assertFalse(isShown("ใช้ได้อีก"))
    }

    @Test
    fun whileAPlanRunsItTellsWhatIsLeftToday() {
        startPlan()
        start()
        waitFor("วันนี้ใช้ได้อีก ฿80") // before anything is typed
        amount.performTextInput("35")
        waitFor("หลังบันทึก วันนี้ใช้ได้อีก ฿45")
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        rule.onNodeWithText("จ่ายบิล: ค่าเน็ต").assertIsNotSelected()
        rule.onNodeWithText("ไม่นับในงบ").performClick()
        waitFor("ไม่นับในงบ วันนี้ยังใช้ได้อีก ฿80")
        val saved = save()
        assertTrue(saved.excluded)
        assertNull(saved.billId)
    }

    @Test
    fun aBillIsPaidFromWhatWasPutAsideForIt() {
        startPlan()
        start()
        amount.performTextInput("200")
        waitFor("เกินงบวันนี้ ฿120 · พรุ่งนี้ใช้ได้ ฿66.66")
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        rule.onNodeWithText("จ่ายบิล: ค่าเน็ต").performClick()
        waitFor("ใช้เงินที่กันไว้ให้บิล วันนี้ยังใช้ได้อีก ฿80")
        rule.onNodeWithText("จ่ายบิล: ค่าเน็ต").assertExists()
        assertEquals(repo.plans.allBills().single().id, save().billId)
    }

    /** A transfer to a savings account isn't an expense: it goes into the pot it was held back for. */
    @Test
    fun moneyPutAsideIsRecordedAsSavings() {
        startPlan("เงินเก็บ", "กองทุน")
        start()
        amount.performTextInput("300")
        waitFor("เกินงบวันนี้")
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        rule.onNodeWithText("เก็บเงิน").assertIsNotSelected()
        rule.onNodeWithText("เก็บเงิน: กองทุน").performClick()
        waitFor("เก็บจากเงินที่กันไว้ วันนี้ยังใช้ได้อีก ฿80")
        assertTrue(isShown("บันทึกเงินเก็บ"))
        assertFalse(isShown("ช้อปปิ้ง")) // savings have no category
        assertTrue(isShown("เงินเก็บไม่นับเป็นรายจ่าย"))

        amount.performTextReplacement("400")
        waitFor("งบวันนี้ ฿80 → ฿70") // ฿100 more than was held back
        rule.onNodeWithText("บันทึก").performClick()
        waitForToast("บันทึกเงินเก็บ ฿400 แล้ว")
        assertEquals(1, done)
        assertTrue(repo.allExpenses().isEmpty())
        val saved = repo.plans.status(repo.plans.latest()!!, today).pots
        assertEquals(listOf("เงินเก็บ" to 0L, "กองทุน" to 40_000L), saved.map { it.pot.name to it.putAside })
    }

    @Test
    fun whatIsNotSavingsAfterAllHasItsCategoryBack() {
        startPlan("เงินเก็บ")
        start()
        amount.performTextInput("50")
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        rule.onNodeWithText("เก็บเงิน").performClick()
        waitUntil { !isShown("อาหาร") }
        rule.onNodeWithText("เก็บเงิน").performClick()
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        waitFor("หลังบันทึก วันนี้ใช้ได้อีก ฿30")
        rule.onNodeWithText("อาหาร").assertIsSelected()
        assertEquals(1L, save().categoryId)
        assertTrue(repo.plans.putAside().isEmpty())
    }

    /** Android closes an app in the background when it needs the memory. */
    @Test
    fun whatTheMoneyIsForSurvivesTheAppBeingClosed() {
        startPlan("เงินเก็บ", "กองทุน")
        start()
        amount.performTextInput("300")
        rule.onNodeWithText("นับในงบวันนี้").performClick()
        rule.onNodeWithText("เก็บเงิน: กองทุน").performClick()
        waitFor("บันทึกเงินเก็บ")
        restoration.emulateSavedInstanceStateRestore()
        waitFor("เก็บจากเงินที่กันไว้ วันนี้ยังใช้ได้อีก ฿80")
        rule.onNodeWithText("เก็บเงิน: กองทุน").assertExists()
        rule.onNodeWithText("บันทึก").performClick()
        waitForToast("บันทึกเงินเก็บ ฿300 แล้ว")
        assertEquals(mapOf(repo.plans.allPots()[1].id to 30_000L), repo.plans.putAside())
        assertTrue(repo.allExpenses().isEmpty())
    }

    /** Before there were pots, such a transfer was best recorded as an expense that doesn't count. */
    @Test
    fun anExpenseCanBeTurnedIntoSavings() {
        startPlan("เงินเก็บ")
        val time = today.atTime(9, 5).toMillis()
        val id = repo.saveExpense(Expense(amount = 30_000, categoryId = 1, note = "โอนเข้าออมทรัพย์", time = time, excluded = true))
        start(expenseId = id)
        waitFor("ไม่นับในงบ วันนี้ยังใช้ได้อีก ฿80")
        rule.onNodeWithText("ไม่นับในงบ").performClick()
        rule.onNodeWithText("เก็บเงิน").performClick()
        waitFor("เก็บจากเงินที่กันไว้ วันนี้ยังใช้ได้อีก ฿80")
        rule.onNodeWithText("เปลี่ยนเป็นเงินเก็บ").performClick()
        waitForToast("บันทึกเงินเก็บ ฿300 แล้ว")
        assertTrue(repo.allExpenses().isEmpty())
        val pot = repo.plans.allPots().single().id
        assertEquals(listOf(Deposit(1, pot, 30_000, time, "โอนเข้าออมทรัพย์")), repo.plans.deposits(0, Long.MAX_VALUE))
    }

    @Test
    fun whatIsChangedInAnExpenseIsWhatIsSaved() {
        startPlan()
        repo.saveExpense(Expense(amount = 9_000, categoryId = repo.categories()[3].id, note = "ถ่านไฟฉาย", time = today.atTime(9, 5).toMillis()))
        start(expenseId = repo.allExpenses().single().id)
        waitFor("วันนี้ 09:05 น.")
        waitFor("วันนี้ใช้เกินงบแล้ว ฿10")
        assertFalse(isShown("อ่านสลิป")) // a slip is for a new one
        rule.onNodeWithText("ช้อปปิ้ง").assertIsSelected()
        rule.onNodeWithText("อื่นๆ").performClick()
        val saved = save()
        assertEquals("อื่นๆ", repo.categories().single { it.id == saved.categoryId }.name)
        assertEquals(9_000L to "ถ่านไฟฉาย", saved.amount to saved.note)
        assertEquals(today.atTime(9, 5).toMillis(), saved.time)
    }

    /** All that is needed most of the time can be reached without closing the keyboard, which opens by itself. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // measures text as a phone does
    @Config(qualifiers = "w384dp-h832dp-xhdpi")
    fun theKeyboardCoversNoCategory() {
        startPlan()
        start()
        waitFor("วันนี้ใช้ได้อีก ฿80")
        val density = rule.activity.resources.displayMetrics.density
        rule.runOnUiThread {
            val keyboard = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (300 * density).toInt()))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, keyboard)
        }
        rule.waitForIdle()
        val free = rule.onNodeWithText("บันทึก").fetchSemanticsNode().boundsInRoot.top - 12 * density // the bar around the button
        assertTrue("$free", free < 500 * density)
        val hidden = rule.onAllNodes(isSelectable()).fetchSemanticsNodes()
            .also { assertEquals(10, it.size) }
            .filter { it.positionInRoot.y + it.size.height > free }
        assertEquals(emptyList<Any>(), hidden)
        assertTrue(rule.onNodeWithText("นับในงบวันนี้").fetchSemanticsNode().let { it.positionInRoot.y + it.size.height } <= free)
    }

    private val start = LocalDate.of(2026, 12, 1)

    /** What is said on the [today]th of ten days with ฿7,000 to spend about [now], after [before]: days and baht. */
    private fun note(
        today: Int, now: Pair<Int, Long>?, vararg before: Pair<Int, Long>, billId: Long? = null, excluded: Boolean = false, potId: Long? = null,
    ): Pair<String, Boolean> {
        fun expense(id: Long, spent: Pair<Int, Long>, billId: Long? = null, excluded: Boolean = false) =
            Expense(id, spent.second * 100, 1, "", start.plusDays(spent.first - 1L).atTime(12, 0).toMillis(), billId, excluded)
        val plan = Plan(1, start, start.plusDays(9), Cycle.Monthly(11), 1_000_000, 200_000, 0, LeftoverMode.ROLLOVER)
        val entry = now?.let { expense(0, it, billId, excluded) }
        val impact = PlanMath.impact(
            plan, listOf(Bill(7, "ค่าเช่า", 100_000) to 100_000L), before.mapIndexed { i, spent -> expense(i + 1L, spent) }, emptyList(),
            start.plusDays(today - 1L), null, entry.takeIf { potId == null }, listOf(Pot(8, "เงินเก็บ", 200_000) to 200_000L), emptyList(),
            entry?.takeIf { potId != null }?.let { Deposit(0, potId!!, it.amount, it.time) },
        )
        return budgetNote(impact!!, Purpose(billId, potId, excluded))
    }

    @Test
    fun theNoteUnderTheAmountTellsWhatTheEntryChanges() {
        assertEquals("วันนี้ใช้ได้อีก ฿700" to false, note(1, null))
        assertEquals("หลังบันทึก วันนี้ใช้ได้อีก ฿600" to false, note(1, 1 to 100))
        assertEquals("หลังบันทึก วันนี้ใช้ได้อีก ฿0" to false, note(1, 1 to 700))
        assertEquals("เกินงบวันนี้ ฿900 · พรุ่งนี้ใช้ได้ ฿600" to true, note(1, 1 to 1_600))
        assertEquals("เกินงบวันนี้ ฿6,800 · เงินใช้ของรอบนี้จะหมด" to true, note(1, 1 to 7_500))
        assertEquals("เกินงบวันนี้ ฿1,000 · วันนี้เป็นวันสุดท้ายของรอบ" to true, note(10, 10 to 8_000))
        assertEquals("วันนี้ใช้เกินงบแล้ว ฿900" to true, note(1, null, 1 to 1_600))
        // Yesterday's leftover is less.
        assertEquals("งบวันนี้ ฿777.77 → ฿766.66" to true, note(2, 1 to 100))
        assertEquals("ใช้เงินที่กันไว้ให้บิล วันนี้ยังใช้ได้อีก ฿700" to false, note(1, 1 to 1_000, billId = 7))
        assertEquals("งบวันนี้ ฿700 → ฿650" to true, note(1, 1 to 1_500, billId = 7)) // ฿500 more than put aside
        assertEquals("ไม่นับในงบ วันนี้ยังใช้ได้อีก ฿700" to false, note(1, 1 to 1_600, excluded = true))
        assertEquals("เก็บจากเงินที่กันไว้ วันนี้ยังใช้ได้อีก ฿700" to false, note(1, 1 to 2_000, potId = 8))
        assertEquals("งบวันนี้ ฿700 → ฿690" to true, note(1, 1 to 2_100, potId = 8)) // ฿100 more than put aside
        assertEquals("วันนี้ใช้เกินงบแล้ว ฿900" to true, note(1, 1 to 2_000, 1 to 1_600, potId = 8))
    }

    @Test
    fun theGridHasFullRows() {
        assertEquals(5, gridColumns(10, room = 328.dp, minCell = 60.dp)) // most phones
        assertEquals(5, gridColumns(10, room = 380.dp, minCell = 60.dp))
        assertEquals(5, gridColumns(10, room = 640.dp, minCell = 60.dp)) // not nine and one
        assertEquals(4, gridColumns(10, room = 288.dp, minCell = 60.dp))
        assertEquals(4, gridColumns(11, room = 328.dp, minCell = 60.dp)) // not 5, 5 and 1
        assertEquals(5, gridColumns(13, room = 328.dp, minCell = 60.dp))
        assertEquals(3, gridColumns(3, room = 328.dp, minCell = 60.dp))
        assertEquals(1, gridColumns(4, room = 50.dp, minCell = 60.dp))
        assertEquals(1, gridColumns(0, room = 328.dp, minCell = 60.dp))
    }
}

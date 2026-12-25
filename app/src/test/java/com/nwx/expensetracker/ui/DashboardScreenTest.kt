package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.ExpenseDb
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.toMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

/** The first screen: the expenses recorded last, deleting and undoing it, and choosing what to look at. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class DashboardScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ExpenseDb
    private lateinit var repo: Repository
    private val today = LocalDate.of(2026, 12, 21)
    private val december = Period.of(PeriodType.MONTH, today)
    private var period by mutableStateOf(december)
    private var plansOpened = 0

    @Before
    fun setUp() {
        db = ExpenseDb(rule.activity, null, FrameworkSQLiteOpenHelperFactory())
        repo = Repository(rule.activity, db)
        repo.planCardDismissed = Repository.INVITE_DISMISSED
        for ((i, note) in listOf(OLDEST, "ค่ารถเมล์", LUNCH, LATEST).withIndex()) {
            repo.saveExpense(Expense(amount = 4_500, categoryId = 1, note = note, time = today.atTime(9 + i, 0).toMillis()))
        }
    }

    private fun start() {
        rule.setContent {
            AppTheme {
                DashboardScreen(
                    repo, period, today,
                    onPeriodChange = { period = it }, onAdd = {}, onSlip = {}, onEdit = {}, onSettings = {}, onPlan = { plansOpened++ }, onNewPlan = {},
                )
            }
        }
        waitFor("฿180") // the total
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = waitUntil { isShown(text) }

    private fun waitUntil(condition: () -> Boolean) {
        rule.waitUntil(5_000) { rule.waitForIdle(); condition() }
        rule.waitForIdle()
    }

    private fun notes() = repo.allExpenses().map { it.note }.toSet()

    private fun swipeAway(note: String) {
        rule.onNodeWithText(note).performTouchInput { swipeLeft() }
        waitUntil { note !in notes() && !isShown(note) }
    }

    private fun undo(vararg expected: String) {
        rule.onNodeWithText("เลิกทำ").performClick()
        waitUntil { expected.all(::isShown) }
        rule.mainClock.advanceTimeBy(2_000) // no row may remember that it was swiped away
        rule.waitForIdle()
        assertEquals(ALL, notes())
        assertTrue(expected.all(::isShown))
    }

    @Test
    fun aSwipedRowIsDeletedAndUndoBringsItBackForGood() {
        start()
        swipeAway(LATEST)
        waitFor("ลบ ฿45 แล้ว")
        assertEquals(ALL - LATEST, notes())
        undo(LATEST)
    }

    @Test
    fun undoBringsBackAllThatWasDeletedMeanwhile() {
        start()
        swipeAway(LATEST)
        swipeAway(LUNCH)
        waitFor("ลบ 2 รายการแล้ว รวม ฿90")
        undo(LATEST, LUNCH)

        // Those are settled: another deletion is about itself only.
        swipeAway(LUNCH)
        waitFor("ลบ ฿45 แล้ว")
        undo(LUNCH)
    }

    @Test
    fun undoIsOfferedForTenSeconds() {
        start()
        swipeAway(LATEST)
        waitFor("เลิกทำ")
        rule.mainClock.advanceTimeBy(8_500)
        assertTrue(isShown("เลิกทำ"))
        rule.mainClock.advanceTimeBy(3_000)
        assertFalse(isShown("เลิกทำ"))
    }

    @Test
    fun allExpensesAreOneTapAway() {
        start()
        assertFalse(isShown(OLDEST)) // not one of the latest three
        rule.onNodeWithText("ดูทั้งหมด").performClick()
        waitFor(OLDEST)
        rule.onNodeWithText("รายการทั้งหมด").assertIsDisplayed()
        swipeAway(OLDEST)
        undo(OLDEST)
    }

    @Test
    fun aRowThatCannotBeDeletedComesBack() {
        start()
        db.close()
        rule.onNodeWithText(LATEST).performTouchInput { swipeLeft() }
        waitUntil { ShadowToast.getTextOfLatestToast() == DELETE_FAILED }
        assertEquals(0f, rule.onNodeWithText(LATEST).fetchSemanticsNode().boundsInRoot.left, 200f)
        assertTrue(isShown(LATEST))
    }

    @Test
    fun aScreenReaderCanDeleteWithoutSwiping() {
        start()
        val actions = rule.onNodeWithText(LATEST).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("ลบ"), actions.map { it.label })
        rule.runOnUiThread { actions.single().action() }
        waitUntil { LATEST !in notes() && !isShown(LATEST) }
    }

    /** It used to go to another month, which made it easy to delete something by accident, and the other way round. */
    @Test
    fun aSwipeBesideTheRowsDoesNothing() {
        start()
        rule.onNodeWithText("ใช้ไปทั้งหมด").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(december, period)
        assertEquals(ALL, notes())
    }

    @Test
    fun aMonthIsChosenFromThoseOfAYear() {
        start()
        rule.onNodeWithText("ธันวาคม 2569").performClick()
        rule.onNodeWithContentDescription("พฤศจิกายน 2569").performClick()
        waitFor("กลับไปเดือนนี้")
        assertEquals(december.shift(-1), period)
        waitFor(LATEST) // still what was recorded last
        assertFalse(isShown("ดูทั้งหมด")) // the list is about November
    }

    @Test
    fun otherDaysAreAskedForAtOnce() {
        start()
        rule.onNodeWithText("เลือกเอง").performClick()
        waitFor("เลือกช่วงวันที่")
        rule.onNodeWithText("ยกเลิก").performClick()
        rule.waitForIdle()
        assertEquals(december, period)

        rule.onNodeWithText("เลือกเอง").performClick()
        waitFor("เลือกช่วงวันที่")
        rule.onNodeWithText("ตกลง").performClick()
        rule.waitForIdle()
        assertEquals(december.copy(type = PeriodType.RANGE), period)
    }

    @Test
    fun whileAPlanRunsItsBudgetIsTheOneShown() {
        repo.monthlyBudget = 10_000 // baht 100: used up
        val plan = Plan(start = today, end = today.plusDays(9), cycle = Cycle.Monthly(31), startingMoney = 100_000, target = 0, reserve = 0, mode = LeftoverMode.ROLLOVER)
        repo.plans.save(plan, emptyList(), emptyList())
        start()
        waitFor("−฿80")
        assertTrue(isShown("วันนี้ใช้เกินงบ"))
        assertTrue(isShown("พรุ่งนี้ใช้ได้ ฿91.11"))
        assertFalse(isShown("งบทั้งเดือน"))
        // What was recorded last comes right after it.
        fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("วันนี้ใช้เกินงบ") < top(LATEST) && top(LATEST) < top("เดือน"))

        rule.onNodeWithText("วันนี้ใช้เกินงบ").performClick()
        assertEquals(1, plansOpened)
    }

    @Test
    fun withoutAPlanTheMonthlyBudgetIsShown() {
        repo.monthlyBudget = 10_000
        start()
        assertTrue(isShown("เกินงบทั้งเดือน ฿80 · ตั้งไว้ ฿100"))
    }

    private companion object {
        const val OLDEST = "กาแฟ"
        const val LUNCH = "ข้าวมันไก่"
        const val LATEST = "ค่าจอดรถ"
        val ALL = setOf(OLDEST, "ค่ารถเมล์", LUNCH, LATEST)
    }
}

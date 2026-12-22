package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class PlanEditScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repo: Repository
    private val today = LocalDate.of(2026, 12, 21)
    private var done = 0

    @Before
    fun setUp() {
        repo = testRepository(rule.activity)
    }

    private fun start(planId: Long? = null) {
        rule.setContent { AppTheme { PlanEditScreen(repo, planId, today, onDone = { done++ }) } }
        waitFor("เงินเข้าเมื่อไร")
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitUntil(condition: () -> Boolean) {
        rule.waitUntil(10_000) { rule.waitForIdle(); condition() }
        rule.waitForIdle()
    }

    private fun waitFor(text: String) = waitUntil { isShown(text) }

    private fun spend(baht: Long, date: LocalDate = today, excluded: Boolean = false) = repo.saveExpense(
        Expense(amount = baht * 100, categoryId = 1, note = "", time = date.atTime(9, 0).toMillis(), excluded = excluded)
    )

    private fun plan(start: LocalDate, end: LocalDate, money: Long) = Plan(
        start = start, end = end, cycle = Cycle.Monthly(25), startingMoney = money * 100, target = 0, reserve = 0, mode = LeftoverMode.ROLLOVER,
    )

    private val money get() = rule.onNode(hasSetTextAction() and hasText("เงินที่มี", substring = true))

    private fun save(button: String): Plan {
        rule.onNodeWithText(button).performClick()
        waitUntil { done == 1 }
        return repo.plans.latest()!!
    }

    @Test
    fun whatWasSpentTodayIsAddedBackByTheApp() {
        spend(157)
        spend(1_000, excluded = true) // no part of any plan
        spend(99, today.minusDays(1))
        start()
        assertTrue(isShown("ใส่ยอดที่เหลืออยู่ตอนนี้ได้เลย รายจ่าย ฿157 ที่บันทึกไว้วันนี้ แอปคิดให้เอง"))
        money.performTextInput("5000")
        waitFor("ใช้ได้ทั้งรอบ ฿5,157")
        val plan = save("เริ่มแผน")
        assertEquals(515_700, plan.startingMoney)
        // So that what is left is what was typed.
        assertEquals(500_000, repo.plans.status(plan, today).today!!.left)
    }

    @Test
    fun moneyThatCameInTodayIsNotCountedTwice() {
        repo.plans.save(plan(today.minusDays(9), today, 4_000), emptyList())
        repo.plans.saveIncome(Income(amount = 100_000, time = today.atTime(8, 0).toMillis()))
        spend(200)
        start()
        assertTrue(isShown("รายจ่าย ฿200 และเงินเข้า ฿1,000 ที่บันทึกไว้วันนี้ แอปคิดให้เอง"))
        money.performTextInput("3000")
        waitFor("ใช้ได้ทั้งรอบ ฿3,200")
        val plan = save("เริ่มแผน")
        assertEquals(220_000, plan.startingMoney)
        assertEquals(300_000, repo.plans.status(plan, today).today!!.left)
    }

    @Test
    fun withNothingRecordedTodayThereIsNothingToExplain() {
        spend(99, today.minusDays(1))
        start()
        assertFalse(isShown("แอปคิดให้เอง"))
        money.performTextInput("5000")
        waitFor("ใช้ได้ทั้งรอบ ฿5,000")
        assertEquals(500_000, save("เริ่มแผน").startingMoney)
    }

    /** What a plan began with stays what it is, however much has been spent since. */
    @Test
    fun aPlanThatIsChangedKeepsWhatItBeganWith() {
        val id = repo.plans.save(plan(today, today.plusDays(9), 5_157), emptyList())
        spend(157)
        start(id)
        money.assertTextContains("5157")
        assertFalse(isShown("แอปคิดให้เอง"))
        assertEquals(515_700, save("บันทึก").startingMoney)
    }
}

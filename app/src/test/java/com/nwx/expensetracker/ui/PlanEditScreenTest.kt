package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.Pot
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
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class PlanEditScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val restoration = StateRestorationTester(rule)

    private lateinit var repo: Repository
    private val today = LocalDate.of(2026, 12, 21)
    private var done = 0

    @Before
    fun setUp() {
        repo = testRepository(rule.activity)
    }

    private fun start(planId: Long? = null) {
        restoration.setContent { AppTheme { PlanEditScreen(repo, planId, today, onDone = { done++ }) } }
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

    /** The amounts to save: there are no bills in these tests, whose rows look the same. */
    private fun amount(row: Int = 0) = rule.onAllNodes(hasSetTextAction() and hasText("บาท"))[row]
    private fun name(row: Int = 0) = rule.onAllNodes(hasSetTextAction() and hasText("ชื่อเงินเก็บ"))[row]

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    /** What the plan saves: names and baht. */
    private fun savings(plan: Plan) = repo.plans.planPots(plan.id).map { (pot, planned) -> pot.name to planned / 100 }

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
        repo.plans.save(plan(today.minusDays(9), today, 4_000), emptyList(), emptyList())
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
        val id = repo.plans.save(plan(today, today.plusDays(9), 5_157), emptyList(), emptyList())
        spend(157)
        start(id)
        money.assertTextContains("5157")
        assertFalse(isShown("แอปคิดให้เอง"))
        assertEquals(515_700, save("บันทึก").startingMoney)
    }

    /** All it takes to save is an amount: there is a row for it, named already. */
    @Test
    fun savingsAreHeldBackLikeABill() {
        start()
        money.performTextInput("25000")
        waitFor("ใช้ได้ทั้งรอบ ฿25,000")
        assertTrue(isShown("เว้นว่างได้ถ้ารอบนี้ยังไม่เก็บ"))
        name().assertTextContains("เงินเก็บ")
        amount().performTextInput("3000")
        waitFor("ใช้ได้ทั้งรอบ ฿22,000")
        assertFalse(isShown("เว้นว่างได้"))

        tap("เพิ่มรายการเก็บ")
        name(1).performTextInput("กองทุน")
        amount(1).performTextInput("1500")
        waitFor("ใช้ได้ทั้งรอบ ฿20,500")
        assertTrue(isShown("รวม ฿4,500"))
        val plan = save("เริ่มแผน")
        assertEquals(450_000, plan.target)
        assertEquals(listOf("เงินเก็บ" to 3_000L, "กองทุน" to 1_500L), savings(plan))
    }

    /** Android closes an app in the background when it needs the memory. */
    @Test
    fun whatWasTypedSurvivesTheAppBeingClosed() {
        repo.plans.save(
            plan(today.minusDays(30), today.minusDays(1), 25_000).copy(target = 300_000),
            emptyList(),
            listOf(Pot(name = "เงินเก็บ", amount = 300_000)),
        )
        start()
        money.performTextInput("25000")
        amount().performTextReplacement("2000")
        tap("เพิ่มรายการเก็บ")
        name(1).performTextInput("กองทุน")
        amount(1).performTextInput("1500")
        waitFor("ใช้ได้ทั้งรอบ ฿21,500")
        restoration.emulateSavedInstanceStateRestore()
        waitFor("ใช้ได้ทั้งรอบ ฿21,500")
        tap("เพิ่มรายการเก็บ")
        name(2).performTextInput("ทอง")
        amount(2).performTextInput("500")
        waitFor("ใช้ได้ทั้งรอบ ฿21,000")
        val pot = repo.plans.allPots().single().id
        assertEquals(listOf("เงินเก็บ" to 2_000L, "กองทุน" to 1_500L, "ทอง" to 500L), savings(save("เริ่มแผน")))
        assertEquals("the same pot", pot, repo.plans.allPots().first().id)
    }

    @Test
    fun withoutAnAmountNothingIsSaved() {
        start()
        money.performTextInput("5000")
        waitFor("ใช้ได้ทั้งรอบ ฿5,000")
        val plan = save("เริ่มแผน")
        assertEquals(0, plan.target)
        assertEquals(emptyList<Pot>(), repo.plans.allPots())
    }

    @Test
    fun aRowThatIsFilledInHalfIsAskedAbout() {
        start()
        money.performTextInput("5000")
        name().performTextReplacement("กองทุน")
        rule.onNodeWithText("เริ่มแผน").performClick()
        waitFor("ใส่จำนวนเงินที่มากกว่า 0")
        assertEquals("ตรวจรายการเงินเก็บอีกครั้ง", ShadowToast.getTextOfLatestToast())
        amount().performTextInput("500")
        name().performTextReplacement("")
        waitFor("ใส่ชื่อเงินเก็บ")
        name().performTextReplacement("กองทุน")
        tap("เพิ่มรายการเก็บ")
        name(1).performTextInput("กองทุน ")
        amount(1).performTextInput("1")
        waitFor("ชื่อซ้ำกับรายการอื่น")
        assertEquals(0, done)
        rule.onNodeWithContentDescription("เอาเงินเก็บ กองทุน  ออก").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("กองทุน" to 500L), savings(save("เริ่มแผน")))
    }

    /** With the same salary and the same savings, a new period takes two taps. */
    @Test
    fun aNewPeriodBeginsWithWhatTheLastOneHad() {
        repo.plans.save(plan(today.minusDays(30), today.minusDays(1), 25_000).copy(target = 300_000), emptyList(), listOf(Pot(name = "เงินเก็บ", amount = 300_000)))
        spend(500, today.minusDays(1))
        spend(120)
        start()
        assertTrue(isShown("รอบก่อนเริ่มด้วย ฿25,000"))
        amount().assertTextContains("3000")
        tap("ใช้ยอดเดิม")
        waitFor("ใช้ได้ทั้งรอบ ฿22,000")
        money.assertTextContains("24880") // there now, if there was as much before today's ฿120
        assertFalse(isShown("ใช้ยอดเดิม"))
        val plan = save("เริ่มแผน")
        assertEquals(2_500_000, plan.startingMoney)
        assertEquals(listOf("เงินเก็บ" to 3_000L), savings(plan))
        assertEquals("the same pot", 1, repo.plans.allPots().size)
    }

    @Test
    fun whatWasPutAsideTodayIsAddedBackByTheApp() {
        repo.plans.save(plan(today.minusDays(9), today, 4_000).copy(target = 100_000), emptyList(), listOf(Pot(name = "เงินเก็บ", amount = 100_000)))
        repo.plans.saveDeposit(Deposit(potId = repo.plans.allPots().single().id, amount = 100_000, time = today.atTime(8, 0).toMillis()))
        start()
        assertTrue(isShown("เงินเก็บ ฿1,000 ที่บันทึกไว้วันนี้ แอปคิดให้เอง"))
        money.performTextInput("9000")
        waitFor("ใช้ได้ทั้งรอบ ฿9,000")
        val plan = save("เริ่มแผน")
        assertEquals(1_000_000, plan.startingMoney)
        val status = repo.plans.status(plan, today)
        assertEquals(900_000, status.today!!.left)
        assertEquals(listOf(0L), status.pots.map { it.due })
    }

    /** More than there is to save: it says so, and offers what the usual spending leaves. */
    @Test
    fun savingTooMuchIsRefusedAndLessIsOffered() {
        for (i in 1L..20L) spend(100, today.minusDays(i))
        start()
        money.performTextInput("1000") // for four days, until the 24th
        amount().performTextInput("1200")
        waitFor("เงินไม่พอสำหรับบิล เงินเก็บ และเงินสำรอง ขาด ฿200")
        rule.onNodeWithText("เริ่มแผน").performClick()
        rule.waitForIdle()
        assertEquals("เงินไม่พอสำหรับบิล เงินเก็บ และเงินสำรอง", ShadowToast.getTextOfLatestToast())
        assertEquals(0, done)
        rule.onNodeWithText("เก็บ ฿600 แทน").performClick()
        waitFor("ใช้ได้ทั้งรอบ ฿400")
        amount().assertTextContains("600")
        assertTrue(isShown("แผนนี้พอใช้"))

        // Which of several gets less is for the user to say.
        tap("เพิ่มรายการเก็บ")
        name(1).performTextInput("กองทุน")
        amount(1).performTextInput("300")
        waitFor("ถ้าเก็บรวม ฿600 จะพอใช้")
        assertFalse(isShown("แทน"))
    }
}

package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
import com.nwx.expensetracker.data.toLocalDateTime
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

/** Savings on the plan's page: put aside, in parts or more than planned, and taken back. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class PlanScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repo: Repository
    private val payday = LocalDate.of(2026, 11, 25)
    private val today = LocalDate.of(2026, 11, 26)
    private var edited = emptyList<Long>()

    @Before
    fun setUp() {
        repo = testRepository(rule.activity)
    }

    /** ฿30,000 for thirty days, of which [pots] (names and baht) are to be saved. */
    private fun plan(vararg pots: Pair<String, Long>, from: LocalDate = payday, id: Long = 0) = repo.plans.save(
        Plan(id, from, from.plusDays(29), Cycle.Monthly(25), 3_000_000, pots.sumOf { it.second } * 100, 0, LeftoverMode.ROLLOVER),
        emptyList(),
        pots.map { (name, baht) -> Pot(name = name, amount = baht * 100) },
    )

    private fun pot(name: String) = repo.plans.allPots().single { it.name == name }

    private fun putAside(pot: String, baht: Long, date: LocalDate = today) =
        repo.plans.saveDeposit(Deposit(potId = pot(pot).id, amount = baht * 100, time = date.atTime(9, 0).toMillis()))

    /** Everything that was put aside: pot, baht and day. */
    private fun saved() = repo.plans.deposits(0, Long.MAX_VALUE).map { d ->
        Triple(repo.plans.allPots().single { it.id == d.potId }.name, d.amount / 100, d.time.toLocalDateTime().toLocalDate())
    }

    private fun start(planId: Long? = null) {
        rule.setContent {
            AppTheme { PlanScreen(repo, planId, today, onBack = {}, onEdit = { edited += it }, onNewPlan = {}, onOpenPlan = {}) }
        }
        waitFor("เงินเก็บของรอบนี้")
    }

    private fun count(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private fun isShown(text: String) = count(text) > 0

    private fun waitUntil(condition: () -> Boolean) {
        rule.waitUntil(10_000) { rule.waitForIdle(); condition() }
        rule.waitForIdle()
    }

    private fun waitFor(text: String) = waitUntil { isShown(text) }

    private fun tap(text: String) = rule.onAllNodesWithText(text).onFirst().performScrollTo().performClick()

    private fun inDialog(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private val amount get() = rule.onNode(hasSetTextAction() and hasText("จำนวนเงิน", substring = true))

    @Test
    fun savingIsTickedOffLikeABill() {
        plan("เงินเก็บ" to 3_000)
        start()
        assertTrue(isShown("ยังไม่ได้เก็บ"))
        assertTrue(isShown("งบวันนี้ ฿931.03")) // (30,000 − 3,000) / 29 days
        assertFalse(isShown("เก็บแล้วรวมทุกรอบ"))

        tap("เงินเก็บ") // the circle and the name do what the button does
        waitFor("เงินก้อนนี้กันไว้แล้ว งบรายวันไม่เปลี่ยน")
        inDialog("ยกเลิก").performClick()
        waitUntil { !isShown("เงินก้อนนี้กันไว้แล้ว") }

        tap("เก็บแล้ว")
        waitFor("เงินก้อนนี้กันไว้แล้ว งบรายวันไม่เปลี่ยน")
        inDialog("เก็บเงิน").assertExists()
        amount.assertTextContains("3000")
        inDialog("เก็บแล้ว").performClick()
        waitFor("เก็บแล้ว 26 พ.ย.")
        assertEquals("บันทึกเงินเก็บ ฿3,000 แล้ว", ShadowToast.getTextOfLatestToast())
        assertEquals(listOf(Triple("เงินเก็บ", 3_000L, today)), saved())
        assertTrue(repo.allExpenses().isEmpty())
        assertTrue(isShown("งบวันนี้ ฿931.03"))
        assertTrue(isShown("เก็บครบแล้ว ฿3,000"))
        rule.onNodeWithText("เก็บแล้วรวมทุกรอบ").assertTextContains("฿3,000")
        assertFalse(isShown("ยังไม่ได้เก็บ"))
        assertFalse(isShown("กันออกจากงบรายวัน"))
        rule.onAllNodesWithText("เงินเก็บ").onFirst().assertHasNoClickAction()
    }

    @Test
    fun whatWasPutAsideCanBeTakenBack() {
        plan("เงินเก็บ" to 3_000)
        putAside("เงินเก็บ", 3_000)
        start()
        rule.onNodeWithContentDescription("ลบเงินเก็บ ฿3,000 26 พ.ย.").performScrollTo().performClick()
        waitFor("ลบเงินเก็บ ฿3,000?")
        inDialog("ยกเลิก").performClick()
        rule.waitForIdle()
        assertEquals(1, saved().size)
        rule.onNodeWithContentDescription("ลบเงินเก็บ ฿3,000 26 พ.ย.").performClick()
        waitFor("ลบเงินเก็บ ฿3,000?")
        inDialog("ลบ").performClick()
        waitFor("ยังไม่ได้เก็บ")
        assertTrue(saved().isEmpty())
        assertFalse(isShown("เก็บแล้วรวมทุกรอบ"))
    }

    @Test
    fun itCanBeDoneInPartsAndBeMoreThanPlanned() {
        plan("กองทุน" to 2_000, "เงินเก็บ" to 1_000)
        start()
        assertEquals(2, count("ยังไม่ได้เก็บ"))
        tap("เก็บแล้ว") // the first of the two
        waitFor("เก็บเงิน: กองทุน")
        amount.performTextReplacement("500")
        inDialog("เก็บแล้ว").performClick()
        waitFor("เก็บแล้ว ฿500 · เหลืออีก ฿1,500")
        assertTrue(isShown("26 พ.ย. · ฿500"))

        tap("เก็บแล้ว")
        waitFor("เก็บเงิน: กองทุน")
        amount.assertTextContains("1500")
        amount.performTextReplacement("4400")
        waitFor("เกินที่กันไว้ ฿2,900 งบรายวันอาจลดลง")
        inDialog("เก็บแล้ว").performClick()
        waitFor("เก็บแล้ว 2 ครั้ง · ตั้งไว้ ฿2,000")
        assertTrue(isShown("งบวันนี้ ฿831.03")) // ฿100 a day less, for 29 days
        assertEquals(1, count("ยังไม่ได้เก็บ"))
        assertEquals(listOf(500L, 4_400L), saved().map { it.second })
    }

    @Test
    fun onceItIsAllPutAsideMoreCanBe() {
        plan("กองทุน" to 2_000, "เงินเก็บ" to 1_000)
        putAside("กองทุน", 2_000)
        putAside("เงินเก็บ", 1_000, payday)
        start()
        assertTrue(isShown("เก็บแล้ว 25 พ.ย. · สะสม ฿1,000"))
        tap("เก็บเพิ่ม")
        waitFor("มากกว่าที่ตั้งไว้ งบรายวันอาจลดลง")
        inDialog("กองทุน").assertIsSelected()
        inDialog("เงินเก็บ").performClick().assertIsSelected()
        amount.performTextInput("290")
        inDialog("เก็บแล้ว").performClick()
        waitFor("สะสม ฿1,290")
        rule.onNodeWithText("เก็บแล้วรวมทุกรอบ").assertTextContains("฿3,290")
        assertTrue(Triple("เงินเก็บ", 290L, today) in saved())
    }

    /** What went into the pots is added up over all periods, while each period has a page for its own. */
    @Test
    fun theTotalIsThatOfAllPeriods() {
        val before = plan("เงินเก็บ" to 2_500, from = payday.minusDays(30))
        putAside("เงินเก็บ", 2_500, payday.minusDays(5))
        plan("เงินเก็บ" to 3_000)
        putAside("เงินเก็บ", 1_000)
        start()
        rule.onNodeWithText("เก็บแล้วรวมทุกรอบ").assertTextContains("฿3,500")
        assertTrue(isShown("เก็บแล้ว ฿1,000 · เหลืออีก ฿2,000"))
        assertEquals(before, repo.plans.allPlans().last().id)
    }

    @Test
    fun anEarlierPeriodHasItsOwnPage() {
        val before = plan("เงินเก็บ" to 2_500, from = payday.minusDays(30))
        plan("เงินเก็บ" to 3_000)
        start(before)
        assertTrue(isShown("ยังไม่ได้เก็บ"))
        tap("เก็บแล้ว") // forgotten then
        waitFor("เก็บเงิน")
        assertFalse(isShown("งบรายวันไม่เปลี่ยน")) // that period is over
        inDialog("เก็บแล้ว").performClick()
        waitFor("เก็บแล้ว 24 พ.ย.")
        assertEquals(listOf(Triple("เงินเก็บ", 2_500L, payday.minusDays(1))), saved())
        assertFalse(isShown("เก็บแล้วรวมทุกรอบ"))
    }

    @Test
    fun aPlanWithoutSavingsLeadsToWhereTheyAreSet() {
        val id = plan()
        start()
        assertTrue(isShown("ยังไม่ได้ตั้งว่ารอบนี้จะเก็บเท่าไร"))
        assertFalse(isShown("เก็บเพิ่ม"))
        assertFalse(isShown("−฿0"))
        tap("ตั้งเงินเก็บ")
        assertEquals(listOf(id), edited)
    }
}

package com.nwx.expensetracker.ui

import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanMath
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.toMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** What the card about today's budget says, from a good start to money that has run out. */
class TodayBudgetCardTest {
    private val start = LocalDate.of(2026, 12, 1)

    /** On the [today]th of ten days with ฿10,000: ฿3,000 to save and ฿700 to spend each day, unless [target] is another. */
    private fun words(today: Int, vararg spent: Pair<Int, Long>, target: Long = 3_000, mode: LeftoverMode = LeftoverMode.ROLLOVER): List<Any> {
        val plan = Plan(1, start, start.plusDays(9), Cycle.Monthly(11), 1_000_000, target * 100, 0, mode)
        val expenses = spent.mapIndexed { i, (day, baht) ->
            Expense(i + 1L, baht * 100, 1, "", start.plusDays(day - 1L).atTime(12, 0).toMillis())
        }
        val status = PlanMath.status(plan, emptyList(), expenses, emptyList(), start.plusDays(today - 1L))
        return todayWords(status, status.today!!).run { listOf(level, title, outlook) }
    }

    @Test
    fun withinTheBudgetItLooksAheadToPayday() {
        assertEquals(
            listOf(BudgetLevel.FINE, "วันนี้ใช้ได้อีก", "อีก 10 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000"),
            words(1, 1 to 559),
        )
        assertEquals(listOf(BudgetLevel.FINE, "วันนี้ใช้ได้อีก", "พรุ่งนี้เงินเข้า · ยังเก็บได้ตามเป้า ฿3,000"), words(10))
        assertEquals(listOf(BudgetLevel.FINE, "วันนี้ใช้ได้อีก", "อีก 10 วันเงินเข้า"), words(1, target = 0))
        assertEquals(
            listOf(BudgetLevel.FINE, "วันนี้ใช้ได้อีก", "อีก 8 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000 · เก็บเพิ่มแล้ว ฿400"),
            words(3, 1 to 500, 2 to 500, mode = LeftoverMode.SAVE),
        )
    }

    @Test
    fun onceEverythingIsPutAsideItSaysSo() {
        val plan = Plan(1, start, start.plusDays(9), Cycle.Monthly(11), 1_000_000, 300_000, 0, LeftoverMode.ROLLOVER)
        val pots = listOf(Pot(1, "เงินเก็บ", 200_000) to 200_000L, Pot(2, "กองทุน", 100_000) to 100_000L)
        /** What it says with so many [baht] in each pot. */
        fun outlook(vararg baht: Long): String {
            val deposits = baht.mapIndexed { i, b -> Deposit(potId = i + 1L, amount = b * 100, time = start.atTime(9, 0).toMillis()) }
            return PlanMath.status(plan, emptyList(), emptyList(), emptyList(), start, pots, deposits).let { todayWords(it, it.today!!).outlook }
        }
        assertEquals("อีก 10 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000", outlook())
        assertEquals("อีก 10 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000", outlook(2_000, 999))
        assertEquals("อีก 10 วันเงินเข้า · เก็บครบแล้ว ฿3,000", outlook(2_000, 1_000))
        assertEquals("อีก 10 วันเงินเข้า · เก็บครบแล้ว ฿3,000 · เก็บเพิ่มแล้ว ฿500", outlook(2_000, 1_500))
    }

    @Test
    fun nearTheEndOfTheBudgetItWarns() {
        assertEquals(
            listOf(BudgetLevel.NEARLY_USED, "งบวันนี้ใกล้หมด เหลือ", "อีก 10 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000"),
            words(1, 1 to 560),
        )
        assertEquals(
            listOf(BudgetLevel.NEARLY_USED, "งบวันนี้หมดพอดี", "พรุ่งนี้ใช้ได้ ฿700 แล้วยังเก็บได้ตามเป้า"),
            words(1, 1 to 700),
        )
    }

    @Test
    fun overTheBudgetItSaysWhatThatMeansForTomorrow() {
        assertEquals(
            listOf(BudgetLevel.OVER, "วันนี้ใช้เกินงบ", "พรุ่งนี้ใช้ได้ ฿600 แล้วยังเก็บได้ตามเป้า"),
            words(1, 1 to 1_600),
        )
        assertEquals(listOf(BudgetLevel.OVER, "วันนี้ใช้เกินงบ", "พรุ่งนี้ใช้ได้ ฿900 · อีก 10 วันเงินเข้า"), words(1, 1 to 1_900, target = 0))
        // No budget for tomorrow in this period: it is the last day.
        assertEquals(listOf(BudgetLevel.OVER, "วันนี้ใช้เกินงบ", "พรุ่งนี้เงินเข้า · ขาดจากเป้า ฿1,000"), words(10, 10 to 8_000))
    }

    @Test
    fun onceTheMoneyHasRunOutItSaysSoAndHowMuchIsMissing() {
        assertEquals(
            listOf(BudgetLevel.OVER, "วันนี้ใช้เกินงบ", "เงินใช้ของรอบนี้หมดแล้ว · ขาดจากเป้า ฿500 · อีก 10 วันเงินเข้า"),
            words(1, 1 to 7_500),
        )
        assertEquals(listOf(BudgetLevel.OVER, "เงินใช้ของรอบนี้หมดแล้ว", "อีก 9 วันเงินเข้า · ขาดจากเป้า ฿500"), words(2, 1 to 7_500))
        assertEquals(listOf(BudgetLevel.OVER, "เงินใช้ของรอบนี้หมดแล้ว", "อีก 9 วันเงินเข้า · ใช้เกินแผน ฿500"), words(2, 1 to 10_500, target = 0))
        assertEquals(
            listOf(BudgetLevel.NEARLY_USED, "เงินใช้ของรอบนี้หมดแล้ว", "อีก 9 วันเงินเข้า · ยังเก็บได้ตามเป้า ฿3,000"),
            words(2, 1 to 7_000),
        )
        // What was put aside on the days before is used before the target is.
        assertEquals(
            listOf(BudgetLevel.OVER, "วันนี้ใช้เกินงบ", "เงินใช้ของรอบนี้หมดแล้ว · ยังเก็บได้ตามเป้า ฿3,000 · อีก 8 วันเงินเข้า"),
            words(3, 1 to 500, 2 to 500, 3 to 5_900, mode = LeftoverMode.SAVE),
        )
    }
}

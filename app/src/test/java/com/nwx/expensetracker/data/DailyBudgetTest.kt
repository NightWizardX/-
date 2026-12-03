package com.nwx.expensetracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs
import kotlin.random.Random

class DailyBudgetTest {
    private fun baht(b: Long) = b * 100
    private val start = LocalDate.of(2026, 11, 25) // payday
    private val end = LocalDate.of(2026, 12, 24) // day before the next payday: 30 days
    private fun day(n: Int): LocalDate = start.plusDays(n - 1L)

    private val bills = listOf(
        PlannedBill("ค่าเช่า", baht(3_500)),
        PlannedBill("ค่าโทรศัพท์และเน็ต", baht(600)),
        PlannedBill("ผ่อนมือถือ", baht(900)),
    )

    private fun plan(mode: LeftoverMode = LeftoverMode.ROLLOVER, bills: List<PlannedBill> = this.bills) = SavingsPlan(
        start, end, startingMoney = baht(15_000), savingsTarget = baht(3_000), reserve = baht(1_000), bills = bills, mode = mode,
    )

    @Test
    fun firstDaySharesWhatIsLeftOverThirtyDays() {
        val d = DailyBudget.today(plan(), day(1), emptyMap())
        assertEquals(30, d.daysLeft)
        assertEquals(baht(200), d.limit) // (15,000 - 5,000 - 3,000 - 1,000) / 30
        assertEquals(baht(6_000), d.left)
    }

    @Test
    fun overspendingLowersTheFollowingDays() {
        val spent = mapOf(day(1) to baht(250), day(2) to baht(150))
        val d2 = DailyBudget.today(plan(), day(2), spent)
        assertEquals(19_827L, d2.limit) // 5,750 / 29 = 198.27
        assertEquals(4_827L, d2.remaining)
        assertEquals(baht(200), DailyBudget.today(plan(), day(3), spent).limit) // 5,600 / 28
    }

    @Test
    fun saveModeSetsLeftoversAside() {
        val spent = mapOf(day(1) to baht(250), day(2) to baht(150))
        val d3 = DailyBudget.today(plan(LeftoverMode.SAVE), day(3), spent)
        assertEquals(4_827L, d3.savedExtra) // 48.27 from day 2
        assertEquals(19_827L, d3.limit) // 5,551.73 / 28 = 198.27, unchanged
    }

    @Test
    fun lastDayMayUseEverythingLeft() {
        val spent = (1..29).associate { day(it) to baht(190) }
        val d = DailyBudget.today(plan(), day(30), spent)
        assertEquals(1, d.daysLeft)
        assertEquals(baht(6_000 - 29 * 190), d.limit)
    }

    @Test
    fun overspentPeriodGivesZeroAndShowsTheShortfall() {
        val d = DailyBudget.today(plan(), day(2), mapOf(day(1) to baht(6_500)))
        assertEquals(0L, d.limit)
        assertEquals(-baht(500), d.left)
    }

    @Test
    fun targetTooHighGivesZero() {
        assertEquals(0L, DailyBudget.today(plan().copy(savingsTarget = baht(10_000)), day(1), emptyMap()).limit)
    }

    @Test
    fun incomeCountsFromTheDayItArrives() {
        val spent = (1..10).associate { day(it) to baht(200) }
        val income = mapOf(day(11) to baht(2_000))
        assertEquals(baht(200), DailyBudget.today(plan(), day(10), spent, income).limit)
        assertEquals(baht(300), DailyBudget.today(plan(), day(11), spent, income).limit) // (4,000 + 2,000) / 20
    }

    @Test
    fun billCostingMoreThanPlannedLowersTheLimitFromTheDayItIsPaid() {
        val spent = (1..4).associate { day(it) to baht(200) }
        val paidMore = bills.map { if (it.name == "ค่าโทรศัพท์และเน็ต") it.copy(paidOn = day(5), paid = baht(1_120)) else it }
        assertEquals(baht(200), DailyBudget.today(plan(bills = paidMore), day(4), spent).limit) // 5,400 / 27
        assertEquals(baht(180), DailyBudget.today(plan(bills = paidMore), day(5), spent).limit) // (5,200 - 520) / 26
    }

    @Test
    fun spendingExactlyTheLimitEndsWithExactlyTheTarget() {
        for (mode in LeftoverMode.entries) {
            val p = plan(mode).copy(end = start.plusDays(30)) // 31 days: 6,000 doesn't divide evenly
            val spent = mutableMapOf<LocalDate, Long>()
            var d = p.start
            while (!d.isAfter(p.end)) {
                spent[d] = DailyBudget.today(p, d, spent).limit
                d = d.plusDays(1)
            }
            assertEquals(baht(3_000), DailyBudget.saved(p, spent))
        }
    }

    @Test
    fun stayingWithinEachDaysLimitAlwaysReachesTheTarget() {
        val rnd = Random(2569)
        repeat(3_000) {
            val len = rnd.nextInt(1, 63)
            val s = LocalDate.of(2026, 1, 1).plusDays(rnd.nextLong(0, 730))
            val p = SavingsPlan(
                start = s,
                end = s.plusDays(len - 1L),
                startingMoney = rnd.nextLong(0, 5_000_000),
                savingsTarget = rnd.nextLong(0, 1_000_000),
                reserve = rnd.nextLong(0, 300_000),
                bills = List(rnd.nextInt(0, 4)) { PlannedBill("b$it", rnd.nextLong(0, 500_000)) },
                mode = if (rnd.nextBoolean()) LeftoverMode.SAVE else LeftoverMode.ROLLOVER,
            )
            val income = mutableMapOf<LocalDate, Long>()
            val spent = mutableMapOf<LocalDate, Long>()
            var bills = p.bills
            for (i in 0 until len) {
                val d = s.plusDays(i.toLong())
                if (rnd.nextInt(10) == 0) income[d] = rnd.nextLong(1, 300_000)
                // Bills are paid on random days, never for more than planned.
                bills = bills.map { b ->
                    if (b.paidOn == null && rnd.nextInt(8) == 0) b.copy(paidOn = d, paid = rnd.nextLong(0, b.planned + 1)) else b
                }
                val today = DailyBudget.today(p.copy(bills = bills), d, spent, income)
                assertTrue(today.limit >= 0)
                spent[d] = rnd.nextLong(0, today.limit + 1)
            }
            val saved = DailyBudget.saved(p.copy(bills = bills), spent, income)
            val forSpending = p.startingMoney - p.bills.sumOf { it.planned } - p.savingsTarget - p.reserve
            if (forSpending >= 0) assertTrue("saved $saved < target ${p.savingsTarget} for $p", saved >= p.savingsTarget)
        }
    }

    @Test
    fun saveModeKeepsTheLimitSteady() {
        val rnd = Random(7)
        val p = plan(LeftoverMode.SAVE).copy(end = start.plusDays(30))
        val spent = mutableMapOf<LocalDate, Long>()
        var previous: Long? = null
        var d = p.start
        while (!d.isAfter(p.end)) {
            val b = DailyBudget.today(p, d, spent)
            previous?.let { assertTrue("limit moved from $it to ${b.limit}", abs(b.limit - it) <= 1) }
            previous = b.limit
            spent[d] = rnd.nextLong(0, b.limit + 1)
            d = d.plusDays(1)
        }
    }

    @Test
    fun goalTargetPerPeriod() {
        assertEquals(baht(3_000), DailyBudget.targetPerPeriod(baht(36_000), 0, 12))
        assertEquals(baht(3_250), DailyBudget.targetPerPeriod(baht(36_000), baht(10_000), 8))
        assertEquals(1L, DailyBudget.targetPerPeriod(10L, 0, 12)) // rounded up so the goal is reached
        assertEquals(0L, DailyBudget.targetPerPeriod(baht(100), baht(150), 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun dayOutsideThePeriodIsRejected() {
        DailyBudget.today(plan(), end.plusDays(1), emptyMap())
    }

    @Test
    fun historyGivesEachDayAsTodayWouldAndStopsAtTheEnd() {
        val rnd = Random(11)
        for (mode in LeftoverMode.entries) {
            val p = plan(mode)
            val spent = (1..30).associate { day(it) to rnd.nextLong(0, baht(400)) }
            val income = mapOf(day(12) to baht(1_500))
            val all = DailyBudget.history(p, end.plusDays(10), spent, income)
            assertEquals(30, all.size)
            assertEquals(start, all.first().date)
            assertEquals(end, all.last().date)
            all.forEach { assertEquals(DailyBudget.today(p, it.date, spent, income), it) }
        }
    }
}

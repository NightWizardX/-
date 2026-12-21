package com.nwx.expensetracker.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Plans as stored in the database; numbers follow the worked example in docs/daily-budget-plan.md. */
@RunWith(RobolectricTestRunner::class)
class PlanStoreTest {
    private lateinit var context: Context
    private lateinit var repo: Repository
    private val start = LocalDate.of(2026, 11, 25) // payday
    private val payday = Cycle.Monthly(25)

    private fun baht(b: Long) = b * 100
    private fun day(n: Int): LocalDate = start.plusDays(n - 1L)
    private fun at(date: LocalDate, hour: Int = 12) = LocalDateTime.of(date, LocalTime.of(hour, 0)).toMillis()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repo = testRepository(context)
    }

    private val food get() = repo.categories().first { it.name == "อาหาร" }.id

    private fun plan(from: LocalDate = start, mode: LeftoverMode = LeftoverMode.ROLLOVER) = Plan(
        start = from,
        end = payday.periodEnd(from),
        cycle = payday,
        startingMoney = baht(15_000),
        target = baht(3_000),
        reserve = baht(1_000),
        mode = mode,
    )

    private val bills = listOf(
        Bill(name = "ค่าเช่า", amount = baht(3_500)),
        Bill(name = "ค่าโทรศัพท์และเน็ต", amount = baht(600)),
        Bill(name = "ผ่อนมือถือ", amount = baht(900)),
    )

    private fun saved(): Plan = repo.plans.plan(repo.plans.save(plan(), bills))!!

    private fun bill(plan: Plan, name: String) = repo.plans.planBills(plan.id).first { it.first.name == name }.first

    private fun spend(date: LocalDate, amount: Long, billId: Long? = null, excluded: Boolean = false, hour: Int = 12) =
        repo.saveExpense(Expense(amount = amount, categoryId = food, note = "", time = at(date, hour), billId = billId, excluded = excluded))

    private fun Plan.on(date: LocalDate) = repo.plans.status(this, date).today!!

    @Test
    fun planFollowsTheWorkedExample() {
        val p = saved()
        assertEquals(LocalDate.of(2026, 12, 24), p.end)
        assertEquals(p, repo.plans.planOn(day(30)))
        assertEquals(baht(200), p.on(day(1)).limit)
        spend(day(1), baht(250))
        spend(day(2), baht(150))
        assertEquals(19_827L, p.on(day(2)).limit)
        assertEquals(4_827L, p.on(day(2)).remaining)
        assertEquals(baht(200), p.on(day(3)).limit)
        assertEquals(19_827L, repo.plans.plan(repo.plans.save(plan(mode = LeftoverMode.SAVE), bills))!!.on(day(3)).limit)
    }

    @Test
    fun billPaymentsAndExcludedExpensesLeaveTheDailyLimitAlone() {
        val p = saved()
        val rent = bill(p, "ค่าเช่า")
        spend(day(1), baht(3_500), billId = rent.id)
        spend(day(1), baht(2_000), excluded = true)
        val s = repo.plans.status(p, day(1))
        assertEquals(baht(200), s.today!!.limit)
        assertEquals(0L, s.today!!.spent)
        assertTrue(s.bills.first { it.bill.id == rent.id }.isPaid)
        assertEquals(listOf(false, false), s.bills.filter { it.bill.id != rent.id }.map { it.isPaid })
    }

    @Test
    fun billCostingMoreLowersTheLimitFromTheDayItIsPaid() {
        val p = saved()
        (1..4).forEach { spend(day(it), baht(200)) }
        spend(day(5), baht(1_120), billId = bill(p, "ค่าโทรศัพท์และเน็ต").id)
        assertEquals(baht(200), p.on(day(4)).limit)
        assertEquals(baht(180), p.on(day(5)).limit)
    }

    @Test
    fun incomeCountsFromItsDay() {
        val p = saved()
        (1..10).forEach { spend(day(it), baht(200)) }
        val id = repo.plans.saveIncome(Income(amount = baht(2_000), time = at(day(11), 9), note = "งานเสริม"))
        assertEquals(baht(200), p.on(day(10)).limit)
        assertEquals(baht(300), p.on(day(11)).limit)
        assertEquals(listOf("งานเสริม"), repo.plans.status(p, day(11)).incomes.map { it.note })
        repo.plans.deleteIncome(id)
        assertEquals(baht(200), p.on(day(11)).limit)
    }

    @Test
    fun billTakenOutOfThePlanCountsItsPaymentsAsSpending() {
        val p = saved()
        val stored = repo.plans.planBills(p.id).map { it.first }
        val installment = stored.first { it.name == "ผ่อนมือถือ" }
        spend(day(1), baht(900), billId = installment.id)
        repo.plans.save(p, stored - installment)

        assertEquals(listOf("ค่าเช่า", "ค่าโทรศัพท์และเน็ต"), repo.plans.activeBills().map { it.name })
        val today = p.on(day(1))
        assertEquals(baht(900), today.spent)
        assertEquals(baht(230), today.limit) // (15,000 − 4,100 − 3,000 − 1,000) / 30
    }

    @Test
    fun newPlanEndsTheRunningOneAndKeepsItsBills() {
        val first = saved()
        // Paid early: a new period starts on day 20.
        val second = repo.plans.save(plan(from = day(20)), repo.plans.activeBills())
        assertEquals(day(19), repo.plans.plan(first.id)!!.end)
        assertEquals(second, repo.plans.planOn(day(20))!!.id)
        assertEquals(3, repo.plans.planBills(first.id).size)

        // Starting again the same day replaces it.
        val third = repo.plans.save(plan(from = day(20)).copy(target = baht(4_000)), repo.plans.activeBills())
        assertNull(repo.plans.plan(second))
        assertEquals(third, repo.plans.latest()!!.id)
        assertEquals(baht(4_000), repo.plans.planOn(day(21))!!.target)
    }

    @Test
    fun aPlanCannotRunIntoALaterOne() {
        val first = saved()
        repo.plans.save(plan(from = day(20)), repo.plans.activeBills())
        val trimmed = repo.plans.plan(first.id)!!
        val longer = runCatching { repo.plans.save(trimmed.copy(end = day(25)), repo.plans.activeBills()) }
        assertTrue(longer.isFailure)
        assertEquals("nothing changed", day(19), repo.plans.plan(first.id)!!.end)
        assertEquals(listOf(day(20), start), repo.plans.allPlans().map { it.start })
    }

    @Test
    fun dashboardShowsTheLastPlanUntilANewOneStarts() {
        val p = saved()
        spend(day(3), baht(1_000))
        assertEquals(p.id, repo.plans.dashboardStatus(day(30))!!.plan.id)
        val after = repo.plans.dashboardStatus(day(31))!!
        assertTrue(after.finished)
        assertNull(after.today)
        assertEquals(baht(3_000 + 6_000 - 1_000), after.saved)
        assertEquals(30, after.days.size)
    }

    @Test
    fun impactSaysWhenAnExpenseGoesOverTheLimit() {
        saved()
        spend(day(1), baht(150))
        val dinner = Expense(amount = baht(102), categoryId = food, note = "", time = at(day(1), 18))
        val impact = repo.plans.impact(day(1), null, dinner)!!
        assertEquals(baht(50), impact.before.remaining)
        assertEquals(-baht(52), impact.after.remaining)
        assertEquals(19_820L, impact.tomorrowLimit) // (6,000 − 252) / 29

        // Editing the 150 down to 100 frees 50 baht.
        val lunch = repo.allExpenses().single()
        val smaller = repo.plans.impact(day(1), lunch, lunch.copy(amount = baht(100)))!!
        assertEquals(baht(100), smaller.after.remaining)
        assertNull(repo.plans.impact(day(31), null, dinner))
    }

    @Test
    fun csvKeepsBillPaymentsAndExcludedExpenses() {
        val p = saved()
        spend(day(1), baht(3_500), billId = bill(p, "ค่าเช่า").id)
        spend(day(2), baht(5_000), excluded = true)
        spend(day(2), baht(80))
        val out = ByteArrayOutputStream()
        repo.exportCsv(out)
        val text = out.toString("UTF-8")
        assertTrue(text, text.contains(",จ่ายบิล: ค่าเช่า\n"))
        assertTrue(text, text.contains(",ไม่นับในงบ\n"))

        val other = testRepository(context)
        other.plans.save(plan(), listOf(Bill(name = "ค่าเช่า", amount = baht(3_500))))
        assertEquals(CsvImport(added = 3, duplicates = 0, unreadable = 0), other.importCsv(ByteArrayInputStream(out.toByteArray())))
        val imported = other.allExpenses()
        assertEquals(other.plans.activeBills().single().id, imported.first { it.amount == baht(3_500) }.billId)
        assertTrue(imported.first { it.amount == baht(5_000) }.excluded)
        assertNull(imported.first { it.amount == baht(80) }.billId)
        // A file from version 1.0 (no budget column) still imports.
        val old = "date,time,amount,category,emoji,note\n2026-11-30,08:15,45,อาหาร,🍜,โจ๊ก\n"
        assertEquals(CsvImport(added = 1, duplicates = 0, unreadable = 0), other.importCsv(ByteArrayInputStream(old.toByteArray())))
    }

    @Test
    fun usualSpendingLeavesOutFixedCostsBillsAndExcludedExpenses() {
        val today = LocalDate.of(2026, 12, 3)
        val rent = repo.categories().first { it.name == "ที่พัก" }.id
        for (i in 1..30) spend(today.minusDays(i.toLong()), baht(250))
        repo.saveExpense(Expense(amount = baht(3_500), categoryId = rent, note = "", time = at(today.minusDays(5))))
        spend(today.minusDays(3), baht(900), billId = 99)
        spend(today.minusDays(2), baht(9_000), excluded = true)
        spend(today, baht(5_000)) // today isn't over yet
        spend(today.minusDays(31), baht(5_000)) // too old
        assertEquals(baht(250), repo.plans.usualDailySpending(today))

        // Too little history to go by.
        val newUser = testRepository(context)
        newUser.saveExpense(Expense(amount = baht(100), categoryId = food, note = "", time = at(today.minusDays(10))))
        assertNull(newUser.plans.usualDailySpending(today))
    }

    @Test
    fun deletingAPlanKeepsItsExpenses() {
        val p = saved()
        spend(day(1), baht(3_500), billId = bill(p, "ค่าเช่า").id)
        repo.plans.delete(p.id)
        assertNull(repo.plans.latest())
        assertEquals(1, repo.allExpenses().size)
        assertNull(repo.plans.dashboardStatus(day(2)))
    }
}

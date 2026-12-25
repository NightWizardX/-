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

    /** The one pot the plan's target goes into, unless [amounts] says otherwise: names and baht. */
    private fun pots(vararg amounts: Pair<String, Long> = arrayOf("เงินเก็บ" to 3_000L)) =
        amounts.map { (name, amount) -> Pot(name = name, amount = baht(amount)) }

    private fun saved(): Plan = repo.plans.plan(repo.plans.save(plan(), bills, pots()))!!

    private fun bill(plan: Plan, name: String) = repo.plans.planBills(plan.id).first { it.first.name == name }.first

    private fun pot(name: String) = repo.plans.allPots().single { it.name == name }

    private fun putAside(pot: Pot, date: LocalDate, amount: Long, hour: Int = 12) =
        repo.plans.saveDeposit(Deposit(potId = pot.id, amount = amount, time = at(date, hour)))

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
        assertEquals(19_827L, repo.plans.plan(repo.plans.save(plan(mode = LeftoverMode.SAVE), bills, pots()))!!.on(day(3)).limit)
    }

    @Test
    fun billPaymentsAndExcludedExpensesLeaveTheDailyLimitAlone() {
        val p = saved()
        val rent = bill(p, "ค่าเช่า")
        spend(day(1), baht(3_500), billId = rent.id)
        spend(day(1), baht(2_000), excluded = true)
        val s = repo.plans.status(p, day(1))
        assertEquals(baht(200), s.today!!.limit)
        assertEquals(0L, s.today.spent)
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
        repo.plans.save(p, stored - installment, repo.plans.activePots())

        assertEquals(listOf("ค่าเช่า", "ค่าโทรศัพท์และเน็ต"), repo.plans.activeBills().map { it.name })
        val today = p.on(day(1))
        assertEquals(baht(900), today.spent)
        assertEquals(baht(230), today.limit) // (15,000 − 4,100 − 3,000 − 1,000) / 30
    }

    @Test
    fun newPlanEndsTheRunningOneAndKeepsItsBills() {
        val first = saved()
        // Paid early: a new period starts on day 20.
        val second = repo.plans.save(plan(from = day(20)), repo.plans.activeBills(), repo.plans.activePots())
        assertEquals(day(19), repo.plans.plan(first.id)!!.end)
        assertEquals(second, repo.plans.planOn(day(20))!!.id)
        assertEquals(3, repo.plans.planBills(first.id).size)

        // Starting again the same day replaces it.
        val third = repo.plans.save(plan(from = day(20)).copy(target = baht(4_000)), repo.plans.activeBills(), pots("เงินเก็บ" to 4_000))
        assertNull(repo.plans.plan(second))
        assertEquals(third, repo.plans.latest()!!.id)
        assertEquals(baht(4_000), repo.plans.planOn(day(21))!!.target)
    }

    @Test
    fun aPlanCannotRunIntoALaterOne() {
        val first = saved()
        repo.plans.save(plan(from = day(20)), repo.plans.activeBills(), repo.plans.activePots())
        val trimmed = repo.plans.plan(first.id)!!
        val longer = runCatching { repo.plans.save(trimmed.copy(end = day(25)), repo.plans.activeBills(), repo.plans.activePots()) }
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
        other.plans.save(plan(), listOf(Bill(name = "ค่าเช่า", amount = baht(3_500))), pots())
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

    // ---------- savings ----------

    /** Like a bill, money put aside comes out of what was held back for it; unlike a bill, it is still the user's. */
    @Test
    fun moneyPutAsideTicksItsPotOffAndLeavesTheDailyLimitAlone() {
        val p = repo.plans.plan(repo.plans.save(plan(), bills, pots("กองทุน" to 2_000, "เงินเก็บ" to 1_000)))!!
        assertEquals(listOf(baht(2_000), baht(1_000)), repo.plans.status(p, day(1)).pots.map { it.due })
        putAside(pot("กองทุน"), day(1), baht(2_000))
        putAside(pot("เงินเก็บ"), day(1), baht(400))

        val s = repo.plans.status(p, day(1))
        assertEquals(baht(200), s.today!!.limit)
        assertEquals(0L, s.today.spent)
        assertEquals(baht(6_000), s.today.left)
        assertEquals(listOf(0L, baht(600)), s.pots.map { it.due })
        assertEquals("saved whether it is in a pot or not", baht(9_000), s.saved)
        assertTrue(repo.allExpenses().isEmpty())

        putAside(pot("เงินเก็บ"), day(3), baht(600))
        assertEquals(listOf(baht(400), baht(600)), repo.plans.status(p, day(3)).pots[1].deposits.map { it.amount })
        assertEquals(0L, repo.plans.status(p, day(3)).pots[1].due)
        assertEquals(mapOf(pot("กองทุน").id to baht(2_000), pot("เงินเก็บ").id to baht(1_000)), repo.plans.putAside())
    }

    @Test
    fun puttingMoreAsideThanPlannedLowersTheLimitFromThatDay() {
        val p = saved()
        (1..4).forEach { spend(day(it), baht(200)) }
        val id = putAside(pot("เงินเก็บ"), day(5), baht(3_520))
        assertEquals(baht(200), p.on(day(4)).limit)
        assertEquals(baht(180), p.on(day(5)).limit) // (5,200 − 520) / 26
        assertEquals(baht(520), p.on(day(5)).savedExtra)
        repo.plans.deleteDeposit(id)
        assertEquals(baht(200), p.on(day(5)).limit)
        assertEquals(emptyMap<Long, Long>(), repo.plans.putAside())
    }

    @Test
    fun aPotTakenOutOfThePlanKeepsWhatWentIntoIt() {
        val p = repo.plans.plan(repo.plans.save(plan(), bills, pots("กองทุน" to 2_000, "เงินเก็บ" to 1_000)))!!
        val fund = pot("กองทุน")
        putAside(fund, day(1), baht(500))
        repo.plans.save(p.copy(target = baht(1_000)), repo.plans.activeBills(), listOf(pot("เงินเก็บ")))

        val s = repo.plans.status(repo.plans.plan(p.id)!!, day(1))
        assertEquals(listOf("เงินเก็บ" to baht(1_000), "กองทุน" to 0L), s.pots.map { it.pot.name to it.planned })
        assertEquals(baht(500), s.pots[1].putAside)
        assertEquals(baht(500), s.today!!.savedExtra)
        assertEquals(25_000L, s.today.limit) // (15,000 − 5,000 − 1,000 − 1,000 − 500) / 30
        assertEquals("not offered for the next plan", listOf("เงินเก็บ"), repo.plans.activePots().map { it.name })
    }

    /** What was saved adds up over the periods, also after one in which nothing was saved. */
    @Test
    fun aPotTakenUpAgainGoesOnWithWhatWasSavedInIt() {
        saved()
        putAside(pot("เงินเก็บ"), day(2), baht(3_000))
        repo.plans.save(plan(from = day(31)).copy(target = 0), emptyList(), emptyList())
        assertTrue(repo.plans.activePots().isEmpty())

        val third = plan(from = LocalDate.of(2027, 1, 25))
        repo.plans.save(third, emptyList(), listOf(Pot(name = " เงินเก็บ ", amount = baht(3_000))))
        val pot = repo.plans.allPots().single()
        assertEquals("เงินเก็บ", pot.name)
        assertTrue(pot.active)
        putAside(pot, third.start, baht(2_500))
        assertEquals(mapOf(pot.id to baht(5_500)), repo.plans.putAside())
        // Each plan has only what was put aside in its own period.
        assertEquals(listOf(baht(2_500), 0L, baht(3_000)), repo.plans.allPlans().map { repo.plans.status(it, third.start).pots.sumOf { p -> p.putAside } })
    }

    @Test
    fun theTargetIsWhatGoesIntoThePots() {
        assertTrue(runCatching { repo.plans.save(plan(), bills, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.plans.save(plan(), bills, pots("เงินเก็บ" to 2_999)) }.isFailure)
        assertTrue(runCatching { repo.plans.save(plan(), bills, pots("เงินเก็บ" to 3_000, "กองทุน" to 0)) }.isFailure)
        assertTrue(runCatching { repo.plans.save(plan(), bills, pots(" " to 3_000)) }.isFailure)
        assertTrue(repo.plans.allPlans().isEmpty() && repo.plans.allPots().isEmpty() && repo.plans.allBills().isEmpty())
    }

    @Test
    fun startingThePlanAgainKeepsWhatWasPutAside() {
        saved()
        putAside(pot("เงินเก็บ"), day(1), baht(3_000))
        val again = repo.plans.plan(repo.plans.save(plan(), repo.plans.activeBills(), repo.plans.activePots()))!!
        assertEquals(1, repo.plans.allPlans().size)
        assertEquals(0L, repo.plans.status(again, day(1)).pots.single().due)

        repo.plans.delete(again.id)
        assertEquals(mapOf(pot("เงินเก็บ").id to baht(3_000)), repo.plans.putAside())
    }

    /** A transfer to a savings account that was recorded as an expense becomes savings, in one step. */
    @Test
    fun anExpenseCanBecomeSavings() {
        val p = saved()
        spend(day(1), baht(80))
        val transfer = spend(day(1), baht(3_000), excluded = true, hour = 9)
        val instead = Deposit(potId = pot("เงินเก็บ").id, amount = baht(3_000), time = at(day(1), 9), note = "โอนเข้าออมทรัพย์")
        val before = repo.expense(transfer)!!
        assertEquals(baht(120), repo.plans.impact(day(1), before, null, instead)!!.after.remaining)
        repo.plans.saveDeposit(instead, insteadOf = transfer)

        assertEquals(listOf(baht(80)), repo.allExpenses().map { it.amount })
        val put = repo.plans.status(p, day(1)).pots.single().deposits.single()
        assertEquals(instead.copy(id = put.id), put)
        assertEquals(baht(120), p.on(day(1)).remaining)
    }

    @Test
    fun impactOfPuttingMoneyAside() {
        saved()
        fun impact(amount: Long, potId: Long = pot("เงินเก็บ").id) =
            repo.plans.impact(day(1), null, null, Deposit(potId = potId, amount = amount, time = at(day(1))))!!
        assertEquals(baht(200) to baht(200), impact(baht(3_000)).run { before.limit to after.limit })
        assertEquals(baht(200) to baht(190), impact(baht(3_300)).run { before.limit to after.limit })
        assertEquals("a pot that isn't in the plan", baht(100), impact(baht(3_000), potId = 99).after.limit)
        assertNull(repo.plans.impact(day(31), null, null, Deposit(potId = 1, amount = 1, time = at(day(31)))))
    }

    @Test
    fun aPaymentRecordedAlreadyIsFoundWhicheverWayItWasRecorded() {
        saved()
        val lunch = spend(day(1), baht(80), hour = 12)
        putAside(pot("เงินเก็บ"), day(1), baht(3_000), hour = 9)
        assertEquals(Recorded(baht(80), at(day(1), 12)), repo.similar(baht(80), at(day(1), 12) + 90_000, exceptId = 0))
        assertEquals(Recorded(baht(3_000), at(day(1), 9)), repo.similar(baht(3_000), at(day(1), 9) - 90_000, exceptId = 0))
        assertNull("the one being changed", repo.similar(baht(80), at(day(1), 12), exceptId = lunch))
        assertNull(repo.similar(baht(80), at(day(1), 12) + 180_000, exceptId = 0))
        assertNull(repo.similar(baht(81), at(day(1), 12), exceptId = 0))
    }
}

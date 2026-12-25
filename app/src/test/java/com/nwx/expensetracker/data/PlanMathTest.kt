package com.nwx.expensetracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PlanMathTest {
    private fun d(y: Int, m: Int, day: Int): LocalDate = LocalDate.of(y, m, day)
    private fun at(date: LocalDate) = LocalDateTime.of(date, LocalTime.NOON).toMillis()

    @Test
    fun monthlyPaydayMovesToTheLastDayOfShortMonths() {
        val endOfMonth = Cycle.Monthly(31)
        assertEquals(d(2026, 2, 28), endOfMonth.nextPayday(d(2026, 1, 31)))
        assertEquals(d(2026, 3, 31), endOfMonth.nextPayday(d(2026, 2, 28)))
        assertEquals(d(2028, 2, 29), endOfMonth.nextPayday(d(2028, 2, 1)))
        assertEquals(d(2026, 1, 31), endOfMonth.nextPayday(d(2026, 1, 30)))

        val the25th = Cycle.Monthly(25)
        assertEquals(d(2026, 12, 25), the25th.nextPayday(d(2026, 12, 3)))
        assertEquals(d(2027, 1, 25), the25th.nextPayday(d(2026, 12, 25)))
        assertEquals(d(2026, 12, 24), the25th.periodEnd(d(2026, 11, 25)))
        // Starting the day before payday gives a one-day period.
        assertEquals(d(2026, 12, 24), the25th.periodEnd(d(2026, 12, 24)))
    }

    @Test
    fun weeklyPayday() {
        val friday = Cycle.Weekly(DayOfWeek.FRIDAY)
        assertEquals(d(2026, 12, 4), friday.nextPayday(d(2026, 12, 3))) // Thursday
        assertEquals(d(2026, 12, 11), friday.nextPayday(d(2026, 12, 4))) // Friday
        assertEquals(d(2026, 12, 10), friday.periodEnd(d(2026, 12, 4)))
    }

    @Test
    fun governmentSalaryPayday() {
        val salary = Cycle.GovernmentSalary
        assertEquals(d(2026, 12, 25), salary.nextPayday(d(2026, 12, 9)))
        assertEquals(d(2027, 1, 26), salary.nextPayday(d(2026, 12, 25)))
        assertEquals(d(2026, 12, 24), salary.periodEnd(d(2026, 11, 25)))
        // Holidays on 28–30 July 2026 bring the pay day forward to the 23rd.
        assertEquals(d(2026, 7, 22), salary.periodEnd(d(2026, 6, 25)))
    }

    @Test
    fun cycleIsStoredAsText() {
        val cycles = listOf(
            Cycle.Monthly(1), Cycle.Monthly(31), Cycle.Weekly(DayOfWeek.MONDAY), Cycle.Weekly(DayOfWeek.SUNDAY),
            Cycle.GovernmentSalary,
        )
        for (c in cycles) assertEquals(c, Cycle.decode(c.encode()))
        for (bad in listOf("", "M", "M0", "M32", "W8", "X5", "M1x", "G", "G0", "G2", "G1x")) assertNull(bad, Cycle.decode(bad))
    }

    private val plan = Plan(
        start = d(2026, 11, 25),
        end = d(2026, 12, 24),
        cycle = Cycle.Monthly(25),
        startingMoney = 1_500_000,
        target = 300_000,
        reserve = 100_000,
        mode = LeftoverMode.ROLLOVER,
    )
    private val rent = Bill(1, "ค่าเช่า", 350_000)
    private val savings = Pot(1, "เงินเก็บ", 300_000)

    @Test
    fun recordsOutsideThePeriodAreIgnored() {
        val expenses = listOf(
            Expense(1, 99_999, 1, "", at(d(2026, 11, 24))),
            Expense(2, 99_999, 1, "", at(d(2026, 12, 25))),
            Expense(3, 25_000, 1, "", at(d(2026, 11, 25))),
        )
        val incomes = listOf(Income(1, 500_000, at(d(2026, 11, 20))))
        val s = PlanMath.status(plan, listOf(rent to 350_000L), expenses, incomes, d(2026, 11, 26))
        assertEquals(listOf(25_000L, 0L), s.days.map { it.spent })
        assertTrue(s.incomes.isEmpty())
        assertEquals(1_500_000L - 350_000 - 300_000 - 100_000, s.forSpending)
        assertFalse(s.finished)
    }

    @Test
    fun billPaidInPartsCountsFromTheFirstPayment() {
        val expenses = listOf(
            Expense(1, 200_000, 1, "", at(d(2026, 11, 27)), billId = rent.id),
            Expense(2, 150_000, 1, "", at(d(2026, 12, 2)), billId = rent.id),
        )
        val s = PlanMath.status(plan, listOf(rent to 350_000L), expenses, emptyList(), d(2026, 12, 3))
        val bill = s.bills.single()
        assertEquals(350_000L, bill.paid)
        assertEquals(d(2026, 11, 27), bill.paidOn)
        assertTrue(s.days.all { it.spent == 0L })
    }

    @Test
    fun futureDayHasNoBudgetYet() {
        val s = PlanMath.status(plan, emptyList(), emptyList(), emptyList(), d(2026, 11, 1))
        assertTrue(s.days.isEmpty())
        assertNull(s.today)
    }

    @Test
    fun tomorrowsLimitIsWhatTomorrowWillShow() {
        val expenses = listOf(Expense(1, 40_000, 1, "", at(d(2026, 11, 25))))
        val bills = listOf(rent to 350_000L)
        val pots = listOf(savings to 300_000L)
        // The second one is more than what is held back for it.
        val deposits = listOf(Deposit(1, savings.id, 200_000, at(d(2026, 11, 28))), Deposit(2, savings.id, 180_000, at(d(2026, 12, 5))))
        for (mode in LeftoverMode.values()) {
            val p = plan.copy(mode = mode)
            fun on(day: LocalDate) = PlanMath.status(p, bills, expenses, emptyList(), day, pots, deposits)
            var day = p.start
            while (day.isBefore(p.end)) {
                assertEquals("$mode $day", on(day.plusDays(1)).today!!.limit, on(day).tomorrowLimit)
                assertEquals(day, on(day).days.last().date)
                day = day.plusDays(1)
            }
            // Nothing to say about the day after the last one.
            assertNull(on(p.end).tomorrowLimit)
            assertNull(on(p.end.plusDays(1)).tomorrowLimit)
            assertEquals(p.days, on(p.end.plusDays(1)).days.size)
        }
    }

    /** Someone with 10,000 left sets up a plan on a day with things already recorded: those must not count twice. */
    @Test
    fun aNewPlanStartsWithTheMoneyThereWasBeforeTodaysRecords() {
        val today = plan.start
        val expenses = listOf(
            Expense(1, 12_000, 1, "", at(today)),
            Expense(2, 350_000, 1, "", at(today), billId = rent.id),
            Expense(3, 77_700, 1, "", at(today), excluded = true), // a plan leaves it out, so nothing to add back
            Expense(4, 99_999, 1, "", at(today.minusDays(1))),
        )
        val incomes = listOf(Income(1, 50_000, at(today)), Income(2, 99_999, at(today.minusDays(1))))
        val deposits = listOf(Deposit(1, savings.id, 300_000, at(today)), Deposit(2, savings.id, 99_999, at(today.minusDays(1))))
        val start = PlanMath.startingMoney(1_000_000, today, expenses, incomes, deposits)
        assertEquals(1_000_000L + 12_000 + 350_000 + 300_000 - 50_000, start)
        assertEquals(1_000_000L, PlanMath.moneyNow(start, today, expenses, incomes, deposits))

        // What is left of it after all that is what there is now.
        val s = PlanMath.status(
            plan.copy(startingMoney = start, reserve = 0), listOf(rent to 350_000L), expenses, incomes, today, listOf(savings to 300_000L), deposits,
        )
        assertEquals(1_000_000L, s.today!!.left)
        assertEquals(1_000_000L + 300_000, s.saved)

        // Received more today than there is left: what it was spent on isn't recorded.
        assertEquals(0L, PlanMath.startingMoney(10_000, today, emptyList(), incomes))
        assertEquals(1_000_000L, PlanMath.startingMoney(1_000_000, today, emptyList(), emptyList()))
    }

    @Test
    fun slipSuggestsTheUnpaidBillItPays() {
        val phone = Bill(2, "ค่าโทรศัพท์", 60_000)
        val gym = Bill(3, "ฟิตเนส", 60_000)
        val unpaid = listOf(
            BillStatus(rent, 350_000, 0, null),
            BillStatus(phone, 60_000, 0, null),
            BillStatus(gym, 60_000, 0, null),
        )
        assertEquals(rent, PlanMath.suggest(unpaid, 350_000, memo = null, receiver = "นาย ก. ใจดี"))
        // The name wins over the amount, wherever it is.
        assertEquals(phone, PlanMath.suggest(unpaid, 350_000, memo = "ค่าโทรศัพท์ ธ.ค.", receiver = null))
        assertEquals(gym, PlanMath.suggest(unpaid, 350_000, memo = null, receiver = "ฟิตเนส สาขา 2"))
        // Two bills of 600: the amount alone can't tell which.
        assertNull(PlanMath.suggest(unpaid, 60_000, memo = null, receiver = null))
        assertNull(PlanMath.suggest(unpaid, 12_345, memo = null, receiver = "ร้านกาแฟ"))
        // A bill already paid isn't offered again.
        val rentPaid = unpaid.map { if (it.bill == rent) it.copy(paid = 350_000, paidOn = d(2026, 11, 27)) else it }
        assertNull(PlanMath.suggest(rentPaid, 350_000, memo = "ค่าเช่า", receiver = null))
    }

    /** Taken for savings by mistake, an expense would be missing from the expenses: only the memo says it is one. */
    @Test
    fun slipIsSavingsOnlyIfItsMemoSaysSo() {
        val fund = PotStatus(Pot(2, "กองทุน", 60_000), 60_000, emptyList())
        val pots = listOf(PotStatus(savings, 300_000, emptyList()), fund)
        assertEquals(savings, PlanMath.suggest(pots, 250_000, memo = "โอนเงินเก็บ ธ.ค.", receiver = null))
        assertEquals(fund.pot, PlanMath.suggest(pots, 60_000, memo = "กองทุน", receiver = null))
        assertNull(PlanMath.suggest(pots, 60_000, memo = null, receiver = "กองทุนหมู่บ้าน"))
        assertNull(PlanMath.suggest(pots, 300_000, memo = null, receiver = null))
        // A bill of the same amount could be meant just as well.
        val phone = BillStatus(Bill(2, "ค่าโทรศัพท์", 60_000), 60_000, 0, null)
        assertNull(PlanMath.suggest(pots + phone, 60_000, memo = null, receiver = null))
        assertEquals(phone.bill, PlanMath.suggest(listOf(pots[0], phone), 60_000, memo = null, receiver = null))
        // Nothing is waiting for more.
        val full = fund.copy(deposits = listOf(Deposit(1, 2, 60_000, at(plan.start))))
        assertNull(PlanMath.suggest(listOf(full), 60_000, memo = "กองทุน", receiver = null))
    }

    /** Whichever pots money goes into and when, the plan holds back what it planned for each, and what goes beyond that. */
    @Test
    fun savingsAreHeldBackPerPot() {
        val fund = Pot(2, "กองทุน", 100_000)
        val pots = listOf(savings to 300_000L, fund to 100_000L)
        val p = plan.copy(target = 400_000)
        val available = 1_500_000L - 400_000 - 100_000
        fun left(vararg deposits: Deposit) =
            PlanMath.status(p, emptyList(), emptyList(), emptyList(), d(2026, 12, 1), pots, deposits.toList()).today!!.left
        assertEquals(available, left())
        assertEquals(available, left(Deposit(1, 1, 300_000, at(d(2026, 11, 26)))))
        assertEquals("too much in one doesn't fill the other", available - 100_000, left(Deposit(1, 1, 400_000, at(d(2026, 11, 26)))))
        assertEquals("a pot of another plan", available - 5_000, left(Deposit(1, 3, 5_000, at(d(2026, 11, 26)))))
        assertEquals("later than today", available, left(Deposit(1, 1, 400_000, at(d(2026, 12, 2)))))
        assertEquals("before the period", available, left(Deposit(1, 1, 400_000, at(d(2026, 11, 24)))))
        // In parts, whatever the order they are in.
        val parts = arrayOf(Deposit(3, 1, 50_000, at(d(2026, 11, 30))), Deposit(1, 1, 200_000, at(d(2026, 11, 26))), Deposit(2, 1, 80_000, at(d(2026, 11, 28))))
        assertEquals(available - 30_000, left(*parts))
        val s = PlanMath.status(p, emptyList(), emptyList(), emptyList(), d(2026, 12, 1), pots, parts.toList())
        assertEquals(listOf(200_000L, 80_000L, 50_000L), s.pots[0].deposits.map { it.amount })
        assertEquals(listOf(0L, 100_000L), s.pots.map { it.due })
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 30_000L, 30_000L), s.days.map { it.savedExtra })
    }

    @Test
    fun suggestedTargetLeavesTheUsualDailySpending() {
        // 15,000 − 3,500 bills − 1,000 reserve − 250 × 30 days = 3,000
        assertEquals(300_000L, PlanMath.targetFor(25_000, plan, bills = 350_000, income = 0))
        // Rounded down to whole hundreds of baht.
        assertEquals(290_000L, PlanMath.targetFor(25_030, plan, bills = 350_000, income = 0))
        // Less than 100 baht to spare still allows no target at all.
        assertEquals(0L, PlanMath.targetFor(34_830, plan, bills = 350_000, income = 0))
        // Not even with no target: nothing to suggest.
        assertNull(PlanMath.targetFor(100_000, plan, bills = 350_000, income = 0))
    }
}

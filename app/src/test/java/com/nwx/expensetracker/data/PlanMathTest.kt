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
    fun slipSuggestsTheUnpaidBillItPays() {
        val phone = Bill(2, "ค่าโทรศัพท์", 60_000)
        val gym = Bill(3, "ฟิตเนส", 60_000)
        val unpaid = listOf(
            BillStatus(rent, 350_000, 0, null),
            BillStatus(phone, 60_000, 0, null),
            BillStatus(gym, 60_000, 0, null),
        )
        assertEquals(rent, PlanMath.suggestBill(unpaid, 350_000, listOf("นาย ก. ใจดี")))
        // The name wins over the amount.
        assertEquals(phone, PlanMath.suggestBill(unpaid, 350_000, listOf("ค่าโทรศัพท์ ธ.ค.")))
        // Two bills of 600: the amount alone can't tell which.
        assertNull(PlanMath.suggestBill(unpaid, 60_000, emptyList()))
        assertNull(PlanMath.suggestBill(unpaid, 12_345, listOf("ร้านกาแฟ")))
        // A bill already paid isn't offered again.
        val rentPaid = unpaid.map { if (it.bill == rent) it.copy(paid = 350_000, paidOn = d(2026, 11, 27)) else it }
        assertNull(PlanMath.suggestBill(rentPaid, 350_000, listOf("ค่าเช่า")))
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

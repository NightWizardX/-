package com.nwx.expensetracker.ui

import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.buildDashboard
import com.nwx.expensetracker.data.toMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** What is said about spending beside the period before: only what is known, and like with like. */
class SummaryCardTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun compared(period: Period, spent: Long, before: Long): String? {
        val expenses = if (spent == 0L) emptyList() else listOf(Expense(1, spent * 100, 1, "", period.start.atTime(12, 0).toMillis()))
        return comparison(buildDashboard(period, expenses, before * 100, emptyMap(), 0, today), today)
    }

    private fun compared(type: PeriodType, spent: Long, before: Long, day: LocalDate = today) = compared(Period.of(type, day), spent, before)

    @Test
    fun aPeriodThatGoesOnIsComparedWithTheSamePartOfTheOneBefore() {
        assertEquals("▼ น้อยกว่าช่วงเดียวกันของเดือนก่อน 22%", compared(PeriodType.MONTH, 780, 1_000))
        assertEquals("▲ มากกว่าช่วงเดียวกันของสัปดาห์ก่อน 50%", compared(PeriodType.WEEK, 1_500, 1_000))
        assertEquals("เท่ากับช่วงเดียวกันของปีก่อน", compared(PeriodType.YEAR, 1_000, 1_000))
        assertEquals("ใกล้เคียงกับช่วงเดียวกันของเดือนก่อน", compared(PeriodType.MONTH, 999, 1_000))
        assertEquals("▲ มากกว่าช่วงเดียวกันของเดือนก่อน ฿3,400", compared(PeriodType.MONTH, 4_400, 1_000))
        assertEquals("ช่วงเดียวกันของเดือนก่อนใช้ ฿1,000", compared(PeriodType.MONTH, 0, 1_000))
        val fromMonday = Period(PeriodType.RANGE, LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 27))
        assertEquals("▼ น้อยกว่า 2 วันแรกของช่วงก่อนหน้า 10%", compared(fromMonday, 900, 1_000))
    }

    @Test
    fun aPeriodThatIsOverIsComparedWithAllOfTheOneBefore() {
        val november = LocalDate.of(2026, 11, 10)
        assertEquals("▲ มากกว่าเดือนก่อนหน้า 25%", compared(PeriodType.MONTH, 1_250, 1_000, november))
        assertEquals("▼ น้อยกว่าวันก่อนหน้า 50%", compared(PeriodType.DAY, 50, 100, november))
        assertEquals("▲ มากกว่าช่วงก่อนหน้า 1%", compared(PeriodType.RANGE, 1_010, 1_000)) // the 30 days up to today
    }

    @Test
    fun todayIsNotJudgedBeforeItIsOver() {
        assertEquals("เมื่อวานใช้ ฿450", compared(PeriodType.DAY, 20, 450))
    }

    @Test
    fun nothingIsSaidWhereThereIsNothingToCompare() {
        assertNull(compared(PeriodType.MONTH, 1_000, 0))
        assertNull(compared(PeriodType.DAY, 1_000, 0))
        assertNull(compared(PeriodType.MONTH, 1_000, 0, LocalDate.of(2027, 1, 5)))
    }
}

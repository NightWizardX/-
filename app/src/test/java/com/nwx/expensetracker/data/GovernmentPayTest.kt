package com.nwx.expensetracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class GovernmentPayTest {
    private fun d(y: Int, m: Int, day: Int): LocalDate = LocalDate.of(y, m, day)

    @Test
    fun salaryDaysMatchThePublishedSchedule() {
        // The Comptroller General's Department's pay days for one-round salaries in 2026 (B.E. 2569)
        // and January 2027. July: 28th–30th are holidays, so pay comes on the 23rd.
        val published = listOf(
            d(2026, 1, 27), d(2026, 2, 24), d(2026, 3, 26), d(2026, 4, 27), d(2026, 5, 26), d(2026, 6, 25),
            d(2026, 7, 23), d(2026, 8, 26), d(2026, 9, 25), d(2026, 10, 27), d(2026, 11, 25), d(2026, 12, 25),
            d(2027, 1, 26),
        )
        for (day in published) assertEquals(day, GovernmentPay.salaryDay(YearMonth.from(day)))
    }

    @Test
    fun nextSalaryDay() {
        assertEquals(d(2026, 12, 25), GovernmentPay.nextSalaryDay(d(2026, 12, 9)))
        assertEquals(d(2026, 12, 25), GovernmentPay.nextSalaryDay(d(2026, 12, 24)))
        assertEquals(d(2027, 1, 26), GovernmentPay.nextSalaryDay(d(2026, 12, 25)))
        assertEquals(d(2027, 1, 26), GovernmentPay.nextSalaryDay(d(2026, 12, 31)))
    }

    @Test
    fun salaryDayIsAWorkingDayLateInTheMonthEveryYear() {
        var month = YearMonth.of(2020, 1)
        while (month.year <= 2157) {
            val day = GovernmentPay.salaryDay(month)
            assertEquals("$month", month, YearMonth.from(day))
            assertTrue("$month: $day", ThaiHolidays.isWorkingDay(day) && day.dayOfMonth >= 18)
            month = month.plusMonths(1)
        }
    }

    @Test
    fun substituteDaysAsAnnounced() {
        // 2027 (B.E. 2570): Makha Bucha on Sunday 21 Feb; Asalha Bucha on Sunday 18 Jul with Khao Phansa
        // on the Monday, so Tuesday is the substitute day; Chulalongkorn Day on a Saturday; Father's Day
        // on a Sunday.
        for (day in listOf(d(2027, 2, 22), d(2027, 7, 19), d(2027, 7, 20), d(2027, 10, 25), d(2027, 12, 6))) {
            assertFalse("$day", ThaiHolidays.isWorkingDay(day))
        }
        assertTrue(ThaiHolidays.isWorkingDay(d(2027, 7, 21)))
        // 2026: Visakha Bucha on Sunday 31 May, Father's Day on Saturday 5 Dec.
        assertFalse(ThaiHolidays.isWorkingDay(d(2026, 6, 1)))
        assertFalse(ThaiHolidays.isWorkingDay(d(2026, 12, 7)))
        // 2024: Asalha Bucha on Saturday and Khao Phansa on Sunday share Monday as their substitute day.
        assertFalse(ThaiHolidays.isWorkingDay(d(2024, 7, 22)))
        assertTrue(ThaiHolidays.isWorkingDay(d(2024, 7, 23)))
        // Songkran on Saturday to Monday 2024: one substitute day, the Tuesday.
        assertFalse(ThaiHolidays.isWorkingDay(d(2024, 4, 16)))
        assertTrue(ThaiHolidays.isWorkingDay(d(2024, 4, 17)))
        // New Year's Eve on a Sunday: Monday is New Year's Day, so its substitute is Tuesday 2 Jan.
        assertFalse(ThaiHolidays.isWorkingDay(d(2029, 1, 2)))
        assertTrue(ThaiHolidays.isWorkingDay(d(2029, 1, 3)))
    }

    @Test
    fun holyDaysAsAnnounced2020To2027() {
        val announced = mapOf(
            2020 to listOf(d(2020, 2, 8), d(2020, 5, 6), d(2020, 7, 5)),
            2021 to listOf(d(2021, 2, 26), d(2021, 5, 26), d(2021, 7, 24)),
            2022 to listOf(d(2022, 2, 16), d(2022, 5, 15), d(2022, 7, 13)),
            2023 to listOf(d(2023, 3, 6), d(2023, 6, 3), d(2023, 8, 1)),
            2024 to listOf(d(2024, 2, 24), d(2024, 5, 22), d(2024, 7, 20)),
            2025 to listOf(d(2025, 2, 12), d(2025, 5, 11), d(2025, 7, 10)),
            2026 to listOf(d(2026, 3, 3), d(2026, 5, 31), d(2026, 7, 29)),
            2027 to listOf(d(2027, 2, 21), d(2027, 5, 20), d(2027, 7, 18)),
        )
        for ((year, days) in announced) {
            val h = ThaiLunar.holyDays(year)!!
            assertEquals("$year", days, listOf(h.makha, h.visakha, h.asalha))
            assertEquals(h.asalha.plusDays(1), h.khaoPhansa)
        }
    }

    @Test
    fun holyDaysOfLaterYearsFollowTheLunarCalendar() {
        // Worked out separately from the B.E. 2300–2700 year types. A wrong year type moves every later
        // year, so a mistake in the lists shows here.
        val expected = mapOf(
            2028 to listOf(d(2028, 2, 10), d(2028, 5, 8), d(2028, 7, 6)),
            2029 to listOf(d(2029, 2, 27), d(2029, 5, 27), d(2029, 7, 25)),
            2030 to listOf(d(2030, 2, 17), d(2030, 5, 16), d(2030, 7, 14)),
            2040 to listOf(d(2040, 2, 26), d(2040, 5, 25), d(2040, 7, 23)),
            2050 to listOf(d(2050, 3, 7), d(2050, 6, 4), d(2050, 8, 2)),
            2060 to listOf(d(2060, 2, 17), d(2060, 5, 15), d(2060, 7, 13)),
            2070 to listOf(d(2070, 2, 25), d(2070, 5, 24), d(2070, 7, 22)),
            2080 to listOf(d(2080, 3, 5), d(2080, 6, 2), d(2080, 7, 31)),
            2090 to listOf(d(2090, 2, 14), d(2090, 5, 13), d(2090, 7, 11)),
            2100 to listOf(d(2100, 2, 24), d(2100, 5, 23), d(2100, 7, 21)),
            2110 to listOf(d(2110, 2, 4), d(2110, 5, 3), d(2110, 7, 1)),
            2120 to listOf(d(2120, 2, 14), d(2120, 5, 12), d(2120, 7, 10)),
            2130 to listOf(d(2130, 2, 22), d(2130, 5, 22), d(2130, 7, 20)),
            2140 to listOf(d(2140, 2, 3), d(2140, 5, 1), d(2140, 6, 29)),
            2150 to listOf(d(2150, 2, 12), d(2150, 5, 11), d(2150, 7, 9)),
            2157 to listOf(d(2157, 2, 23), d(2157, 5, 23), d(2157, 7, 21)),
        )
        for ((year, days) in expected) {
            val h = ThaiLunar.holyDays(year)!!
            assertEquals("$year", days, listOf(h.makha, h.visakha, h.asalha))
        }
        assertNull(ThaiLunar.holyDays(2019))
        assertNull(ThaiLunar.holyDays(2158))
    }
}

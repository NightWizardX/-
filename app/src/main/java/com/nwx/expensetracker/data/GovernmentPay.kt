package com.nwx.expensetracker.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.ConcurrentHashMap

/**
 * Pay day of Thai civil servants paid once a month (รับเงินเดือนรอบเดียว): three working days before
 * the month's last working day, the Comptroller General's Department's rule. The Department may announce
 * another day; the plan screen lets the user end a period on another day for that.
 */
object GovernmentPay {
    fun salaryDay(month: YearMonth): LocalDate {
        var day = month.atEndOfMonth()
        while (!ThaiHolidays.isWorkingDay(day)) day = day.minusDays(1)
        repeat(3) { day = ThaiHolidays.previousWorkingDay(day) }
        return day
    }

    /** The first pay day after [date]. */
    fun nextSalaryDay(date: LocalDate): LocalDate {
        val month = YearMonth.from(date)
        val payday = salaryDay(month)
        return if (payday.isAfter(date)) payday else salaryDay(month.plusMonths(1))
    }
}

/**
 * Days off of Thai government offices (วันหยุดราชการ): the yearly holidays and a substitute day
 * (วันหยุดชดเชย) for one on a weekend. Not known in advance, so left out: days off the Cabinet adds
 * for one year, and the Royal Ploughing Ceremony (always mid-May, so never near a pay day).
 */
internal object ThaiHolidays {
    /** Month and day of the holidays on a fixed date, as since 2020. */
    private val FIXED = listOf(
        1 to 1, // วันขึ้นปีใหม่
        4 to 6, // วันจักรี
        5 to 4, // วันฉัตรมงคล
        6 to 3, // วันเฉลิมพระชนมพรรษาพระราชินี
        7 to 28, // วันเฉลิมพระชนมพรรษา ร.10
        8 to 12, // วันแม่แห่งชาติ
        10 to 13, // วันนวมินทรมหาราช
        10 to 23, // วันปิยมหาราช
        12 to 5, // วันพ่อแห่งชาติ
        12 to 10, // วันรัฐธรรมนูญ
        12 to 31, // วันสิ้นปี
    )

    private val cache = ConcurrentHashMap<Int, Set<LocalDate>>()

    /** The holidays and substitute days in [year]. */
    fun of(year: Int): Set<LocalDate> = cache.getOrPut(year) { compute(year) }

    fun isWorkingDay(date: LocalDate): Boolean = !date.isWeekend() && date !in of(date.year)

    fun previousWorkingDay(date: LocalDate): LocalDate {
        var day = date.minusDays(1)
        while (!isWorkingDay(day)) day = day.minusDays(1)
        return day
    }

    private fun compute(year: Int): Set<LocalDate> {
        // Each holiday, and whether it gets a substitute day when it falls on a weekend.
        val holidays = HashMap<LocalDate, Boolean>()
        fun add(date: LocalDate, substitute: Boolean = true) {
            holidays[date] = substitute || holidays[date] == true
        }
        add(LocalDate.of(year - 1, 12, 31)) // its substitute day falls in this January
        FIXED.forEach { (month, day) -> add(LocalDate.of(year, month, day)) }
        val songkran = (13..15).map { LocalDate.of(year, 4, it) }
        songkran.forEach { add(it, substitute = false) }
        ThaiLunar.holyDays(year)?.let {
            add(it.makha)
            add(it.visakha)
            add(it.asalha)
            // Asalha Bucha and the next day share one substitute day: this one gets it only on a Saturday.
            add(it.khaoPhansa, substitute = it.khaoPhansa.dayOfWeek == DayOfWeek.SATURDAY)
        }
        val substituteAfter = holidays.filter { (date, substitute) -> substitute && date.isWeekend() }.keys.toMutableList()
        // Songkran gets one substitute day, after its last day, when any of its three days is on a weekend.
        if (songkran.any { it.isWeekend() }) substituteAfter += songkran.last()
        // In date order, each takes the next weekday that is not already a day off.
        val off = holidays.keys.toHashSet()
        for (date in substituteAfter.sorted()) {
            var day = date.plusDays(1)
            while (day.isWeekend() || day in off) day = day.plusDays(1)
            off += day
        }
        return off.filterTo(HashSet()) { it.year == year }
    }

    private fun LocalDate.isWeekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
}

/**
 * The Buddhist holy days that are holidays, by the Thai lunar calendar. Its year starts around December,
 * with months of 29 and 30 days in turn: 354 days. An อธิกวาร year gives month 7 a 30th day (355 days);
 * an อธิกมาส year has a second month 8 (384 days) and keeps Makha and Visakha Bucha a month later.
 *
 * The year types are those of the Thai lunar calendar for B.E. 2300–2700 as listed by the python-holidays
 * project (MIT licence). With them this gives the announced dates of every year from 2020 to 2027.
 */
internal object ThaiLunar {
    class HolyDays(val makha: LocalDate, val visakha: LocalDate, val asalha: LocalDate) {
        /** วันเข้าพรรษา. */
        val khaoPhansa: LocalDate get() = asalha.plusDays(1)
    }

    private const val FIRST_YEAR = 2020
    private const val LAST_YEAR = 2157

    /** First day of the lunar year whose Makha Bucha is in 2020. */
    private val START_2020 = LocalDate.of(2019, 11, 27)

    private val EXTRA_MONTH = setOf(
        2021, 2023, 2026, 2029, 2031, 2034, 2037, 2040, 2043, 2045, 2048, 2050, 2053, 2056, 2059, 2062,
        2064, 2066, 2069, 2072, 2074, 2077, 2080, 2082, 2085, 2088, 2091, 2094, 2096, 2099, 2101, 2104,
        2107, 2112, 2114, 2116, 2119, 2122, 2124, 2127, 2130, 2132, 2135, 2138, 2141, 2144, 2146, 2149,
        2151, 2154, 2157,
    )

    private val EXTRA_DAY = setOf(
        2020, 2025, 2032, 2035, 2041, 2046, 2052, 2055, 2058, 2067, 2071, 2076, 2083, 2086, 2092, 2097,
        2103, 2109, 2111, 2117, 2121, 2126, 2133, 2136, 2142, 2147, 2153,
    )

    /** First day of each lunar year, indexed from [FIRST_YEAR] by the year its holy days fall in. */
    private val starts: List<LocalDate> by lazy {
        val list = ArrayList<LocalDate>()
        var start = START_2020
        for (year in FIRST_YEAR..LAST_YEAR) {
            list += start
            start = start.plusDays(if (year in EXTRA_MONTH) 384 else if (year in EXTRA_DAY) 355 else 354)
        }
        list
    }

    /** Null outside 2020–2157. */
    fun holyDays(year: Int): HolyDays? {
        if (year !in FIRST_YEAR..LAST_YEAR) return null
        val start = starts[year - FIRST_YEAR]
        val extraMonth = year in EXTRA_MONTH
        // Days after the first day to the full moon (the 15th) of month 3, 6 and 8: 29 + 30 + 14 = 73,
        // + 29 + 30 + 29 = 161, + 30 + 29 = 220. A second month 8 moves them to month 4, 7 and 8.8.
        return HolyDays(
            makha = start.plusDays(if (extraMonth) 102 else 73),
            visakha = start.plusDays(if (extraMonth) 191 else 161),
            asalha = start.plusDays(if (extraMonth) 250 else if (year in EXTRA_DAY) 221 else 220),
        )
    }
}

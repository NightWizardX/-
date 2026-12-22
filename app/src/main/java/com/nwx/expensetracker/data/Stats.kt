package com.nwx.expensetracker.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs

/** [label] is kept short: five of them share one row on a small phone. */
enum class PeriodType(val label: String) {
    DAY("วัน"),
    WEEK("สัปดาห์"),
    MONTH("เดือน"),
    YEAR("ปี"),
    RANGE("เลือกเอง"),
}

/** What one bar of a chart stands for. */
enum class BarSpan(val label: String) {
    HOUR("ชั่วโมง"),
    DAY("วัน"),
    MONTH("เดือน"),
}

/** An inclusive date range [start]..[end]. */
data class Period(val type: PeriodType, val start: LocalDate, val end: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt() + 1

    fun startMillis(): Long = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun endMillisExclusive(): Long = end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    fun shift(n: Int): Period = when (type) {
        PeriodType.DAY -> of(type, start.plusDays(n.toLong()))
        PeriodType.WEEK -> of(type, start.plusWeeks(n.toLong()))
        PeriodType.MONTH -> of(type, start.plusMonths(n.toLong()))
        PeriodType.YEAR -> of(type, start.plusYears(n.toLong()))
        PeriodType.RANGE -> {
            val len = days.toLong() * n
            Period(type, start.plusDays(len), end.plusDays(len))
        }
    }

    /**
     * What spending in this period is compared with: the period before it. While this one is still going
     * on, only as much of that one as has gone by of this one, so 1–22 December with 1–22 November: a few
     * days would always look good beside a whole month. Null when this period hasn't begun.
     */
    fun toCompare(today: LocalDate): Period? {
        if (today < start) return null
        val before = shift(-1)
        if (today > end) return before
        val until = if (type == PeriodType.YEAR) today.minusYears(1) else before.start.plusDays(ChronoUnit.DAYS.between(start, today))
        return before.copy(end = minOf(until, before.end))
    }

    fun label(): String = when (type) {
        PeriodType.DAY -> ThaiDate.long(start)
        PeriodType.MONTH -> ThaiDate.monthYear(start)
        PeriodType.YEAR -> ThaiDate.year(start)
        PeriodType.WEEK, PeriodType.RANGE ->
            if (start == end) ThaiDate.short(start) else ThaiDate.range(start, end)
    }

    /** What the bars of this period's chart stand for: days for up to two months. */
    val barSpan: BarSpan
        get() = when {
            type == PeriodType.DAY -> BarSpan.HOUR
            days <= 62 -> BarSpan.DAY
            else -> BarSpan.MONTH
        }

    /** A date inside this period to use when switching to another period type. */
    fun anchor(today: LocalDate = LocalDate.now()): LocalDate = if (today in this) today else end

    companion object {
        fun of(type: PeriodType, anchor: LocalDate): Period = when (type) {
            PeriodType.DAY -> Period(type, anchor, anchor)
            PeriodType.WEEK -> {
                val s = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Period(type, s, s.plusDays(6))
            }
            PeriodType.MONTH -> {
                val s = anchor.withDayOfMonth(1)
                Period(type, s, s.plusMonths(1).minusDays(1))
            }
            PeriodType.YEAR -> {
                val s = anchor.withDayOfYear(1)
                Period(type, s, s.plusYears(1).minusDays(1))
            }
            PeriodType.RANGE -> Period(type, anchor.minusDays(29), anchor)
        }
    }
}

/** "HH:mm", shared by the UI and the CSV backup. */
val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

object Money {
    // DecimalFormat is costly to build and not thread-safe; format() runs every frame of a count-up.
    // Fixed symbols: "1,234.50" everywhere, matching what parse() accepts.
    private val SYMBOLS = DecimalFormatSymbols(Locale.US)
    private val BAHT = ThreadLocal.withInitial { DecimalFormat("#,##0", SYMBOLS).apply { roundingMode = RoundingMode.DOWN } }
    private val BAHT_AND_SATANG = ThreadLocal.withInitial { DecimalFormat("#,##0.00", SYMBOLS) }
    private val SHORT = ThreadLocal.withInitial { DecimalFormat("#.#", SYMBOLS) }

    /** Up to 12 digits of baht and 2 of satang, e.g. "1234", "12.5", ".75". No signs or exponents. */
    private val AMOUNT = Regex("""[0-9]{1,12}(\.[0-9]{0,2})?|\.[0-9]{1,2}""")

    /** [text] with the digits of any script, such as Thai ๐-๙, as 0-9. */
    fun plainDigits(text: String): String = buildString(text.length) {
        for (c in text) append(if (c.isDigit()) '0' + Character.digit(c, 10) else c)
    }

    /** "฿1,234", "฿4,790.50", "−฿52": with satang always as two digits, or without them when there are none. */
    fun format(satang: Long, showSatang: Boolean = satang % 100 != 0L): String {
        val number = (if (showSatang) BAHT_AND_SATANG else BAHT).get()!!.format(BigDecimal.valueOf(abs(satang), 2))
        return if (satang < 0) "−฿$number" else "฿$number"
    }

    /** Compact form for tight spaces, e.g. ฿1.2k */
    fun compact(satang: Long, showSatang: Boolean = satang % 100 != 0L): String {
        val baht = satang / 100.0
        return when {
            baht >= 1_000_000 -> "฿" + SHORT.get()!!.format(baht / 1_000_000) + "M"
            baht >= 10_000 -> "฿" + SHORT.get()!!.format(baht / 1_000) + "k"
            else -> format(satang, showSatang)
        }
    }

    /** For pre-filling an input field: 12.50, 100 */
    fun input(satang: Long): String =
        if (satang % 100 == 0L) (satang / 100).toString() else BigDecimal.valueOf(satang, 2).toPlainString()

    /**
     * Parses "1,234.50" into satang. Returns null if invalid or not positive.
     * The strict format check runs before BigDecimal so input like "1E999999999" from an
     * imported file can't make it allocate a gigantic number.
     */
    fun parse(text: String): Long? {
        val clean = plainDigits(text).replace(",", "").replace("฿", "").trim()
        if (!AMOUNT.matches(clean)) return null
        val v = BigDecimal(clean).movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        return if (v > 0) v else null
    }
}

object ThaiDate {
    private val MONTHS = arrayOf(
        "มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน",
        "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม",
    )
    private val MONTHS_SHORT = arrayOf(
        "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.",
        "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.",
    )
    private val DOW = arrayOf("จันทร์", "อังคาร", "พุธ", "พฤหัสบดี", "ศุกร์", "เสาร์", "อาทิตย์")
    private val DOW_SHORT = arrayOf("จ.", "อ.", "พ.", "พฤ.", "ศ.", "ส.", "อา.")

    private fun buddhistYear(d: LocalDate) = d.year + 543

    fun short(d: LocalDate) = "${dayMonth(d)} ${buddhistYear(d) % 100}"
    fun medium(d: LocalDate) = "${dayMonth(d)} ${buddhistYear(d)}"
    fun long(d: LocalDate) = "${DOW[d.dayOfWeek.value - 1]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]} ${buddhistYear(d)}"
    fun dayMonth(d: LocalDate) = "${d.dayOfMonth} ${MONTHS_SHORT[d.monthValue - 1]}"
    fun monthYear(d: LocalDate) = "${MONTHS[d.monthValue - 1]} ${buddhistYear(d)}"
    fun monthAbbrYear(d: LocalDate) = "${MONTHS_SHORT[d.monthValue - 1]} ${buddhistYear(d)}"
    fun monthShort(ym: YearMonth) = "${MONTHS_SHORT[ym.monthValue - 1]} ${(ym.year + 543) % 100}"
    fun monthAbbr(ym: YearMonth) = MONTHS_SHORT[ym.monthValue - 1]
    fun year(d: LocalDate) = "ปี ${buddhistYear(d)}"
    /** "25 พ.ย. – 24 ธ.ค. 69"; both years when they differ. A line may break between the two dates, but not within one. */
    fun range(start: LocalDate, end: LocalDate): String =
        "${(if (start.year == end.year) dayMonth(start) else short(start)).replace(' ', '\u00A0')} – ${short(end).replace(' ', '\u00A0')}"
    fun dowShort(d: LocalDate) = DOW_SHORT[d.dayOfWeek.value - 1]

    /** The day in as few words as say it: "วันนี้", "เมื่อวาน", "1 ธ.ค.", and in another year "1 ธ.ค. 68". */
    fun brief(d: LocalDate, today: LocalDate): String = when {
        d == today -> "วันนี้"
        d == today.minusDays(1) -> "เมื่อวาน"
        d.year == today.year -> dayMonth(d)
        else -> short(d)
    }

    /** Header for a day in the transaction list. */
    fun relative(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "วันนี้ · ${dayMonth(d)}"
        today.minusDays(1) -> "เมื่อวาน · ${dayMonth(d)}"
        else -> long(d)
    }
}

fun Long.toLocalDateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Midnight at the start of this day, in the device's time zone. */
fun LocalDate.startMillis(): Long = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Material date pickers work with UTC midnight millis. */
fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.utcToLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

data class Bar(val label: String, val value: Long, val detail: String, val showLabel: Boolean)

data class CategoryTotal(val category: Category, val total: Long, val count: Int)

data class DashboardData(
    val period: Period,
    val expenses: List<Expense>,
    val total: Long,
    /** Spent up to today, which is what [prevTotal] compares with. More is recorded for days to come if it isn't [total]. */
    val totalSoFar: Long,
    /** Spent in the period this one is compared with: see [Period.toCompare]. */
    val prevTotal: Long,
    val avgPerDay: Long,
    val avgPerMonth: Long,
    val byCategory: List<CategoryTotal>,
    val bars: List<Bar>,
    /** What a bar is on average. In a period still in progress, over the time gone by, like [avgPerDay] and [avgPerMonth]. */
    val avgPerBar: Long,
    val categories: Map<Long, Category>,
    val monthlyBudget: Long,
    /** Budget for the period shown: the monthly budget for a month, 12x it for a year, 0 otherwise. */
    val periodBudget: Long,
)

private val UNKNOWN_CATEGORY = Category(id = -1, name = "ไม่ระบุหมวด", emoji = "❓", color = 0xFF9E9E9E.toInt(), hidden = true)

/** Keeps the real id for a missing category so filtering by it still matches its expenses. */
fun categoryOf(id: Long, categories: Map<Long, Category>): Category = categories[id] ?: UNKNOWN_CATEGORY.copy(id = id)

fun buildDashboard(
    period: Period,
    expenses: List<Expense>,
    prevTotal: Long,
    categories: Map<Long, Category>,
    monthlyBudget: Long,
    today: LocalDate = LocalDate.now(),
): DashboardData {
    val total = expenses.sumOf { it.amount }
    val tomorrow = today.plusDays(1).startMillis()
    // For a period still in progress, average over the days elapsed so far.
    val elapsedDays = when {
        today in period -> ChronoUnit.DAYS.between(period.start, today).toInt() + 1
        else -> period.days
    }
    val firstMonth = YearMonth.from(period.start)
    val elapsedMonths = ChronoUnit.MONTHS.between(
        firstMonth,
        YearMonth.from(if (today in period) today else period.end),
    ).toInt() + 1
    val byCategory = expenses.groupBy { it.categoryId }
        .map { (id, list) -> CategoryTotal(categoryOf(id, categories), list.sumOf { it.amount }, list.size) }
        .sortedByDescending { it.total }
    val avgPerDay = total / elapsedDays.coerceAtLeast(1)
    val avgPerMonth = total / elapsedMonths.coerceAtLeast(1)
    return DashboardData(
        period = period,
        expenses = expenses,
        total = total,
        totalSoFar = if (today in period) expenses.filter { it.time < tomorrow }.sumOf { it.amount } else total,
        prevTotal = prevTotal,
        avgPerDay = avgPerDay,
        avgPerMonth = avgPerMonth,
        byCategory = byCategory,
        bars = buildBars(period, expenses),
        avgPerBar = when (period.barSpan) {
            BarSpan.HOUR -> total / 24
            BarSpan.DAY -> avgPerDay
            BarSpan.MONTH -> avgPerMonth
        },
        categories = categories,
        monthlyBudget = monthlyBudget,
        periodBudget = when (period.type) {
            PeriodType.MONTH -> monthlyBudget
            PeriodType.YEAR -> monthlyBudget * 12
            else -> 0L
        },
    )
}

fun buildBars(period: Period, expenses: List<Expense>): List<Bar> {
    val times = expenses.map { it.time.toLocalDateTime() to it.amount }
    return when (period.barSpan) {
        BarSpan.HOUR -> {
            val sums = LongArray(24)
            times.forEach { (t, a) -> sums[t.hour] += a }
            (0 until 24).map { h ->
                Bar(
                    label = String.format(Locale.ROOT, "%02d", h),
                    value = sums[h],
                    detail = String.format(Locale.ROOT, "%02d:00–%02d:59", h, h),
                    showLabel = h % 6 == 0,
                )
            }
        }
        BarSpan.DAY -> {
            val byDay = times.groupBy({ it.first.toLocalDate() }, { it.second }).mapValues { it.value.sum() }
            val step = if (period.type == PeriodType.WEEK || period.days <= 10) 1 else (period.days + 6) / 7
            (0 until period.days).map { i ->
                val d = period.start.plusDays(i.toLong())
                Bar(
                    label = if (period.type == PeriodType.WEEK) ThaiDate.dowShort(d) else d.dayOfMonth.toString(),
                    value = byDay[d] ?: 0L,
                    detail = ThaiDate.long(d),
                    showLabel = i % step == 0,
                )
            }
        }
        BarSpan.MONTH -> {
            val byMonth = times.groupBy({ YearMonth.from(it.first) }, { it.second }).mapValues { it.value.sum() }
            val first = YearMonth.from(period.start)
            val last = YearMonth.from(period.end)
            val count = ChronoUnit.MONTHS.between(first, last).toInt() + 1
            // A year shows every month (the chart skips labels that would overlap); longer ranges thin out.
            val step = if (period.type == PeriodType.YEAR) 1 else (count + 5) / 6
            (0 until count).map { i ->
                val ym = first.plusMonths(i.toLong())
                Bar(
                    label = if (first.year == last.year) ThaiDate.monthAbbr(ym) else ThaiDate.monthShort(ym),
                    value = byMonth[ym] ?: 0L,
                    detail = ThaiDate.monthYear(ym.atDay(1)),
                    showLabel = i % step == 0,
                )
            }
        }
    }
}

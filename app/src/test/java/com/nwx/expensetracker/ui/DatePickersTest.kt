package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.R as MaterialR
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.ThaiDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** The pickers speak Thai, take nothing that isn't allowed, and fit the phone's screen and text size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // measures text as a phone does
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class DatePickersTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** A Sunday, in the month with the longest name. */
    private val day = LocalDate.of(2026, 11, 22)

    private fun show(content: @Composable () -> Unit) = rule.setContent { AppTheme(content) }

    private fun button(description: Int) = rule.onNodeWithContentDescription(rule.activity.getString(description))

    private val ok get() = rule.onNodeWithText("ตกลง")

    @Test
    fun aDayIsShownWithItsBuddhistYearAndPicked() {
        var picked: LocalDate? = null
        show { DayDialog(day, onDismiss = {}, onPicked = { picked = it }) }
        rule.onNodeWithText("22 พ.ย. 2569").assertIsDisplayed()
        rule.onNodeWithText("พฤศจิกายน 2569 (ค.ศ. 2026)").assertIsDisplayed()

        rule.onNodeWithText("อังคาร 24 พฤศจิกายน 2569").performClick()
        rule.onNodeWithText("24 พ.ย. 2569").assertIsDisplayed()
        ok.performClick()
        assertEquals(LocalDate.of(2026, 11, 24), picked)
    }

    @Test
    fun onlyTheDaysAllowedCanBePicked() {
        show { DayDialog(day, onDismiss = {}, onPicked = {}, from = day.minusDays(1), to = day.plusDays(1)) }
        fun cell(n: Int) = rule.onNodeWithText(ThaiDate.long(day.withDayOfMonth(n)))
        cell(20).assertIsNotEnabled()
        cell(21).assertIsEnabled()
        cell(23).assertIsEnabled()
        cell(24).assertIsNotEnabled()
    }

    @Test
    fun aRangeIsPickedAndMayBeASingleDay() {
        val picked = mutableListOf<Pair<Int, Int>>()
        show { DayRangeDialog(day.minusDays(10), day, onDismiss = {}, onPicked = { a, b -> picked += a.dayOfMonth to b.dayOfMonth }) }
        rule.onNodeWithText("จันทร์ 2 พฤศจิกายน 2569").performClick()
        ok.performClick()
        rule.onNodeWithText("พฤหัสบดี 5 พฤศจิกายน 2569").performClick()
        ok.performClick()
        assertEquals(listOf(2 to 2, 2 to 5), picked)
    }

    @Test
    fun aMonthIsPickedWithOneTapEvenFromAnotherYear() {
        val picked = mutableListOf<YearMonth>()
        show { MonthDialog(YearMonth.of(2026, 11), thisMonth = YearMonth.of(2026, 12), onDismiss = {}, onPicked = { picked += it }) }
        rule.onNodeWithText("ปี 2569").assertIsDisplayed()
        rule.onNodeWithContentDescription("พฤศจิกายน 2569").assertIsSelected()
        rule.onNodeWithContentDescription("ธันวาคม 2569").assertIsNotSelected().performClick()

        rule.onNodeWithContentDescription("ก่อนหน้า").performClick()
        rule.onNodeWithText("ปี 2568").assertIsDisplayed()
        rule.onNodeWithContentDescription("พฤศจิกายน 2568").assertIsNotSelected()
        rule.onNodeWithContentDescription("มกราคม 2568").performClick()
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2025, 1)), picked)
    }

    @Test
    fun aYearIsPickedWithOneTapEvenFromAnotherPage() {
        val picked = mutableListOf<Int>()
        show { YearDialog(2026, thisYear = 2026, onDismiss = {}, onPicked = { picked += it }) }
        rule.onNodeWithText("2559–2570").assertIsDisplayed()
        rule.onNodeWithContentDescription("ปี 2569").assertIsSelected()
        rule.onNodeWithContentDescription("ปี 2568").performClick()

        rule.onNodeWithContentDescription("ก่อนหน้า").performClick()
        rule.onNodeWithText("2547–2558").assertIsDisplayed()
        rule.onNodeWithContentDescription("ปี 2558").performClick()
        assertEquals(listOf(2025, 2015), picked)
    }

    @Test
    fun theYearsBeginOnThePageOfTheOneShown() {
        show { YearDialog(2015, thisYear = 2026, onDismiss = {}, onPicked = {}) }
        rule.onNodeWithText("2547–2558").assertIsDisplayed()
        rule.onNodeWithContentDescription("ปี 2558").assertIsSelected()
    }

    /** All twelve on the screen, each with its whole name and large enough to hit. */
    private fun assertMonthsFit() {
        show { MonthDialog(YearMonth.of(2026, 11), thisMonth = YearMonth.of(2026, 12), onDismiss = {}, onPicked = {}) }
        for (month in 1..12) {
            val name = ThaiDate.monthYear(LocalDate.of(2026, month, 1))
            rule.onNodeWithContentDescription(name).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            rule.assertOnOneLine(ThaiDate.monthAbbr(YearMonth.of(2026, month)))
        }
        rule.onNodeWithText("ยกเลิก").assertIsDisplayed()
    }

    @Test
    fun allMonthsFit() = assertMonthsFit()

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun allMonthsFitWithTheLargestTextOnASmallPhone() = assertMonthsFit()

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi", fontScale = 1.3f)
    fun allMonthsFitOnAPhoneOnItsSide() = assertMonthsFit()

    /** With a longer text for the month, the arrow to the next one would have no room left. */
    private fun assertMonthsCanBeChanged() {
        show { DayDialog(day, onDismiss = {}, onPicked = {}) }
        button(MaterialR.string.m3c_date_picker_switch_to_previous_month).assertWidthIsAtLeast(40.dp)
        button(MaterialR.string.m3c_date_picker_switch_to_next_month).assertWidthIsAtLeast(40.dp).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("อังคาร 1 ธันวาคม 2569").assertIsDisplayed()
    }

    @Test
    fun monthsCanBeChanged() = assertMonthsCanBeChanged()

    @Test
    @Config(fontScale = 1.15f)
    fun monthsCanBeChangedWithSlightlyLargerText() = assertMonthsCanBeChanged()

    @Test
    @Config(fontScale = 1.5f)
    fun monthsCanBeChangedWithLargeText() = assertMonthsCanBeChanged()

    @Test
    @Config(fontScale = 2f)
    fun monthsCanBeChangedWithTheLargestText() = assertMonthsCanBeChanged()

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun aNarrowScreenCutsNoDayOff() {
        show { DayDialog(day, onDismiss = {}, onPicked = {}) }
        for (n in 1..30) {
            val cell = rule.onNodeWithText(ThaiDate.long(day.withDayOfMonth(n))).fetchSemanticsNode()
            // The bounds are what is left of it on the screen, where all of the picker is drawn smaller.
            assertEquals("day $n", cell.size.width * 320f / 360f, cell.boundsInRoot.width, 1f)
        }
    }

    @Test
    fun aTypedTimeIsTakenOnlyWhenItIsOne() {
        var picked: LocalTime? = null
        show { TimeDialog(LocalTime.of(18, 40), onDismiss = {}, onPicked = { picked = it }) }
        button(MaterialR.string.m3c_time_picker_toggle_keyboard).performClick()
        val hour = button(MaterialR.string.m3c_time_picker_hour_text_field)
        hour.performTextReplacement("25")
        ok.assertIsNotEnabled()
        hour.performTextReplacement("7")
        ok.assertIsEnabled().performClick()
        assertEquals(LocalTime.of(7, 40), picked)
    }

    @Test
    @Config(qualifiers = "w640dp-h280dp-land-xhdpi")
    fun aTimeIsTypedWhereAClockHasNoRoom() {
        show { TimeDialog(LocalTime.of(18, 40), onDismiss = {}, onPicked = {}) }
        assertTrue(rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
        ok.assertIsDisplayed()
    }
}

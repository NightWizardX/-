package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.nwx.expensetracker.data.Bar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The chart is a picture; someone who can't see it goes through its bars with a screen reader. */
@RunWith(RobolectricTestRunner::class)
class BarChartTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var bars by mutableStateOf(listOf(Bar("1", 5_000, "วันแรก", true), Bar("2", 0, "วันที่สอง", true), Bar("3", 90_000, "วันที่สาม", true)))

    private val chart = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))

    private fun state() = chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    /** One step up (1) or down (-1), as long as Compose makes it when a screen reader asks for one: a 20th without steps. */
    private fun step(direction: Int) {
        val range = chart.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        val length = (range.range.endInclusive - range.range.start) / (if (range.steps > 0) range.steps + 1 else 20)
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(range.current + direction * length) }
        rule.waitForIdle()
    }

    @Test
    fun aScreenReaderGoesFromBarToBar() {
        rule.setContent { AppTheme { BarChart(bars, average = 31_666, per = "วัน") } }
        assertEquals("มากที่สุด วันที่สาม: ฿900", state())

        step(1)
        assertEquals("วันแรก: ฿50", state())
        rule.onNodeWithText("วันแรก: ฿50").assertIsDisplayed()
        step(1)
        assertEquals("วันที่สอง: ฿0", state())
        step(1)
        step(1) // stays at the last one
        assertEquals("วันที่สาม: ฿900", state())

        repeat(4) { step(-1) }
        assertEquals("มากที่สุด วันที่สาม: ฿900", state())
    }

    @Test
    fun aSingleBarCanBeReachedToo() {
        bars = bars.take(1)
        rule.setContent { AppTheme { BarChart(bars, limits = listOf(4_000)) } }
        step(1)
        assertEquals("วันแรก: ใช้ ฿50 · ลิมิต ฿40", state())
        step(-1)
        assertEquals("มากที่สุด วันแรก: ใช้ ฿50 · ลิมิต ฿40", state())
    }
}

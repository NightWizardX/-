package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.PeriodType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Nothing is broken over lines or cut off on a small phone with the largest text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // measures text as a phone does
@Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
class LayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun everyChoiceCanBeReadAndPicked() {
        var period by mutableStateOf(PeriodType.MONTH)
        rule.setContent { AppTheme { ChoiceButtons(PeriodType.entries, period, PeriodType::label, onSelect = { period = it }) } }
        for (type in PeriodType.entries) {
            rule.assertOnOneLine(type.label)
            rule.onNodeWithText(type.label).performClick().assertIsOn()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            assertEquals(type, period)
        }
        rule.onNodeWithText(PeriodType.MONTH.label).assertIsOff()
    }

    @Test
    fun aLongTitleFitsTheBar() {
        rule.setContent { AppTheme { AppScreen("ล็อกแอปและความปลอดภัย", onBack = {}, scrolled = { false }) {} } }
        rule.assertOnOneLine("ล็อกแอปและความปลอดภัย")
    }

    @Test
    fun theTitleBarDoesNotCoverWhatAKeyboardGoesBackUpTo() {
        rule.setContent {
            AppTheme {
                AppScreen("ตั้งค่า", onBack = {}, scrolled = { true }) { bars ->
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(contentPadding(bars))) {
                        repeat(40) { Text("บรรทัด $it", Modifier.focusable()) }
                    }
                }
            }
        }
        rule.onNodeWithText("บรรทัด 39").requestFocus()
        rule.onNodeWithText("บรรทัด 20").requestFocus()
        val barEnds = rule.onNodeWithContentDescription("กลับ").getUnclippedBoundsInRoot().bottom
        assertTrue(rule.onNodeWithText("บรรทัด 20").getUnclippedBoundsInRoot().top >= barEnds)
    }

    @Test
    fun anAmountStaysBesideTheWordsThatSayWhatItIs() {
        rule.setContent {
            AppTheme { FactsText("งบวันนี้ ฿494.27 · ใช้ไป ฿157", MaterialTheme.typography.bodyMedium, Color.Black, Modifier.width(240.dp)) }
        }
        assertEquals(2, rule.textLayout("งบวันนี้ ฿494.27\nใช้ไป ฿157").lineCount)
    }

    @Test
    fun linesBreakBetweenFactsWhereTheNextOneDoesNotFit() {
        val facts = "11 รายการ · เฉลี่ย ฿217 · ใช้ไป ฿4,790"
        assertEquals(facts, breakBetweenFacts(facts) { true })
        assertEquals("11 รายการ\nเฉลี่ย ฿217\nใช้ไป ฿4,790", breakBetweenFacts(facts) { false })
        assertEquals("11 รายการ · เฉลี่ย ฿217\nใช้ไป ฿4,790", breakBetweenFacts(facts) { it.length <= 24 })
        assertEquals("ใช้ไป ฿4,790", breakBetweenFacts("ใช้ไป ฿4,790") { false })
    }
}

/** That [text] is on the screen in one piece. Needs GraphicsMode.NATIVE, which measures it as a phone does. */
internal fun ComposeTestRule.assertOnOneLine(text: String) {
    val layout = textLayout(text)
    val paragraph = layout.multiParagraph
    assertEquals(text, 1, paragraph.lineCount)
    assertFalse("$text is cut off", paragraph.didExceedMaxLines)
    assertTrue("$text is too wide", paragraph.intrinsics.maxIntrinsicWidth <= layout.size.width + 1)
}

private fun ComposeTestRule.textLayout(text: String): TextLayoutResult {
    val layout = mutableListOf<TextLayoutResult>()
    runOnIdle {
        onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layout)
    }
    return layout.single()
}

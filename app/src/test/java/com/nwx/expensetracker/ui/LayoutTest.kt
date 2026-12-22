package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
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

    private fun assertOnOneLine(text: String) {
        val layout = mutableListOf<TextLayoutResult>()
        rule.runOnIdle {
            rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layout)
        }
        val paragraph = layout.single().multiParagraph
        assertEquals(text, 1, paragraph.lineCount)
        assertFalse("$text is cut off", paragraph.didExceedMaxLines)
        assertTrue("$text is too wide", paragraph.intrinsics.maxIntrinsicWidth <= layout.single().size.width + 1)
    }

    @Test
    fun everyChoiceCanBeReadAndPicked() {
        var period by mutableStateOf(PeriodType.MONTH)
        rule.setContent { AppTheme { ChoiceButtons(PeriodType.entries, period, PeriodType::label, onSelect = { period = it }) } }
        for (type in PeriodType.entries) {
            assertOnOneLine(type.label)
            rule.onNodeWithText(type.label).performClick().assertIsOn()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            assertEquals(type, period)
        }
        rule.onNodeWithText(PeriodType.MONTH.label).assertIsOff()
    }

    @Test
    fun aLongTitleFitsTheBar() {
        rule.setContent { AppTheme { AppScreen("ล็อกแอปและความปลอดภัย", onBack = {}, scrolled = { false }) {} } }
        assertOnOneLine("ล็อกแอปและความปลอดภัย")
    }
}

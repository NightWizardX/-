package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The app's own colors, which Android before 12 shows, against the contrast WCAG asks for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ContrastTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    private fun assertContrast(least: Float, what: String, a: Color, b: Color) =
        assertTrue("$what: ${contrast(a, b)}", contrast(a, b) >= least)

    private fun check() {
        lateinit var colors: ColorScheme
        rule.setContent { AppTheme { colors = MaterialTheme.colorScheme } }
        rule.waitForIdle()
        val text = colors.onPrimary
        for ((name, card) in mapOf("primary" to colors.primary, "tertiary" to colors.tertiary)) { // the ends of the cards' gradient
            assertContrast(4.5f, "text on $name", text.copy(alpha = 0.9f).compositeOver(card), card)
            assertContrast(4.5f, "a pill on $name", text, shadeUnder(text, 0.18f).compositeOver(card))
            for ((bar, color) in mapOf("red" to redBeside(text), "yellow" to yellowBeside(text))) assertContrast(3f, "$bar bar on $name", color, card)
        }
        for ((name, card) in mapOf("background" to colors.background, "a card" to colors.surfaceContainerLow, "a dialog" to colors.surfaceContainerHigh)) {
            assertContrast(4.5f, "text on $name", colors.onSurface, card)
            assertContrast(4.5f, "small text on $name", colors.onSurfaceVariant, card)
            assertContrast(4.5f, "headings on $name", colors.primary, card)
            assertContrast(4.5f, "errors on $name", colors.error, card)
        }
    }

    @Test
    fun light() = check()

    @Test
    @Config(qualifiers = "night")
    fun dark() = check()
}

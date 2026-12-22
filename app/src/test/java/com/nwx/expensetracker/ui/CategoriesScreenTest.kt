package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.nwx.expensetracker.data.CATEGORY_COLORS
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.testRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A small phone, where the form is taller than the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h480dp-xhdpi")
class CategoriesScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repo: Repository

    @Before
    fun setUp() {
        repo = testRepository(rule.activity)
        rule.setContent { AppTheme { CategoriesScreen(repo, onBack = {}) } }
        waitFor("อาหาร")
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = rule.waitUntil(5_000) { isShown(text) }

    @Test
    fun everythingAboutACategoryCanBeChanged() {
        val before = repo.categories().first { it.name == "อาหาร" }
        rule.onNodeWithText("อาหาร").performClick()
        rule.onNodeWithText("ชื่อหมวด").performTextReplacement("ของกิน")
        rule.onNodeWithContentDescription("สีเทา").performScrollTo().assertIsNotSelected().performClick().assertIsSelected()
        rule.onNode(hasText("ค่าใช้จ่ายคงที่") and isToggleable()).performScrollTo().assertIsOff().performClick()
        rule.onNode(hasText("แสดงตอนบันทึกรายจ่าย") and isToggleable()).performScrollTo().assertIsOn().performClick()
        rule.onNodeWithText("บันทึก").performClick()

        waitFor("ของกิน")
        assertTrue(isShown("ซ่อนอยู่ – ไม่แสดงตอนบันทึก · ค่าใช้จ่ายคงที่"))
        assertEquals(
            before.copy(name = "ของกิน", color = CATEGORY_COLORS.last(), fixed = true, hidden = true),
            repo.categories().first { it.id == before.id },
        )
    }

    @Test
    fun aNewCategoryNeedsAName() {
        rule.onNodeWithContentDescription("เพิ่มหมวดหมู่").performClick()
        assertFalse(isShown("ลบ"))
        rule.onNodeWithText("บันทึก").performClick() // does nothing yet
        rule.onNodeWithText("ชื่อหมวด").performTextReplacement("ต้นไม้")
        rule.onNodeWithText("บันทึก").performClick()
        rule.waitUntil(5_000) { repo.categories().any { it.name == "ต้นไม้" } }
    }
}

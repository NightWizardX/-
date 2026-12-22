package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.nwx.expensetracker.data.ExpenseDb
import com.nwx.expensetracker.data.Repository
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class EditExpenseScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ExpenseDb
    private lateinit var repo: Repository
    private var done = 0

    @Before
    fun setUp() {
        db = ExpenseDb(rule.activity, null, FrameworkSQLiteOpenHelperFactory())
        repo = Repository(rule.activity, db)
        val today = LocalDate.of(2026, 12, 21)
        rule.setContent {
            AppTheme { EditExpenseScreen(repo, expenseId = null, defaultDate = today, slipUri = null, today = today, onDone = { done++ }) }
        }
        // The categories have been read, and the one used last is chosen.
        rule.waitUntil(10_000) { rule.onAllNodesWithText("🍜 อาหาร").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForToast(text: String) = rule.waitUntil(10_000) {
        rule.waitForIdle()
        ShadowToast.getTextOfLatestToast() == text
    }

    @Test
    fun savesOnceHoweverOftenTheButtonIsTapped() {
        rule.onNodeWithText("จำนวนเงิน (บาท)", substring = true).performTextInput("๑๒๐.๕")
        rule.mainClock.autoAdvance = false // both taps land before the screen reacts
        rule.onNodeWithText("บันทึก").performClick().performClick()
        rule.mainClock.autoAdvance = true
        waitForToast("บันทึก ฿120.5 แล้ว")
        assertEquals(listOf(12_050L), repo.allExpenses().map { it.amount })
        assertEquals(1, done)
    }

    /** A full disk, say: the entry stays on the screen, ready to be saved again. */
    @Test
    fun aFailedSaveKeepsTheForm() {
        rule.onNodeWithText("จำนวนเงิน (บาท)", substring = true).performTextInput("99")
        db.close()
        rule.onNodeWithText("บันทึก").performClick()
        waitForToast(SAVE_FAILED)
        assertEquals(0, done)
        rule.onNodeWithText("99", substring = true).assertExists()
        rule.onNodeWithText("บันทึก").assertIsEnabled()
    }
}

package com.nwx.expensetracker.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.ExpenseDb
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.toMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

/** Deleting from the list: by swiping, or with the action a screen reader offers. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h760dp-xhdpi")
class DashboardScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: ExpenseDb
    private lateinit var repo: Repository
    private val today = LocalDate.of(2026, 12, 21)

    @Before
    fun setUp() {
        db = ExpenseDb(rule.activity, null, FrameworkSQLiteOpenHelperFactory())
        repo = Repository(rule.activity, db)
        repo.planCardDismissed = Repository.INVITE_DISMISSED
        for ((i, note) in listOf(COFFEE, "ค่ารถเมล์").withIndex()) {
            repo.saveExpense(Expense(amount = 4_500, categoryId = 1, note = note, time = today.atTime(9 + i, 0).toMillis()))
        }
        rule.setContent {
            AppTheme {
                DashboardScreen(
                    repo, Period.of(PeriodType.DAY, today), today, rememberLazyListState(),
                    onPeriodChange = {}, onAdd = {}, onSlip = {}, onEdit = {}, onSettings = {}, onPlan = {}, onNewPlan = {},
                )
            }
        }
        rule.waitUntil(5_000) { isShown("฿90") } // the total: the data is there; the list is further down
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(COFFEE))
        rule.waitForIdle()
    }

    private fun isShown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun notes() = repo.allExpenses().map { it.note }.sorted()

    private fun waitUntilDeleted() {
        rule.waitUntil(5_000) { rule.waitForIdle(); COFFEE !in notes() && !isShown(COFFEE) }
    }

    @Test
    fun aSwipedRowIsDeletedAndUndoBringsItBackForGood() {
        rule.onNodeWithText(COFFEE).performTouchInput { swipeLeft() }
        waitUntilDeleted()
        assertEquals(listOf("ค่ารถเมล์"), notes())

        rule.onNodeWithText("เลิกทำ").performClick()
        rule.waitUntil(5_000) { rule.waitForIdle(); isShown(COFFEE) }
        rule.mainClock.advanceTimeBy(2_000) // the row must not remember that it was swiped away
        rule.waitForIdle()
        assertEquals(listOf("กาแฟ", "ค่ารถเมล์"), notes())
        assertTrue(isShown(COFFEE))
    }

    @Test
    fun aRowThatCannotBeDeletedComesBack() {
        db.close()
        rule.onNodeWithText(COFFEE).performTouchInput { swipeLeft() }
        rule.waitUntil(5_000) { rule.waitForIdle(); ShadowToast.getTextOfLatestToast() == DELETE_FAILED }
        rule.waitForIdle()
        assertEquals(0f, rule.onNodeWithText(COFFEE).fetchSemanticsNode().boundsInRoot.left, 200f)
        assertTrue(isShown(COFFEE))
    }

    @Test
    fun aScreenReaderCanDeleteWithoutSwiping() {
        val actions = rule.onNodeWithText(COFFEE).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("ลบ"), actions.map { it.label })
        rule.runOnUiThread { actions.single().action() }
        waitUntilDeleted()
    }

    private companion object {
        const val COFFEE = "กาแฟ"
    }
}

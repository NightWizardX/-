package com.nwx.expensetracker.data

import android.content.Context
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private lateinit var context: Context
    private lateinit var repo: Repository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repo = testRepository(context)
    }

    private fun import(csv: String) = repo.importCsv(csv.byteInputStream())

    @Test
    fun importingSaysWhatBecameOfEveryRow() {
        val csv = """
            date,time,amount,category,emoji,note,budget
            2026-12-01,08:15,45,อาหาร,🍜,โจ๊ก,
            2026-12-01,08:15,45,อาหาร,🍜,โจ๊ก,
            2026-12-02,12:00,๖๐.๕๐,อาหาร,🍜,ข้าวแกง,
            1/12/2569,12:00,60,อาหาร,🍜,วันที่แบบ Excel,
            2026-12-03,12:00,ฟรี,อาหาร,🍜,ไม่มียอด,
            2026-12-04
        """.trimIndent()
        // Two bowls in the same minute are two expenses...
        assertEquals(CsvImport(added = 3, duplicates = 0, unreadable = 3), import(csv))
        assertEquals(listOf(6_050L, 4_500L, 4_500L), repo.allExpenses().map { it.amount })
        // ...but importing the same file again adds nothing.
        assertEquals(CsvImport(added = 0, duplicates = 3, unreadable = 3), import(csv))
        assertEquals(3, repo.allExpenses().size)
    }

    @Test
    fun aFileThatIsNoExportAddsNothing() {
        assertEquals(CsvImport(added = 0, duplicates = 0, unreadable = 2), import("ชื่อ;เบอร์โทร\nสมชาย;0812345678\n"))
        assertEquals(CsvImport(added = 0, duplicates = 0, unreadable = 0), import(""))
        assertTrue(repo.allExpenses().isEmpty())
    }

    @Test
    fun aFileTooLargeToBeAnExportIsRefused() {
        val endless = object : InputStream() {
            override fun read() = 'x'.code
            override fun read(b: ByteArray, off: Int, len: Int) = len.also { b.fill('x'.code.toByte(), off, off + len) }
        }
        assertThrows(TooLargeException::class.java) { repo.importCsv(endless) }
    }

    private fun spend(baht: Long, day: LocalDate, hour: Int = 12) =
        repo.saveExpense(Expense(amount = baht * 100, categoryId = 1, note = "", time = day.atTime(hour, 0).toMillis()))

    @Test
    fun theDashboardComparesTheSameDays() {
        val today = LocalDate.of(2026, 12, 22)
        spend(500, LocalDate.of(2026, 12, 22), hour = 20)
        spend(300, LocalDate.of(2026, 11, 22), hour = 23)
        spend(9_000, LocalDate.of(2026, 11, 23)) // the rent, on a day that December hasn't reached yet
        val december = Period.of(PeriodType.MONTH, today)
        assertEquals(30_000L, repo.dashboard(december, today).prevTotal)
        assertEquals(930_000L, repo.dashboard(december, LocalDate.of(2027, 1, 1)).prevTotal)
        // Next month hasn't begun, so there is nothing to compare: not "less than last month".
        assertEquals(0L, repo.dashboard(december.shift(1), today).prevTotal)
    }

    /** What was just saved shows at the top of the dashboard, also when it is for another day. */
    @Test
    fun theLatestExpensesAreTheOnesRecordedLast() {
        val today = LocalDate.of(2026, 12, 22)
        val first = spend(1, today)
        val second = spend(2, today.plusDays(6))
        val third = spend(3, today.minusDays(40))
        assertEquals(listOf(third, second), repo.latestExpenses(2).map { it.id })
        assertEquals(3, repo.expenseCount())

        // Deleted and brought back, it is where it was.
        val deleted = listOf(third, second).map { repo.expense(it)!! }
        deleted.forEach { repo.deleteExpense(it.id) }
        assertEquals(listOf(first), repo.latestExpenses(5).map { it.id })
        repo.restoreExpenses(deleted)
        assertEquals(listOf(third, second, first), repo.latestExpenses(5).map { it.id })
    }

    @Test
    fun movedToAnotherPhoneInACsvFileTheNewestIsStillTheLatest() {
        val today = LocalDate.of(2026, 12, 22)
        for ((baht, daysAgo) in listOf(1L to 2L, 2L to 1L, 3L to 0L)) spend(baht, today.minusDays(daysAgo))
        val file = ByteArrayOutputStream().also(repo::exportCsv)
        val other = testRepository(context)
        other.importCsv(file.toByteArray().inputStream())
        assertEquals(listOf(300L, 200L), other.latestExpenses(2).map { it.amount })
    }

    @Test
    fun undoBringsBackAllOrNothing() {
        val today = LocalDate.of(2026, 12, 22)
        val kept = repo.expense(spend(1, today))!!
        val deleted = repo.expense(spend(2, today))!!
        repo.deleteExpense(deleted.id)
        // One of the two is still there, so it can't be put back.
        assertThrows(Exception::class.java) { repo.restoreExpenses(listOf(deleted, kept)) }
        assertEquals(listOf(kept), repo.allExpenses())
        repo.restoreExpenses(listOf(deleted))
        assertEquals(setOf(kept, deleted), repo.allExpenses().toSet())
    }

    @Test
    fun aCategoryInUseIsHiddenAndAnUnusedOneIsDeleted() {
        val used = repo.categories()[0]
        val unused = repo.categories()[1]
        repo.saveExpense(Expense(amount = 100, categoryId = used.id, note = "", time = 1_764_045_000_000))
        assertFalse(repo.deleteCategory(used.id))
        assertTrue(repo.deleteCategory(unused.id))
        assertTrue(repo.categories().single { it.id == used.id }.hidden)
        assertTrue(repo.categories().none { it.id == unused.id })
    }

    /** "Delete all data" deletes the file next: opening it again would make a new one with the deleted key. */
    @Test
    fun aClosedDatabaseIsNotOpenedAgain() {
        val name = "closed.db"
        val db = ExpenseDb(context, name, FrameworkSQLiteOpenHelperFactory())
        val open = Repository(context, db)
        open.saveExpense(Expense(amount = 100, categoryId = 1, note = "", time = 1_764_045_000_000))
        db.close()
        context.deleteDatabase(name)
        assertThrows(IllegalStateException::class.java) { open.allExpenses() }
        assertThrows(IllegalStateException::class.java) { open.monthlyBudget = 100 }
        assertFalse(context.getDatabasePath(name).exists())
    }
}

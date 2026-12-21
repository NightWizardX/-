package com.nwx.expensetracker.ui

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import com.nwx.expensetracker.AppData
import com.nwx.expensetracker.data.SecureDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A database that fails while the app is in use shows the problem screen; it doesn't crash the app. */
@RunWith(RobolectricTestRunner::class)
class DataAccessTest {
    /** The JVM can't open the real database (SQLCipher), so the tests put the app in the state it would be in. */
    @Suppress("UNCHECKED_CAST")
    private val state = AppData.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(AppData) as MutableStateFlow<AppData.State>

    @Before
    fun setUp() {
        state.value = AppData.State.Ready
    }

    @After
    fun tearDown() {
        state.value = AppData.State.Opening
    }

    @Test
    fun aDamagedDatabaseBringsUpTheProblemScreen() {
        assertTrue(AppData.readFailed(SQLiteDatabaseCorruptException("page 7")))
        assertEquals(AppData.State.Problem(SecureDatabase.Problem.CANNOT_OPEN), state.value)
    }

    @Test
    fun aBugIsNotTakenForLostData() {
        assertFalse(AppData.readFailed(IndexOutOfBoundsException()))
        assertEquals(AppData.State.Ready, state.value)
    }

    @Test
    fun screensLeavingWhileEverythingIsDeletedAreNoProblem() {
        state.value = AppData.State.Opening
        assertTrue(AppData.readFailed(IllegalStateException("The database has been closed")))
        assertTrue(AppData.readFailed(SQLiteException("no such table")))
        assertEquals(AppData.State.Opening, state.value)
    }
}

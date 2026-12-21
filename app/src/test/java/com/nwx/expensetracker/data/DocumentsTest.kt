package com.nwx.expensetracker.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** Files the user picked: written whole, and never lost because something was cancelled. */
@RunWith(RobolectricTestRunner::class)
class DocumentsTest {
    private lateinit var context: Context
    private lateinit var documents: FakeDocuments

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        documents = FakeDocuments.install()
    }

    @Test
    fun writingReplacesEverythingInTheFile() {
        documents.file("a.csv").writeText("a much longer file from last month")
        assertTrue(Documents.write(context, documents.uri("a.csv"), "short".toByteArray()))
        assertEquals("short", documents.file("a.csv").readText())
        assertArrayEquals("short".toByteArray(), Documents.open(context, documents.uri("a.csv")).use { it.readBytes() })
    }

    @Test
    fun onlyAnEmptyFileIsRemoved() {
        documents.file("new.etbackup").createNewFile()
        documents.file("old.etbackup").writeText("last month's backup")
        Documents.deleteIfEmpty(context, documents.uri("new.etbackup"))
        Documents.deleteIfEmpty(context, documents.uri("old.etbackup"))
        assertFalse(documents.file("new.etbackup").exists())
        assertEquals("last month's backup", documents.file("old.etbackup").readText())
    }

    @Test
    fun aFileThatCannotBeOpenedKeepsWhatItHolds() {
        documents.file("old.etbackup").writeText("last month's backup")
        documents.offline = true
        assertThrows(IOException::class.java) { Documents.write(context, documents.uri("old.etbackup"), ByteArray(9)) }
        assertEquals("last month's backup", documents.file("old.etbackup").readText())
        assertThrows(IOException::class.java) { Documents.open(context, documents.uri("gone")) }
    }
}

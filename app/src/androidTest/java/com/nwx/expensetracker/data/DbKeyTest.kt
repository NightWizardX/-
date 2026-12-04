package com.nwx.expensetracker.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The database key, wrapped by a key that never leaves the Android Keystore. */
@RunWith(AndroidJUnit4::class)
class DbKeyTest {
    private val context = targetContext
    private val keyFile: File get() = File(context.noBackupFilesDir, DB_KEY_FILE)

    @Before
    fun setUp() = wipeAppData(context)

    @After
    fun tearDown() = wipeAppData(context)

    private fun assertUnavailable() {
        try {
            DbKey.load(context)
            fail("the key loaded")
        } catch (e: DbKey.UnavailableException) {
            // expected
        }
    }

    @Test
    fun theKeyComesBackTheSameAndIsNotStoredAsItIs() {
        val key = DbKey.create(context)
        assertEquals(32, key.size)
        assertArrayEquals(key, DbKey.load(context))
        assertArrayEquals(key, DbKey.load(context))
        assertEquals("format byte + IV + wrapped key + tag", 61L, keyFile.length())
        assertFalse(keyFile.readBytes().containsBytes(key.copyOf(8)))
    }

    @Test
    fun eachInstallGetsItsOwnKey() {
        val first = DbKey.create(context)
        DbKey.destroy(context)
        val second = DbKey.create(context)
        assertFalse(first.contentEquals(second))
    }

    @Test
    fun withoutTheKeystoreKeyTheFileIsUseless() {
        DbKey.create(context)
        deleteKeystoreKey(DB_KEY_ALIAS)
        assertUnavailable()
    }

    @Test
    fun aChangedKeyFileIsRejected() {
        DbKey.create(context)
        val good = keyFile.readBytes()
        for (i in good.indices) {
            keyFile.writeBytes(good.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() })
            assertUnavailable()
        }
        keyFile.writeBytes(good.copyOf(good.size - 1))
        assertUnavailable()
    }

    @Test
    fun destroyRemovesTheFileAndTheKeystoreKey() {
        DbKey.create(context)
        DbKey.destroy(context)
        assertFalse(keyFile.exists())
        assertFalse(DbKey.exists(context))
    }
}

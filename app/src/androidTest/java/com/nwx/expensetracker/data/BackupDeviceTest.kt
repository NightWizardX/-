package com.nwx.expensetracker.data

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Backup files made on one phone open on another: Android's crypto gives the same keys as the JVM's. */
@RunWith(AndroidJUnit4::class)
class BackupDeviceTest {
    private val context = targetContext

    @Before
    fun setUp() = wipeAppData(context)

    @After
    fun tearDown() = wipeAppData(context)

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Test
    fun keyDerivationMatchesTheJvmAndPython() {
        // The same vectors as BackupCryptoTest (the second from Python's hashlib, after NFKC).
        assertEquals(
            "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
            BackupCrypto.deriveKey("password".toCharArray(), "salt".toByteArray(), 4096).encoded.hex(),
        )
        assertEquals(
            "92b13525b035f5d004a83fca47830933b6fe0a8c33297a1e0dc81e0dbd36d7a2",
            BackupCrypto.deriveKey("บันทึกรายจ่าย น้ำ 2569".toCharArray(), ByteArray(16) { it.toByte() }, 10_000).encoded.hex(),
        )
    }

    @Test
    fun aRealBackupRestoresIntoANewInstall() {
        val password = "ออมเงิน 2569!"
        val repo = Repository.open(context)
        repo.saveExpense(Expense(amount = 4_500, categoryId = 1, note = "ข้าวมันไก่", time = 1_764_045_000_000))
        repo.saveExpense(Expense(amount = 12_000, categoryId = 2, note = "", time = 1_764_131_400_000, excluded = true))
        repo.monthlyBudget = 1_200_000
        val expenses = repo.allExpenses()

        val file = ByteArrayOutputStream()
        val started = SystemClock.elapsedRealtime()
        repo.exportBackup(file, password.toCharArray()) // the real 600,000 rounds
        Log.i("BackupDeviceTest", "Sealing a backup took ${SystemClock.elapsedRealtime() - started} ms")

        Repository.deleteEverything(context)
        val fresh = Repository.open(context)
        fresh.restoreBackup(fresh.readBackup(ByteArrayInputStream(file.toByteArray()), password.toCharArray()))
        assertEquals(expenses, fresh.allExpenses())
        assertEquals(1_200_000L, fresh.monthlyBudget)
    }
}

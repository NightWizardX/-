package com.nwx.expensetracker.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Test

/** The encrypted backup format: a wrong password or a changed byte must never open. */
class BackupCryptoTest {
    private val content = "สำรองข้อมูล: ข้าวมันไก่ 45 บาท".toByteArray()
    private val password = "correct horse battery".toCharArray()

    /** Fewer rounds than real files, to keep the test fast; the format and checks are the same. */
    private val fast = 10_000

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Test
    fun opensWithThePasswordUsingTheRealIterationCount() {
        val file = BackupCrypto.seal(content, password)
        assertArrayEquals(content, BackupCrypto.open(file, password))
        // The iteration count is stored in the file, big-endian after "ETBK", format and KDF bytes.
        assertEquals(600_000, java.nio.ByteBuffer.wrap(file, 6, 4).int)
    }

    @Test
    fun wrongPasswordFails() {
        val file = BackupCrypto.seal(content, password, fast)
        for (wrong in listOf("correct horse batterY", "", "correct horse battery ")) {
            try {
                BackupCrypto.open(file, wrong.toCharArray())
                fail("opened with \"$wrong\"")
            } catch (e: BackupCrypto.WrongPasswordException) {
                // expected
            }
        }
    }

    @Test
    fun changingAnySingleByteIsRejected() {
        val file = BackupCrypto.seal(content, password, fast)
        for (i in file.indices) {
            val changed = file.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            try {
                BackupCrypto.open(changed, password)
                fail("byte $i changed but the file still opened")
            } catch (e: Exception) {
                // NotABackup (magic), NewerFormat (format/KDF bytes) or WrongPassword (everything else)
            }
        }
    }

    @Test
    fun cutOrExtendedFilesAreRejected() {
        val file = BackupCrypto.seal(content, password, fast)
        for (bad in listOf(file.copyOf(file.size - 1), file.copyOf(40), file + 0, ByteArray(0))) {
            try {
                BackupCrypto.open(bad, password)
                fail("a file of ${bad.size} bytes opened")
            } catch (e: Exception) {
                // expected
            }
        }
    }

    @Test(expected = BackupCrypto.NotABackupException::class)
    fun otherFilesAreNotBackups() {
        BackupCrypto.open("date,time,amount\n2026-12-01,12:00,45.00\n".toByteArray(), password)
    }

    @Test
    fun eachFileHasItsOwnSaltAndNonce() {
        val a = BackupCrypto.seal(content, password, fast)
        val b = BackupCrypto.seal(content, password, fast)
        assertFalse(a.copyOfRange(10, 38).contentEquals(b.copyOfRange(10, 38)))
        assertNotEquals(a.copyOfRange(38, a.size).hex(), b.copyOfRange(38, b.size).hex())
    }

    @Test
    fun keyDerivationIsStandardPbkdf2() {
        // PBKDF2-HMAC-SHA256 test vector (P = "password", S = "salt", c = 4096, 32 bytes).
        assertEquals(
            "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
            BackupCrypto.deriveKey("password".toCharArray(), "salt".toByteArray(), 4096).encoded.hex(),
        )
        // A Thai password is used as UTF-8 after NFKC (checked against Python's hashlib). The same
        // vector runs on a phone in the instrumented tests, so files move between phones.
        assertEquals(
            "92b13525b035f5d004a83fca47830933b6fe0a8c33297a1e0dc81e0dbd36d7a2",
            BackupCrypto.deriveKey("บันทึกรายจ่าย น้ำ 2569".toCharArray(), ByteArray(16) { it.toByte() }, 10_000).encoded.hex(),
        )
    }

    @Test
    fun thaiTextThatLooksTheSameGivesTheSameKey() {
        val salt = ByteArray(16)
        fun key(s: String) = BackupCrypto.deriveKey(s.toCharArray(), salt, 1_000).encoded.hex()
        // สระอำ as one character, or as นิคหิต + สระอา.
        assertEquals(key("น้ำ"), key("น้ํา"))
        // A tone mark typed before or after the vowel below the consonant (กุ่).
        assertEquals(key("กุ่"), key("กุ่"))
    }
}

package com.nwx.expensetracker.data

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.io.IOException
import net.zetetic.database.sqlcipher.SQLiteDatabase as CipherDatabase

/**
 * Opens the app's database, encrypted with SQLCipher (AES-256) under the key from [DbKey].
 *
 * The database of an app version before 2.0 is not encrypted. The first start of 2.0 copies it into
 * an encrypted file, checks the copy, and only then lets the copy replace it. If that fails, the old
 * file stays as it was and the app uses it unencrypted until the next start tries again.
 *
 * Nothing here deletes or replaces a database that won't open: that is the user's choice
 * ([deleteEverything] after they confirm), since restoring a backup may be the better way out.
 */
internal object SecureDatabase {
    const val NAME = "expenses.db"

    /** The encrypted copy while it is being made; next to the real file so the final rename is atomic. */
    private const val ENCRYPTING = "expenses-encrypting.db"

    private val PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val SIDECARS = listOf("-journal", "-wal", "-shm")

    enum class Problem {
        /** The Keystore can't unwrap the key (it was reset, or the key file is damaged). */
        KEY_UNAVAILABLE,

        /** There is an encrypted database but no key file at all. */
        KEY_MISSING,

        /** The key doesn't open the database, or the file is damaged. */
        CANNOT_OPEN,

        /** The app's own SQLCipher library doesn't load: a broken installation. The data is not the problem. */
        APP_DAMAGED,
    }

    class OpenException(val problem: Problem, cause: Throwable?) : Exception(problem.name, cause)

    /** False when the old, unencrypted database couldn't be encrypted this time (tried again next start). */
    @Volatile
    var encrypted = true
        private set

    /** Why encrypting failed this time, for the device tests to report. Holds no data, only the error. */
    @Volatile
    internal var encryptFailure: Exception? = null
        private set

    private val libraryLoaded by lazy { System.loadLibrary("sqlcipher") }

    /** Slow the first time (encrypting an old database): call it off the main thread. */
    fun open(context: Context): ExpenseDb {
        libraryLoaded
        val file = context.getDatabasePath(NAME)
        // A copy that an interrupted start was making: the original is still in place.
        deleteWithSidecars(context.getDatabasePath(ENCRYPTING))
        // An empty file is what a database looks like before its first write: nothing to keep.
        if (file.exists() && file.length() == 0L) deleteWithSidecars(file)

        val plaintext = file.exists() && isPlaintext(file)
        val key = when {
            DbKey.exists(context) -> try {
                DbKey.load(context)
            } catch (e: DbKey.UnavailableException) {
                throw OpenException(Problem.KEY_UNAVAILABLE, e)
            }
            file.exists() && !plaintext -> throw OpenException(Problem.KEY_MISSING, null)
            else -> DbKey.create(context)
        }
        val password = sqlcipherRawKey(key)
        key.fill(0)

        if (plaintext) {
            try {
                encrypt(file, context.getDatabasePath(ENCRYPTING), password)
            } catch (e: Exception) {
                // Still usable as it was before this version. The message holds no data, only what failed.
                Log.w("SecureDatabase", "Couldn't encrypt the database yet: ${e.javaClass.simpleName}")
                deleteWithSidecars(context.getDatabasePath(ENCRYPTING))
                encrypted = false
                encryptFailure = e
                return openWith(context, ByteArray(0)) // an empty key opens an unencrypted file
            }
        }
        encrypted = true
        encryptFailure = null
        return openWith(context, password)
    }

    /**
     * "Delete all data", and the way out when the data can't be opened: removes the database and its
     * key. Close the database first ([Repository.close]). The next [open] starts an empty database.
     */
    fun deleteEverything(context: Context) {
        deleteWithSidecars(context.getDatabasePath(NAME))
        deleteWithSidecars(context.getDatabasePath(ENCRYPTING))
        DbKey.destroy(context)
    }

    private fun openWith(context: Context, password: ByteArray): ExpenseDb {
        val db = ExpenseDb(context, NAME, SupportOpenHelperFactory(password))
        try {
            db.writableDatabase // opens it now, so a wrong key shows up here rather than on some screen
        } catch (e: SQLiteException) {
            db.close()
            throw OpenException(Problem.CANNOT_OPEN, e)
        }
        return db
    }

    private fun isPlaintext(file: File): Boolean {
        val head = ByteArray(PLAIN_HEADER.size)
        val n = file.inputStream().use { it.read(head) }
        return n == head.size && head.contentEquals(PLAIN_HEADER)
    }

    /** Makes [temp] an encrypted copy of [plain], checks it, and moves it into [plain]'s place. */
    private fun encrypt(plain: File, temp: File, password: ByteArray) {
        val version: Int
        val counts: Map<String, Long>
        // CREATE_IF_NECESSARY although [plain] exists: SQLite opens an attached database with the
        // main one's flags, and without it the ATTACH below can't create [temp] ("unable to open").
        val flags = CipherDatabase.OPEN_READWRITE or CipherDatabase.CREATE_IF_NECESSARY
        CipherDatabase.openDatabase(plain.path, ByteArray(0), null, flags, null, null).use { db ->
            // Moves everything in a write-ahead log into the file, so nothing is left in sidecar
            // files once it's closed. Also the journal mode of the copy attached below.
            db.query("PRAGMA journal_mode = DELETE").use { c ->
                check(c.moveToFirst() && c.getString(0).equals("delete", ignoreCase = true)) { "journal mode" }
            }
            version = db.version
            counts = rowCounts(db, "main")
            db.execSQL("ATTACH DATABASE ? AS encrypted KEY ?", arrayOf<Any>(temp.path, password))
            try {
                db.rawExecSQL("SELECT sqlcipher_export('encrypted')")
                db.execSQL("PRAGMA encrypted.user_version = $version")
            } finally {
                db.execSQL("DETACH DATABASE encrypted")
            }
        }
        // Check the copy the way the app will open it: with the key, from the file.
        CipherDatabase.openDatabase(temp.path, password, null, CipherDatabase.OPEN_READONLY, null, null).use { db ->
            check(db.version == version) { "version differs" }
            check(rowCounts(db, "main") == counts) { "row counts differ" }
        }
        for (suffix in listOf("-journal", "-wal")) {
            val leftover = File(plain.path + suffix)
            check(!leftover.exists() || leftover.length() == 0L) { "$suffix still has data" }
        }
        deleteSidecars(plain)
        if (!temp.renameTo(plain)) throw IOException("couldn't replace the database file")
        deleteSidecars(temp)
    }

    /** Rows in each table of [schema], and the next ids (sqlite_sequence). */
    private fun rowCounts(db: CipherDatabase, schema: String): Map<String, Long> {
        fun number(sql: String): Long = db.query(sql).use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
        val tables = db.query("SELECT name FROM $schema.sqlite_master WHERE type = 'table'").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        val counts = tables.associateWith { table ->
            number("SELECT COUNT(*) FROM $schema.\"" + table.replace("\"", "\"\"") + "\"")
        }
        val nextIds = if ("sqlite_sequence" in tables) number("SELECT COALESCE(SUM(seq), 0) FROM $schema.sqlite_sequence") else 0L
        return counts + ("sqlite_sequence.seq" to nextIds)
    }

    private fun deleteSidecars(file: File) {
        for (suffix in SIDECARS) File(file.path + suffix).delete()
    }

    private fun deleteWithSidecars(file: File) {
        file.delete()
        deleteSidecars(file)
    }
}

/**
 * The key in SQLCipher's raw-key form, x'<64 hex digits>': used as the AES key directly. A random
 * 256-bit key needs no password stretching, so opening the database costs no key derivation.
 */
internal fun sqlcipherRawKey(key: ByteArray): ByteArray {
    val hex = "0123456789abcdef"
    val out = ByteArray(key.size * 2 + 3)
    out[0] = 'x'.code.toByte()
    out[1] = '\''.code.toByte()
    key.forEachIndexed { i, b ->
        out[2 + 2 * i] = hex[(b.toInt() shr 4) and 0xF].code.toByte()
        out[3 + 2 * i] = hex[b.toInt() and 0xF].code.toByte()
    }
    out[out.size - 1] = '\''.code.toByte()
    return out
}

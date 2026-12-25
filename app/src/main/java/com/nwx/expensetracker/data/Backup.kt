package com.nwx.expensetracker.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.SecureRandom
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encrypted backup file (.etbackup):
 *
 *     "ETBK" | format 1 | KDF 1 = PBKDF2-HMAC-SHA256 | iterations (4 bytes, big-endian) | salt (16) | nonce (12)
 *     | AES-256-GCM of the gzipped JSON content, ending with the 16-byte tag
 *
 * The header goes into GCM as associated data, so changing any byte of the file, header included,
 * makes it fail to open. The key comes from the user's password with 600,000 rounds of PBKDF2
 * (OWASP's figure for PBKDF2-HMAC-SHA256) and a random salt, so each file has its own key.
 */
internal object BackupCrypto {
    const val ITERATIONS = 600_000
    const val MIN_PASSWORD_LENGTH = 8

    private val MAGIC = "ETBK".toByteArray(Charsets.US_ASCII)
    private const val FORMAT: Byte = 1
    private const val KDF_PBKDF2_SHA256: Byte = 1
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 10_000_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 4 + 1 + 1 + 4 + SALT_BYTES + NONCE_BYTES

    class NotABackupException : Exception("not a backup file")
    class NewerFormatException : Exception("made by a newer version of the app")
    class WrongPasswordException : Exception("wrong password, or the file was changed")

    fun seal(content: ByteArray, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "iterations" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC).put(FORMAT).put(KDF_PBKDF2_SHA256).putInt(iterations).put(salt).put(nonce)
            .array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(content)
    }

    fun open(file: ByteArray, password: CharArray): ByteArray {
        if (file.size < HEADER_BYTES + TAG_BITS / 8 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            throw NotABackupException()
        }
        val header = ByteBuffer.wrap(file, MAGIC.size, HEADER_BYTES - MAGIC.size)
        val format = header.get()
        val kdf = header.get()
        val iterations = header.int
        if (format != FORMAT || kdf != KDF_PBKDF2_SHA256) throw NewerFormatException()
        // Outside these bounds the file can't be one of ours; a huge count would only freeze the app.
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw WrongPasswordException()
        val salt = ByteArray(SALT_BYTES).also { header.get(it) }
        val nonce = ByteArray(NONCE_BYTES).also { header.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(file, 0, HEADER_BYTES)
        return try {
            cipher.doFinal(file, HEADER_BYTES, file.size - HEADER_BYTES)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    /**
     * PBKDF2-HMAC-SHA256 to a 256-bit AES key. The password is first put in Unicode NFKC form, so Thai
     * text that looks the same opens the file whichever keyboard typed it: สระอำ typed as one
     * character or as two, tone marks before or after the vowel below.
     */
    internal fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val normalized = Normalizer.normalize(CharBuffer.wrap(password), Normalizer.Form.NFKC).toCharArray()
        val spec = PBEKeySpec(normalized, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            normalized.fill('\u0000')
        }
    }
}

/** What a backup holds once it has been opened and checked. Nothing is changed until it is restored. */
class Backup internal constructor(
    /** When it was made (local time, as written in the file). */
    val created: LocalDateTime?,
    /** The database version it was made with. */
    private val schema: Int,
    internal val tables: Map<String, List<ContentValues>>,
) {
    val expenseCount: Int get() = tables["expenses"]?.size ?: 0
    val planCount: Int get() = tables["plans"]?.size ?: 0

    internal companion object {
        private const val APP = "com.nwx.expensetracker"

        /** The JSON inside a backup is at most this big; a real one is far smaller (100,000 expenses ≈ 10 MB). */
        private const val MAX_CONTENT_BYTES = 64 * 1024 * 1024

        private enum class Type { INTEGER, TEXT }

        private class Column(val name: String, val type: Type, val nullable: Boolean = false, val maxLength: Int = 0)

        private fun int(name: String, nullable: Boolean = false) = Column(name, Type.INTEGER, nullable)
        private fun text(name: String, maxLength: Int) = Column(name, Type.TEXT, maxLength = maxLength)

        /**
         * Every table and column a backup holds, as of database version 3. When a migration adds a
         * column, add it here too; a migration that changes existing data also needs a matching
         * change in [replaceAll] for backups made before it.
         */
        private val TABLES: Map<String, List<Column>> = linkedMapOf(
            "categories" to listOf(
                int("id"), text("name", MAX_CATEGORY_NAME_LENGTH), text("emoji", MAX_EMOJI_LENGTH),
                int("color"), int("hidden"), int("sort"), int("fixed"),
            ),
            "bills" to listOf(int("id"), text("name", PlanItem.MAX_NAME_LENGTH), int("amount"), int("active"), int("sort")),
            "pots" to listOf(int("id"), text("name", PlanItem.MAX_NAME_LENGTH), int("amount"), int("active"), int("sort")),
            "plans" to listOf(
                int("id"), text("start_date", 10), text("end_date", 10), text("cycle", 32),
                int("starting_money"), int("target"), int("reserve"), text("mode", 16),
            ),
            "plan_bills" to listOf(int("plan_id"), int("bill_id"), int("planned")),
            "plan_pots" to listOf(int("plan_id"), int("pot_id"), int("planned")),
            "expenses" to listOf(
                int("id"), int("amount"), int("category_id"), text("note", MAX_NOTE_LENGTH), int("time"),
                int("bill_id", nullable = true), int("excluded"),
            ),
            "incomes" to listOf(int("id"), int("amount"), int("time"), text("note", MAX_NOTE_LENGTH)),
            "deposits" to listOf(int("id"), int("pot_id"), int("amount"), int("time"), text("note", MAX_NOTE_LENGTH)),
            "settings" to listOf(text("key", 64), text("value", 256)),
        )

        /** The content of a backup of [db]: gzipped JSON. */
        fun dump(db: SupportSQLiteDatabase, now: LocalDateTime = LocalDateTime.now()): ByteArray {
            val tables = JSONObject()
            for ((table, columns) in TABLES) {
                val rows = JSONArray()
                db.query("SELECT ${columns.joinToString { it.name }} FROM $table ORDER BY rowid").use { c ->
                    while (c.moveToNext()) rows.put(JSONArray().apply { columns.forEachIndexed { i, col -> put(c.value(i, col)) } })
                }
                tables.put(table, JSONObject().put("columns", JSONArray(columns.map { it.name })).put("rows", rows))
            }
            val json = JSONObject()
                .put("app", APP)
                .put("schema", ExpenseDb.VERSION)
                .put("created", now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .put("tables", tables)
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) }
            return out.toByteArray()
        }

        private fun Cursor.value(i: Int, col: Column): Any = when {
            isNull(i) -> JSONObject.NULL
            col.type == Type.INTEGER -> getLong(i)
            else -> getString(i)
        }

        /**
         * Reads and checks the content of a backup. Throws [BackupContentException] for anything
         * that isn't a backup this version of the app can restore.
         */
        fun parse(content: ByteArray): Backup {
            val text = try {
                GZIPInputStream(ByteArrayInputStream(content)).use { it.readLimited(MAX_CONTENT_BYTES) }.toString(Charsets.UTF_8)
            } catch (e: IOException) {
                throw BackupContentException("the content isn't readable", e)
            }
            try {
                val json = JSONObject(text)
                if (json.optString("app") != APP) throw BackupContentException("not a backup of this app")
                val schema = json.getInt("schema")
                if (schema > ExpenseDb.VERSION) throw BackupContentException("made by a newer version of the app", newer = true)
                if (schema < 2) throw BackupContentException("unknown schema $schema")
                val created = runCatching { LocalDateTime.parse(json.optString("created")) }.getOrNull()
                val tablesJson = json.getJSONObject("tables")
                val tables = TABLES.mapValues { (table, known) ->
                    val t = tablesJson.optJSONObject(table) ?: return@mapValues emptyList()
                    val names = t.getJSONArray("columns").let { a -> List(a.length()) { a.getString(it) } }
                    val columns = names.map { name ->
                        known.firstOrNull { it.name == name } ?: throw BackupContentException("unknown column $table.$name")
                    }
                    if (columns.toSet().size != columns.size) throw BackupContentException("repeated column in $table")
                    val rows = t.getJSONArray("rows")
                    List(rows.length()) { r ->
                        val row = rows.getJSONArray(r)
                        if (row.length() != columns.size) throw BackupContentException("row of the wrong length in $table")
                        ContentValues().apply { columns.forEachIndexed { i, col -> put(col, row.opt(i)) } }
                    }
                }
                return Backup(created, schema, tables)
            } catch (e: JSONException) {
                throw BackupContentException("damaged content", e)
            }
        }

        private fun ContentValues.put(col: Column, value: Any?) {
            when {
                value == null || value == JSONObject.NULL ->
                    if (col.nullable) putNull(col.name) else throw BackupContentException("empty ${col.name}")
                col.type == Type.INTEGER -> when (value) {
                    is Int -> put(col.name, value.toLong())
                    is Long -> put(col.name, value)
                    else -> throw BackupContentException("${col.name} is not a whole number")
                }
                else -> {
                    if (value !is String) throw BackupContentException("${col.name} is not text")
                    // The same limits as when typing, or importing a CSV file.
                    put(col.name, safeTake(value, col.maxLength))
                }
            }
        }

        /** Replaces everything in [db] with [backup], all at once: on any error nothing changes. */
        fun replaceAll(db: SupportSQLiteDatabase, backup: Backup) {
            db.beginTransaction()
            try {
                for (table in TABLES.keys) db.delete(table, null, null)
                // The next ids follow the restored records rather than what was deleted.
                db.delete("sqlite_sequence", null, null)
                for ((table, rows) in backup.tables) {
                    for (row in rows) db.insert(table, CONFLICT_ABORT, row)
                }
                if (backup.schema < 3) targetsToPots(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}

/** A finished backup file, ready to be written somewhere. */
class BackupFile internal constructor(val bytes: ByteArray, val expenseCount: Int)

/** A backup that opened with its password but can't be restored by this version of the app. */
class BackupContentException(message: String, cause: Throwable? = null, val newer: Boolean = false) : Exception(message, cause)

class TooLargeException(val maxBytes: Int) : IOException("larger than $maxBytes bytes")

/** Reads at most [max] bytes, failing with [TooLargeException] instead of running out of memory on a bigger stream. */
internal fun InputStream.readLimited(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > max) throw TooLargeException(max)
    }
    return out.toByteArray()
}

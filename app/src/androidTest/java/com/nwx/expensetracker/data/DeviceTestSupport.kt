package com.nwx.expensetracker.data

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest

// The device tests run in the debug app (applicationId ending in .debug): they delete its data,
// never the data of the app people use.

internal val targetContext: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

/** Removes everything the app keeps, as after a fresh install. */
internal fun wipeAppData(context: Context) {
    Repository.close()
    SecureDatabase.deleteEverything(context)
    context.getDatabasePath("expenses-encrypting.db").deleteRecursively()
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
}

internal fun sha256(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

internal fun ByteArray.containsBytes(needle: ByteArray): Boolean =
    (0..size - needle.size).any { i -> needle.indices.all { this[i + it] == needle[it] } }

private val PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

/** Whether the file starts like an ordinary, unencrypted SQLite database. */
internal fun File.isPlainSqlite(): Boolean = inputStream().use { input ->
    val head = ByteArray(PLAIN_HEADER.size)
    input.read(head) == head.size && head.contentEquals(PLAIN_HEADER)
}

/** What the phone's own settings do when the Keystore is reset: the app's keys are gone. */
internal fun deleteKeystoreKey(alias: String) {
    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
}

internal const val DB_KEY_ALIAS = "db-key-wrap"
internal const val DB_KEY_FILE = "db.key"

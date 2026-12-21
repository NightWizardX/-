package com.nwx.expensetracker.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The app lock: a 6-digit PIN, and optionally fingerprint or face unlock.
 *
 * The PIN itself is never stored, only a random salt and HMAC-SHA256(salt, PIN) computed with a key
 * that can't leave the phone's Keystore ([PinMac]): a copy of the app's files is no help in guessing
 * the PIN on a computer. Wrong PINs make the user wait longer and longer ([waitAfter]); the count
 * survives closing the app and restarting the phone.
 *
 * A new process always starts locked: Android restores the screens a killed app had open, and
 * those must not show before the PIN.
 */
class AppLock internal constructor(
    private val prefs: SharedPreferences,
    private val mac: PinMac,
    private val clock: LockClock,
) {
    private val _locked = MutableStateFlow(enabled)

    /** True while the lock screen must cover the app. */
    val locked: StateFlow<Boolean> = _locked

    private val _changes = MutableStateFlow(0)

    /** Bumped when a lock setting changes, so the window flags and screens follow. */
    val changes: StateFlow<Int> = _changes

    /** When the app went to the background (elapsed time), or null while it is in front. */
    private var backgroundSince: Long? = null

    val enabled: Boolean get() = prefs.contains(KEY_MAC)

    /** Fingerprint or face unlock as well as the PIN (only offered when the phone has one set up). */
    var biometricEnabled: Boolean
        get() = enabled && prefs.getBoolean(KEY_BIOMETRIC, false)
        set(value) = edit { putBoolean(KEY_BIOMETRIC, value) }

    /** How long the app may stay in the background before it locks again. */
    var timeoutMs: Long
        get() = prefs.getLong(KEY_TIMEOUT, DEFAULT_TIMEOUT_MS)
        set(value) = edit { putLong(KEY_TIMEOUT, value) }

    /** Blocks screenshots and screen recording of the app (FLAG_SECURE). */
    var blockScreenshots: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, false)
        set(value) = edit { putBoolean(KEY_BLOCK_SCREENSHOTS, value) }

    /** Whether the app has asked once if the user wants a lock (first start after installing or updating). */
    var asked: Boolean
        get() = prefs.getBoolean(KEY_ASKED, false)
        set(value) = edit { putBoolean(KEY_ASKED, value) }

    /** Turns the lock on, or changes the PIN. Unlocks: the user has just proven who they are. */
    fun setPin(pin: String) {
        require(isValidPin(pin)) { "PIN must be $PIN_LENGTH digits" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val digest = mac.macForNewPin(salt + pin.toByteArray(Charsets.US_ASCII))
        edit {
            putString(KEY_SALT, salt.encode())
            putString(KEY_MAC, digest.encode())
            putBoolean(KEY_ASKED, true)
            clearFailures()
        }
        _locked.value = false
    }

    /** Turns the lock off. */
    fun disable() {
        edit {
            remove(KEY_SALT)
            remove(KEY_MAC)
            remove(KEY_BIOMETRIC)
            clearFailures()
        }
        mac.delete()
        _locked.value = false
    }

    /** "Delete all data": every lock setting goes, and the next start asks about the lock again. */
    @SuppressLint("ApplySharedPref") // on a background thread; gone before the app starts again
    fun reset() {
        prefs.edit().clear().commit()
        mac.delete()
        backgroundSince = null
        _locked.value = false
        _changes.update { it + 1 }
    }

    sealed interface Result {
        data object Unlocked : Result

        /** Wrong PIN. [waitMs] > 0: the wait that has just started; else [triesLeft] before one starts. */
        data class Wrong(val triesLeft: Int, val waitMs: Long) : Result

        /** Too many wrong PINs: no PIN is even checked for [ms] more. */
        data class Wait(val ms: Long) : Result

        /** The Keystore failed, or the PIN's key is gone: no telling whether the PIN is right. Not counted as a wrong one. */
        data object Unavailable : Result
    }

    /** Checks [pin] and unlocks if it is right. Slow (Keystore): call it off the main thread. */
    fun tryPin(pin: String): Result {
        waitRemainingMs().takeIf { it > 0 }?.let { return Result.Wait(it) }
        val right = try {
            enabled && isValidPin(pin) && matches(pin)
        } catch (e: Exception) {
            return Result.Unavailable
        }
        if (right) {
            edit { clearFailures() }
            _locked.value = false
            return Result.Unlocked
        }
        val failures = prefs.getInt(KEY_FAILURES, 0) + 1
        val wait = waitAfter(failures)
        edit {
            putInt(KEY_FAILURES, failures)
            if (wait > 0) {
                putLong(KEY_WAIT_WALL, clock.wallMs() + wait)
                putLong(KEY_WAIT_ELAPSED, clock.elapsedMs() + wait)
                putInt(KEY_WAIT_BOOT, clock.bootCount())
                putLong(KEY_WAIT_LENGTH, wait)
            }
        }
        return Result.Wrong(triesLeft = (FREE_TRIES - failures).coerceAtLeast(0), waitMs = wait)
    }

    /** Fingerprint or face recognised by the system's BiometricPrompt. */
    fun unlockWithBiometric() {
        edit { clearFailures() }
        _locked.value = false
    }

    /** How long until a PIN may be tried again; 0 = now. */
    fun waitRemainingMs(): Long {
        val length = prefs.getLong(KEY_WAIT_LENGTH, 0L)
        if (length <= 0) return 0
        val boot = prefs.getInt(KEY_WAIT_BOOT, UNKNOWN_BOOT)
        val remaining = if (boot != UNKNOWN_BOOT && boot == clock.bootCount()) {
            // Same boot: the time since boot can't be changed in Settings.
            prefs.getLong(KEY_WAIT_ELAPSED, 0L) - clock.elapsedMs()
        } else {
            // After a restart only the clock is left; never wait longer than the wait itself if it was set back.
            minOf(prefs.getLong(KEY_WAIT_WALL, 0L) - clock.wallMs(), length)
        }
        return remaining.coerceAtLeast(0L)
    }

    fun lockNow() {
        if (enabled) _locked.value = true
    }

    /** The whole app went to the background (ProcessLifecycleOwner ON_STOP). */
    fun onBackground() {
        backgroundSince = clock.elapsedMs()
        if (timeoutMs <= 0) lockNow()
    }

    /** The app came back to the front: lock if it was away longer than [timeoutMs]. */
    fun onForeground() {
        val since = backgroundSince ?: return
        backgroundSince = null
        if (clock.elapsedMs() - since >= timeoutMs) lockNow()
    }

    /** Throws when the Keystore can't say. */
    private fun matches(pin: String): Boolean {
        val salt = prefs.getString(KEY_SALT, null)?.decode() ?: return false
        val expected = prefs.getString(KEY_MAC, null)?.decode() ?: return false
        return MessageDigest.isEqual(mac.mac(salt + pin.toByteArray(Charsets.US_ASCII)), expected) // constant time
    }

    private fun SharedPreferences.Editor.clearFailures() {
        remove(KEY_FAILURES)
        remove(KEY_WAIT_WALL)
        remove(KEY_WAIT_ELAPSED)
        remove(KEY_WAIT_BOOT)
        remove(KEY_WAIT_LENGTH)
    }

    /** commit(), not apply(): a wrong-PIN count must be on disk before the next try can be made. */
    @SuppressLint("ApplySharedPref")
    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).commit()
        _changes.update { it + 1 }
    }

    companion object {
        const val PIN_LENGTH = 6
        const val DEFAULT_TIMEOUT_MS = 60_000L

        /** Wrong PINs allowed before the first wait. */
        const val FREE_TRIES = 4

        private const val SALT_BYTES = 16
        private const val UNKNOWN_BOOT = -1
        private const val PREFS = "app_lock"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_MAC = "pin_mac"
        private const val KEY_BIOMETRIC = "biometric"
        private const val KEY_TIMEOUT = "timeout_ms"
        private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        private const val KEY_ASKED = "asked"
        private const val KEY_FAILURES = "failures"
        private const val KEY_WAIT_WALL = "wait_until_wall"
        private const val KEY_WAIT_ELAPSED = "wait_until_elapsed"
        private const val KEY_WAIT_BOOT = "wait_boot"
        private const val KEY_WAIT_LENGTH = "wait_length"

        /** The wait after the [failures]th wrong PIN in a row: 30 s, 1 min, 5 min, then 15 min each. */
        fun waitAfter(failures: Int): Long = when {
            failures <= FREE_TRIES -> 0L
            failures == FREE_TRIES + 1 -> 30_000L
            failures == FREE_TRIES + 2 -> 60_000L
            failures == FREE_TRIES + 3 -> 5 * 60_000L
            else -> 15 * 60_000L
        }

        fun isValidPin(pin: String) = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

        /** PINs anyone would try first: one digit repeated, or counting up or down (123456, 987654). */
        fun isWeakPin(pin: String): Boolean {
            val steps = pin.zipWithNext { a, b -> b - a }.toSet()
            return steps == setOf(0) || steps == setOf(1) || steps == setOf(-1)
        }

        @Volatile
        private var instance: AppLock? = null

        /** Call on the main thread: the first call starts watching the app go to the background. */
        fun get(context: Context): AppLock = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                AppLock(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE), KeystorePinMac(), SystemLockClock(app))
                    .also { lock ->
                        instance = lock
                        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_STOP -> lock.onBackground()
                                Lifecycle.Event.ON_START -> lock.onForeground()
                                else -> Unit
                            }
                        })
                    }
            }
        }
    }
}

/** Clocks for the PIN wait, replaceable in tests. */
interface LockClock {
    fun wallMs(): Long

    /** Time since the phone started; settings can't change it. */
    fun elapsedMs(): Long

    /** How many times the phone has started, or -1 if unknown. */
    fun bootCount(): Int
}

private class SystemLockClock(private val context: Context) : LockClock {
    override fun wallMs() = System.currentTimeMillis()
    override fun elapsedMs() = SystemClock.elapsedRealtime()
    override fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
}

private fun ByteArray.encode(): String = Base64.encodeToString(this, Base64.NO_WRAP)

private fun String.decode(): ByteArray? = runCatching { Base64.decode(this, Base64.NO_WRAP) }.getOrNull()

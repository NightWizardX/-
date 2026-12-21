package com.nwx.expensetracker

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.SecureDatabase
import com.nwx.expensetracker.security.AppLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Work that has to finish even if the screen that started it goes away: the app locks, or the user
 * leaves it. Saving a backup or replacing the data must not stop halfway because of that.
 */
object AppScope : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Opens the database once per process, and tells the screens when they can use it. */
internal object AppData {
    sealed interface State {
        data object Opening : State
        data object Ready : State

        /** The data can't be opened; the user chooses what happens next. Null [problem]: something unexpected. */
        data class Problem(val problem: SecureDatabase.Problem?) : State
    }

    private val _state = MutableStateFlow<State>(State.Opening)
    val state: StateFlow<State> = _state

    private var job: Job? = null

    /** Opens the database unless it is open or opening. Also "try again" after a [State.Problem]. */
    fun open(context: Context) {
        if (_state.value == State.Ready || job?.isActive == true) return
        val app = context.applicationContext
        _state.value = State.Opening
        job = AppScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                Repository.close() // after readFailed it is still open; start afresh
                tryOpen(app)
            }
        }
    }

    /**
     * A screen couldn't read from the database. If the database is what failed, the problem screen
     * takes over. False for anything else: that is a bug, not lost data. Call it on the main thread.
     */
    fun readFailed(e: Exception): Boolean {
        // "Delete all data" closes the database while the screens that are leaving may still read it.
        if (_state.value != State.Ready) return true
        if (e !is SQLiteException) return false
        Log.w("AppData", "Couldn't read the data: ${e.javaClass.simpleName}")
        _state.value = State.Problem(SecureDatabase.Problem.CANNOT_OPEN)
        return true
    }

    /**
     * "Delete all data": the database, its key, the settings and the lock. Then starts again with an
     * empty database, as after installing. The caller has already asked the user (twice).
     */
    fun deleteEverything(context: Context, lock: AppLock) {
        val app = context.applicationContext
        val previous = job
        // The screens leave before the files go.
        _state.value = State.Opening
        job = AppScope.launch {
            previous?.join()
            _state.value = withContext(Dispatchers.IO) {
                Repository.deleteEverything(app)
                lock.reset()
                app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                tryOpen(app)
            }
        }
    }

    private fun tryOpen(context: Context): State = try {
        Repository.open(context)
        State.Ready
    } catch (e: SecureDatabase.OpenException) {
        State.Problem(e.problem)
    } catch (e: Exception) {
        // E.g. the Keystore failing to make a key. Only the kind of error: never anything from the data.
        Log.w("AppData", "Couldn't open the data: ${e.javaClass.simpleName}")
        State.Problem(null)
    } catch (e: LinkageError) {
        Log.w("AppData", "Couldn't load SQLCipher: ${e.javaClass.simpleName}")
        State.Problem(SecureDatabase.Problem.APP_DAMAGED)
    }
}

package com.nwx.expensetracker

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.LocalDeviceAuth
import com.nwx.expensetracker.security.SystemDeviceAuth
import com.nwx.expensetracker.ui.AppTheme
import com.nwx.expensetracker.ui.CategoriesScreen
import com.nwx.expensetracker.ui.DashboardScreen
import com.nwx.expensetracker.ui.DataProblemScreen
import com.nwx.expensetracker.ui.EditExpenseScreen
import com.nwx.expensetracker.ui.LockScreen
import com.nwx.expensetracker.ui.OpeningScreen
import com.nwx.expensetracker.ui.PinSetupScreen
import com.nwx.expensetracker.ui.PlanEditScreen
import com.nwx.expensetracker.ui.PlanScreen
import com.nwx.expensetracker.ui.SecurityScreen
import com.nwx.expensetracker.ui.SettingsScreen
import com.nwx.expensetracker.ui.launchPicker
import com.nwx.expensetracker.ui.rememberData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class MainActivity : FragmentActivity() { // BiometricPrompt needs a FragmentActivity
    /** What the app was opened for from outside it, until the app itself shows (after the PIN) and does it. */
    private val request = mutableStateOf<Request?>(null)

    /** The day the daily budget is for. Moves on at midnight, and when the app comes back after a while. */
    private val today = mutableStateOf(LocalDate.now())

    private lateinit var lock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen() // changes the theme, so it comes first
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lock = AppLock.get(this)
        // From the icon straight to the first screen, without a blank one in between while the data
        // opens. If that takes long (encrypting the data of an old version), OpeningScreen says so.
        val started = SystemClock.uptimeMillis()
        splashScreen.setKeepOnScreenCondition {
            !lock.locked.value && AppData.state.value == AppData.State.Opening && SystemClock.uptimeMillis() - started < 1_000
        }
        // BiometricPrompt has to be made before the activity starts.
        val deviceAuth = SystemDeviceAuth(this)
        // Recent apps shows the app's icon instead of a picture of the last screen (Android 13+;
        // older versions get FLAG_SECURE while the lock is on, below).
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        protectScreen()
        // After a restart the saved screens already hold what was asked for.
        if (savedInstanceState == null) request.value = Request.from(intent)
        AppData.open(this)
        if (savedInstanceState == null) {
            // A convenience: a launcher that has trouble with it is no reason to fail.
            AppScope.launch(Dispatchers.Default) { runCatching { publishShortcuts(applicationContext) } }
        }
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalDeviceAuth provides deviceAuth) {
                    val lockSettings by lock.changes.collectAsState()
                    LaunchedEffect(lockSettings) { protectScreen() }
                    Root(lock, request, today)
                }
            }
        }
    }

    /** FLAG_SECURE: no screenshots or screen recording, and a blank picture in Recent apps. */
    private fun protectScreen() {
        val secure = lock.blockScreenshots || (Build.VERSION.SDK_INT < 33 && lock.enabled)
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onResume() {
        super.onResume()
        // The midnight timer doesn't run while the phone sleeps; catch up when the app is opened again.
        today.value = LocalDate.now()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Request.from(intent)?.let { request.value = it }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // configChanges keeps this activity alive through a dark-mode switch, so refresh the
        // status/navigation bar icon colors for the new theme.
        enableEdgeToEdge()
    }
}

private val PeriodSaver = listSaver<Period, String>(
    save = { listOf(it.type.name, it.start.toString(), it.end.toString()) },
    restore = { runCatching { Period(PeriodType.valueOf(it[0]), LocalDate.parse(it[1]), LocalDate.parse(it[2])) }.getOrNull() },
)

private const val APP_STATE = "app"
private const val EXPENSES_BEFORE_LOCK_OFFER = 3

/**
 * What covers the app, in order: the lock screen, then the database opening or failing to open. Only
 * then the app itself.
 */
@Composable
private fun Root(lock: AppLock, request: MutableState<Request?>, today: MutableState<LocalDate>) {
    val context = LocalContext.current
    val locked by lock.locked.collectAsState()
    val data by AppData.state.collectAsState()
    // The app's saved state (open screens, half-filled forms, a file picker's pending result) is
    // kept while the lock screen covers it, and comes back after the PIN.
    val holder = rememberSaveableStateHolder()

    fun deleteEverything() {
        holder.removeState(APP_STATE) // the screens of the deleted data don't come back
        AppData.deleteEverything(context, lock)
    }

    val state = data
    when {
        locked -> LockScreen(lock, onDeleteEverything = ::deleteEverything)
        state is AppData.State.Opening -> OpeningScreen()
        state is AppData.State.Problem -> DataProblemScreen(
            problem = state.problem,
            onRetry = { AppData.open(context) },
            onDeleteEverything = ::deleteEverything,
        )
        else -> holder.SaveableStateProvider(APP_STATE) {
            App(remember { Repository.get(context) }, lock, request, today, ::deleteEverything)
        }
    }
}

/** The app itself, once it is unlocked and its data is open. Carries out [request] and then clears it. */
@Composable
internal fun App(
    repo: Repository,
    lock: AppLock,
    request: MutableState<Request?>,
    today: MutableState<LocalDate>,
    onDeleteEverything: () -> Unit,
) {
    val context = LocalContext.current
    val stack = rememberSaveable(saver = BackStack.Saver) { BackStack() }
    var period by rememberSaveable(stateSaver = PeriodSaver) {
        mutableStateOf(Period.of(repo.lastPeriodType, LocalDate.now()))
    }

    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis() + 1_000)
            today.value = LocalDate.now()
        }
    }

    val slipPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) stack.open(Screen.Edit(null, LocalDate.now(), uri.toString()))
    }
    fun pickSlip() = slipPicker.launchPicker(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    LaunchedEffect(request.value) {
        when (val wanted = request.value) {
            null -> return@LaunchedEffect
            is Request.ReadSlip -> {
                // The same image shared twice opens once.
                val open = stack.places.any { (it.screen as? Screen.Edit)?.slip == wanted.uri }
                if (!open) stack.open(Screen.Edit(null, LocalDate.now(), wanted.uri))
            }
            Request.AddExpense -> {
                // A new expense that is being typed in stays, instead of another empty form on top of it.
                val top = stack.top.screen
                if (top !is Screen.Edit || top.expenseId != null) stack.open(Screen.Edit(null, LocalDate.now()))
            }
            Request.PickSlip -> pickSlip()
        }
        request.value = null
    }

    Screens(stack) { place ->
        val back = { stack.close(place) }
        when (val screen = place.screen) {
            Screen.Dashboard -> DashboardScreen(
                repo = repo,
                period = period,
                today = today.value,
                onPeriodChange = {
                    period = it
                    repo.lastPeriodType = it.type
                },
                onAdd = {
                    // When looking at a past day, new entries default to that day.
                    val date = if (period.type == PeriodType.DAY) period.start else LocalDate.now()
                    stack.open(Screen.Edit(null, date), from = place)
                },
                onSlip = ::pickSlip,
                onEdit = { stack.open(Screen.Edit(it, LocalDate.now()), from = place) },
                onSettings = { stack.open(Screen.Settings, from = place) },
                onPlan = { stack.open(Screen.PlanOverview(null), from = place) },
                onNewPlan = { stack.open(Screen.PlanEdit(null), from = place) },
            )
            is Screen.Edit -> EditExpenseScreen(
                repo = repo,
                expenseId = screen.expenseId,
                defaultDate = screen.date,
                slipUri = screen.slip,
                today = today.value,
                onDone = back,
            )
            Screen.Settings -> SettingsScreen(
                repo = repo,
                lock = lock,
                onBack = back,
                onCategories = { stack.open(Screen.Categories, from = place) },
                onPlan = { stack.open(Screen.PlanOverview(null), from = place) },
                onSecurity = { stack.open(Screen.Security, from = place) },
                onDeleteEverything = onDeleteEverything,
            )
            Screen.Categories -> CategoriesScreen(repo, onBack = back)
            Screen.Security -> SecurityScreen(lock, onBack = back, onSetPin = { stack.open(Screen.PinSetup, from = place) })
            Screen.PinSetup -> {
                val changing = remember { lock.enabled }
                // Changing the PIN asked for the current one; whoever comes back to the app has to give it again.
                if (changing) LifecycleEventEffect(Lifecycle.Event.ON_STOP) { back() }
                PinSetupScreen(
                    lock = lock,
                    title = if (changing) "ตั้ง PIN ใหม่" else "ตั้ง PIN สำหรับเปิดแอป",
                    onDone = {
                        back()
                        Toast.makeText(context, if (changing) "เปลี่ยน PIN แล้ว" else "เปิดล็อกแอปแล้ว", Toast.LENGTH_SHORT).show()
                    },
                    onCancel = back,
                )
            }
            is Screen.PlanOverview -> PlanScreen(
                repo = repo,
                planId = screen.planId,
                today = today.value,
                onBack = back,
                onEdit = { stack.open(Screen.PlanEdit(it), from = place) },
                onNewPlan = { stack.open(Screen.PlanEdit(null), from = place) },
                onOpenPlan = { stack.open(Screen.PlanOverview(it), from = place) },
            )
            is Screen.PlanEdit -> PlanEditScreen(repo, planId = screen.planId, today = today.value, onDone = back)
        }
    }

    // Asked once, when the app has shown what it is good for and there is something to protect: after the first
    // few expenses. Updated from a version without the lock, that is on the first start.
    val lockSettings by lock.changes.collectAsState()
    val notAsked = remember(lockSettings) { !lock.asked && !lock.enabled }
    val changes by repo.changes.collectAsState()
    val recorded by rememberData(0, notAsked, changes) { if (notAsked) repo.expenseCount() else 0 }
    if (notAsked && recorded >= EXPENSES_BEFORE_LOCK_OFFER && stack.top.screen == Screen.Dashboard) {
        AlertDialog(
            onDismissRequest = { lock.asked = true },
            properties = DialogProperties(dismissOnClickOutside = false),
            icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            title = { Text("ล็อกแอปด้วย PIN ไหม?") },
            text = {
                Text(
                    "ตั้ง PIN 6 หลัก (ใช้ลายนิ้วมือหรือใบหน้าได้ด้วย) กันคนที่หยิบมือถือของคุณไปเปิดดูรายจ่ายและเงินเก็บ\n\n" +
                        "เปลี่ยนใจได้ทุกเมื่อที่ ตั้งค่า > ล็อกแอปและความปลอดภัย"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    lock.asked = true
                    stack.open(Screen.PinSetup)
                }) { Text("ตั้ง PIN") }
            },
            dismissButton = { TextButton(onClick = { lock.asked = true }) { Text("ไว้ทีหลัง") } },
        )
    }
}

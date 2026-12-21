package com.nwx.expensetracker

import android.content.ContentResolver
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.IntentCompat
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
import kotlinx.coroutines.delay
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class MainActivity : FragmentActivity() { // BiometricPrompt needs a FragmentActivity
    /** A slip image shared to the app ("แชร์" → บันทึกรายจ่าย), waiting to be opened (after the PIN). */
    private val sharedSlip = mutableStateOf<String?>(null)

    /** The day the daily budget is for. Moves on at midnight, and when the app comes back after a while. */
    private val today = mutableStateOf(LocalDate.now())

    private lateinit var lock: AppLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lock = AppLock.get(this)
        // BiometricPrompt has to be made before the activity starts.
        val deviceAuth = SystemDeviceAuth(this)
        // Recent apps shows the app's icon instead of a picture of the last screen (Android 13+;
        // older versions get FLAG_SECURE while the lock is on, below).
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        protectScreen()
        // After a restart the saved screen stack already holds the shared slip.
        if (savedInstanceState == null) sharedSlip.value = slipFrom(intent)
        AppData.open(this)
        setContent {
            AppTheme {
                CompositionLocalProvider(LocalDeviceAuth provides deviceAuth) {
                    val lockSettings by lock.changes.collectAsState()
                    LaunchedEffect(lockSettings) { protectScreen() }
                    Root(lock, sharedSlip, today)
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
        slipFrom(intent)?.let { sharedSlip.value = it }
    }

    private fun slipFrom(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return null
        // Opened from Recent apps with the intent of an earlier share: that slip has been dealt with.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        // Only content:// (the sharing app grants access to that one item); a file:// path could
        // point into this app's private storage.
        return IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
            ?.toString()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // configChanges keeps this activity alive through a dark-mode switch, so refresh the
        // status/navigation bar icon colors for the new theme.
        enableEdgeToEdge()
    }
}

private sealed interface Screen {
    /** Stable string form: saved across process death and used as the transition key. */
    val route: String

    data object Dashboard : Screen {
        override val route = "dashboard"
    }

    /** [slip]: URI of a slip image to read into the new expense. */
    data class Edit(val expenseId: Long?, val date: LocalDate, val slip: String? = null) : Screen {
        override val route: String
            get() = "edit/${expenseId ?: "new"}/$date" + (slip?.let { "/slip/" + URLEncoder.encode(it, "UTF-8") } ?: "")
    }

    data object Settings : Screen {
        override val route = "settings"
    }

    data object Categories : Screen {
        override val route = "categories"
    }

    data object Security : Screen {
        override val route = "security"
    }

    /** Sets the PIN: turns the lock on, or changes the PIN (after asking for the current one). */
    data object PinSetup : Screen {
        override val route = "pin-setup"
    }

    /** A savings plan; [planId] null = the current one. */
    data class PlanOverview(val planId: Long?) : Screen {
        override val route: String get() = "plan" + (planId?.let { "/$it" } ?: "")
    }

    /** Edits plan [planId], or with null sets up a new period starting today. */
    data class PlanEdit(val planId: Long?) : Screen {
        override val route: String get() = "plan-edit/${planId ?: "new"}"
    }

    companion object {
        fun fromRoute(route: String): Screen? = when {
            route == Dashboard.route -> Dashboard
            route == Settings.route -> Settings
            route == Categories.route -> Categories
            route == Security.route -> Security
            route == PinSetup.route -> PinSetup
            route == "plan" -> PlanOverview(null)
            route.startsWith("plan/") -> route.removePrefix("plan/").toLongOrNull()?.let { PlanOverview(it) }
            route.startsWith("plan-edit/") -> PlanEdit(route.removePrefix("plan-edit/").toLongOrNull())
            route.startsWith("edit/") -> {
                val parts = route.split('/')
                runCatching {
                    val slip = if (parts.getOrNull(3) == "slip") URLDecoder.decode(parts[4], "UTF-8") else null
                    Edit(parts[1].toLongOrNull(), LocalDate.parse(parts[2]), slip)
                }.getOrNull()
            }
            else -> null
        }
    }
}

// Android may kill the app while it is in the background (e.g. while the user checks a
// receipt in another app); these savers bring back the same screen and period afterwards.
private val StackSaver = listSaver<List<Screen>, String>(
    save = { stack -> stack.map { it.route } },
    restore = { routes -> routes.mapNotNull { Screen.fromRoute(it) }.ifEmpty { listOf(Screen.Dashboard) } },
)

private val PeriodSaver = listSaver<Period, String>(
    save = { listOf(it.type.name, it.start.toString(), it.end.toString()) },
    restore = { runCatching { Period(PeriodType.valueOf(it[0]), LocalDate.parse(it[1]), LocalDate.parse(it[2])) }.getOrNull() },
)

private const val APP_STATE = "app"

/**
 * What covers the app, in order: the lock screen, then the database opening or failing to open. Only
 * then the app itself.
 */
@Composable
private fun Root(lock: AppLock, sharedSlip: MutableState<String?>, today: MutableState<LocalDate>) {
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
        else -> holder.SaveableStateProvider(APP_STATE) { App(sharedSlip, today, lock, ::deleteEverything) }
    }
}

@Composable
private fun App(
    sharedSlip: MutableState<String?>,
    todayState: MutableState<LocalDate>,
    lock: AppLock,
    onDeleteEverything: () -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    var stack by rememberSaveable(stateSaver = StackSaver) { mutableStateOf(listOf<Screen>(Screen.Dashboard)) }
    var period by rememberSaveable(stateSaver = PeriodSaver) {
        mutableStateOf(Period.of(repo.lastPeriodType, LocalDate.now()))
    }
    val dashboardListState = rememberLazyListState()
    val today = todayState.value

    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis() + 1_000)
            todayState.value = LocalDate.now()
        }
    }

    fun push(screen: Screen) {
        stack = stack + screen
    }

    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }

    BackHandler(enabled = stack.size > 1) { pop() }

    val slip = sharedSlip.value
    LaunchedEffect(slip) {
        if (slip != null) {
            // The same image shared twice opens once.
            if (stack.none { it is Screen.Edit && it.slip == slip }) push(Screen.Edit(null, LocalDate.now(), slip))
            sharedSlip.value = null
        }
    }

    // Slide screens in from the right when going forward, back to the right when going back.
    AnimatedContent(
        targetState = stack,
        contentKey = { it.last().route },
        transitionSpec = {
            val forward = targetState.size >= initialState.size
            if (forward) {
                ((slideInHorizontally(tween(320)) { it } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { -it / 4 } + fadeOut(tween(320))))
                    .apply { targetContentZIndex = 1f }
            } else {
                ((slideInHorizontally(tween(320)) { -it / 4 } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(320)) { it } + fadeOut(tween(320))))
                    .apply { targetContentZIndex = -1f }
            }
        },
        label = "nav",
    ) { s ->
        when (val screen = s.last()) {
            Screen.Dashboard -> DashboardScreen(
                repo = repo,
                period = period,
                today = today,
                listState = dashboardListState,
                onPeriodChange = {
                    period = it
                    repo.lastPeriodType = it.type
                },
                onAdd = {
                    // When looking at a past day, new entries default to that day.
                    val date = if (period.type == PeriodType.DAY) period.start else LocalDate.now()
                    push(Screen.Edit(null, date))
                },
                onSlip = { push(Screen.Edit(null, LocalDate.now(), it.toString())) },
                onEdit = { push(Screen.Edit(it, LocalDate.now())) },
                onSettings = { push(Screen.Settings) },
                onPlan = { push(Screen.PlanOverview(null)) },
                onNewPlan = { push(Screen.PlanEdit(null)) },
            )
            is Screen.Edit -> key(screen) {
                EditExpenseScreen(
                    repo = repo,
                    expenseId = screen.expenseId,
                    defaultDate = screen.date,
                    slipUri = screen.slip,
                    today = today,
                    onDone = ::pop,
                )
            }
            Screen.Settings -> SettingsScreen(
                repo = repo,
                lock = lock,
                onBack = ::pop,
                onCategories = { push(Screen.Categories) },
                onPlan = { push(Screen.PlanOverview(null)) },
                onSecurity = { push(Screen.Security) },
                onDeleteEverything = onDeleteEverything,
            )
            Screen.Categories -> CategoriesScreen(repo, onBack = ::pop)
            Screen.Security -> SecurityScreen(lock, onBack = ::pop, onSetPin = { push(Screen.PinSetup) })
            Screen.PinSetup -> {
                val changing = remember { lock.enabled }
                // Changing the PIN asked for the current one; whoever comes back to the app has to give it again.
                if (changing) LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pop() }
                PinSetupScreen(
                    lock = lock,
                    title = if (changing) "ตั้ง PIN ใหม่" else "ตั้ง PIN สำหรับเปิดแอป",
                    onDone = {
                        pop()
                        Toast.makeText(context, if (changing) "เปลี่ยน PIN แล้ว" else "เปิดล็อกแอปแล้ว", Toast.LENGTH_SHORT).show()
                    },
                    onCancel = ::pop,
                )
            }
            is Screen.PlanOverview -> PlanScreen(
                repo = repo,
                planId = screen.planId,
                today = today,
                onBack = ::pop,
                onEdit = { push(Screen.PlanEdit(it)) },
                onNewPlan = { push(Screen.PlanEdit(null)) },
                onOpenPlan = { push(Screen.PlanOverview(it)) },
            )
            is Screen.PlanEdit -> key(screen) {
                PlanEditScreen(repo, planId = screen.planId, today = today, onDone = ::pop)
            }
        }
    }

    // Asked once, on the first start after installing or updating to the version with the lock.
    val lockSettings by lock.changes.collectAsState()
    val askAboutLock = remember(lockSettings) { !lock.asked && !lock.enabled }
    if (askAboutLock && stack.last() == Screen.Dashboard) {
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
                    push(Screen.PinSetup)
                }) { Text("ตั้ง PIN") }
            },
            dismissButton = { TextButton(onClick = { lock.asked = true }) { Text("ไว้ทีหลัง") } },
        )
    }
}

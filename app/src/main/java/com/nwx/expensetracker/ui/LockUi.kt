package com.nwx.expensetracker.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.LocalDeviceAuth
import com.nwx.expensetracker.security.ScreenLock
import com.nwx.expensetracker.security.deviceIsSecure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Six dots and a number pad. The app's own keys, not the keyboard: keyboards may learn or send what
 * is typed, and a PIN shouldn't go through them.
 */
@Composable
fun PinPad(
    title: String,
    message: String?,
    isError: Boolean,
    enabled: Boolean,
    onComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBiometric: (() -> Unit)? = null,
    footer: @Composable () -> Unit = {},
) {
    var digits by remember { mutableStateOf("") }
    val haptics = LocalHapticFeedback.current

    fun press(d: Char) {
        if (!enabled || digits.length >= AppLock.PIN_LENGTH) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        digits += d
        if (digits.length == AppLock.PIN_LENGTH) {
            val pin = digits
            digits = ""
            onComplete(pin)
        }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.semantics { contentDescription = "ใส่แล้ว ${digits.length} จาก ${AppLock.PIN_LENGTH} หลัก" },
        ) {
            repeat(AppLock.PIN_LENGTH) { i ->
                val filled = i < digits.length
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (filled) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            message.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(8.dp))
        val rows = listOf("123", "456", "789")
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { d -> PinKey(d.toString(), enabled) { press(d) } }
            }
            Spacer(Modifier.height(14.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBiometric != null) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .clickable(onClickLabel = "ปลดล็อกด้วยลายนิ้วมือหรือใบหน้า", onClick = onBiometric),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Face, contentDescription = "ลายนิ้วมือหรือใบหน้า", tint = MaterialTheme.colorScheme.primary)
                }
            } else {
                Spacer(Modifier.size(72.dp))
            }
            PinKey("0", enabled) { press('0') }
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .clickable(enabled = digits.isNotEmpty(), onClickLabel = "ลบตัวเลข") { digits = digits.dropLast(1) },
                contentAlignment = Alignment.Center,
            ) {
                Text("⌫", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { contentDescription = "ลบ" })
            }
        }
        Spacer(Modifier.height(12.dp))
        footer()
    }
}

@Composable
private fun PinKey(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.headlineSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
    }
}

private fun waitText(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** What a wrong PIN tells the user (a wait that starts shows its own countdown instead). */
private fun wrongPinMessage(r: AppLock.Result.Wrong): String = when {
    r.waitMs <= 0 && r.triesLeft in 1..2 -> "PIN ไม่ถูกต้อง ผิดอีก ${r.triesLeft} ครั้งจะต้องรอก่อนลองใหม่"
    else -> "PIN ไม่ถูกต้อง"
}

/**
 * Checks PINs typed on a [PinPad] against [lock], including the waits after wrong ones. [onUnlocked]
 * runs once the PIN (or fingerprint) is right.
 */
@Composable
private fun PinCheck(
    lock: AppLock,
    title: String,
    biometricTitle: String,
    autoBiometric: Boolean,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    val auth = LocalDeviceAuth.current
    val canBiometric = remember { lock.biometricEnabled && auth?.biometricAvailable() == true }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var waitMs by remember { mutableLongStateOf(lock.waitRemainingMs()) }

    LaunchedEffect(waitMs > 0) {
        if (waitMs <= 0) return@LaunchedEffect
        while (waitMs > 0) {
            delay(1_000)
            waitMs = lock.waitRemainingMs()
        }
        message = "ลองใส่ PIN ได้อีกครั้งแล้ว"
        isError = false
    }

    fun askBiometric() {
        auth?.askBiometric(biometricTitle) { ok ->
            if (ok) {
                lock.unlockWithBiometric()
                onUnlocked()
            }
        }
    }
    LaunchedEffect(Unit) { if (canBiometric && autoBiometric) askBiometric() }

    PinPad(
        title = title,
        message = if (waitMs > 0) "ใส่ PIN ผิดหลายครั้ง ลองใหม่ได้ในอีก ${waitText(waitMs)}" else message,
        isError = isError || waitMs > 0,
        enabled = !checking && waitMs <= 0,
        onBiometric = if (canBiometric) ::askBiometric else null,
        modifier = modifier,
        footer = footer,
        onComplete = { pin ->
            checking = true
            scope.launch {
                // The Keystore (maybe a secure element) is slow: not on the main thread.
                val result = withContext(Dispatchers.Default) { lock.tryPin(pin) }
                checking = false
                when (result) {
                    AppLock.Result.Unlocked -> onUnlocked()
                    is AppLock.Result.Wrong -> {
                        message = wrongPinMessage(result)
                        isError = true
                        waitMs = result.waitMs
                    }
                    is AppLock.Result.Wait -> waitMs = result.ms
                    AppLock.Result.Unavailable -> {
                        message = "ตรวจ PIN ไม่ได้ในตอนนี้ ลองอีกครั้ง หรือตั้งใหม่จาก \"ลืม PIN?\" ที่หน้าล็อก"
                        isError = true
                    }
                }
            }
        },
    )
}

/**
 * Covers the whole app until the PIN or fingerprint is given. "Forgot PIN" asks for the phone's own
 * screen lock and then for a new PIN, and only saving that PIN opens the app. Where the screen lock
 * can't be asked for, the only other way on is [onDeleteEverything].
 */
@Composable
fun LockScreen(lock: AppLock, onDeleteEverything: () -> Unit) {
    val context = LocalContext.current
    val auth = LocalDeviceAuth.current

    /** The phone's screen lock was given. Not saved, and gone once the app is left: whoever comes back has to give it again. */
    var choosingPin by remember { mutableStateOf(false) }

    /** Why the phone's screen lock can't be asked for. */
    var cantConfirm by remember { mutableStateOf<ScreenLock?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { choosingPin = false }

    fun forgotPin() {
        val screenLock = auth?.screenLock() ?: ScreenLock.NONE
        // The app promises that only its PIN opens it, unless fingerprint or face unlock was turned on.
        if (screenLock == ScreenLock.ONLY || (screenLock == ScreenLock.OR_BIOMETRIC && lock.biometricEnabled)) {
            auth?.askScreenLock("ยืนยันว่าเป็นเจ้าของเครื่อง", "ใช้รหัสล็อกหน้าจอของเครื่องนี้ แล้วตั้ง PIN ของแอปใหม่") { ok ->
                choosingPin = ok
            }
        } else {
            cantConfirm = screenLock
        }
    }

    // Back leaves the app (to the home screen) rather than past the lock.
    BackHandler { if (choosingPin) choosingPin = false else (context as? Activity)?.moveTaskToBack(true) }

    if (choosingPin) {
        // Saving the PIN unlocks the app, which takes this screen away.
        PinSetupScreen(lock, title = "ตั้ง PIN ใหม่", onDone = {}, onCancel = { choosingPin = false })
    } else {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                PinCheck(
                    lock = lock,
                    title = "ใส่ PIN เพื่อเปิดบันทึกรายจ่าย",
                    biometricTitle = "ปลดล็อกบันทึกรายจ่าย",
                    autoBiometric = true,
                    onUnlocked = {},
                    footer = { TextButton(onClick = ::forgotPin) { Text("ลืม PIN?") } },
                )
            }
        }
    }

    cantConfirm?.let { reason ->
        CantConfirmDialog(
            hasScreenLock = reason != ScreenLock.NONE,
            onDelete = {
                cantConfirm = null
                confirmDelete = true
            },
            onDismiss = { cantConfirm = null },
        )
    }
    if (confirmDelete) {
        DeleteEverythingDialog(
            onConfirm = {
                confirmDelete = false
                onDeleteEverything()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Why "forgot PIN" can't go on with the phone's screen lock, and what the user can do. */
@Composable
private fun CantConfirmDialog(hasScreenLock: Boolean, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val deleteButton = @Composable {
        TextButton(onClick = onDelete) { Text("ลบข้อมูลทั้งหมด", color = MaterialTheme.colorScheme.error) }
    }
    val cancelButton = @Composable { TextButton(onClick = onDismiss) { Text("ยกเลิก") } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ลืม PIN") },
        text = {
            Text(
                if (hasScreenLock) {
                    "Android รุ่นนี้รับลายนิ้วมือหรือใบหน้าที่ลงทะเบียนไว้แทนรหัสล็อกหน้าจอได้ " +
                        "แต่คุณไม่ได้เปิดให้ใช้ปลดล็อกแอปนี้ แอปจึงต้องแน่ใจก่อนว่าเป็นคุณ\n\n" +
                        "1. เปิดการตั้งค่าของเครื่อง ลบลายนิ้วมือและใบหน้าที่ลงทะเบียนไว้ (ต้องใช้รหัสล็อกหน้าจอ)\n" +
                        "2. กลับมากด \"ลืม PIN?\" อีกครั้ง\n\n" +
                        "ตั้ง PIN ใหม่แล้วเพิ่มลายนิ้วมือกลับได้ หรือลบข้อมูลทั้งหมดในแอป แล้วกู้จากไฟล์สำรอง ถ้าเคยสร้างไว้"
                } else {
                    "เครื่องนี้ไม่ได้ตั้งรหัสล็อกหน้าจอ จึงใช้ยืนยันตัวตนแทน PIN ไม่ได้\n\n" +
                        "ถ้าจำ PIN ไม่ได้จริง ๆ ต้องลบข้อมูลทั้งหมดในแอปแล้วเริ่มใหม่ " +
                        "จากนั้นกู้ข้อมูลจากไฟล์สำรองแบบเข้ารหัสได้ ถ้าเคยสร้างไว้"
                },
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            if (hasScreenLock) {
                TextButton(onClick = {
                    onDismiss()
                    openSecuritySettings(context)
                }) { Text("เปิดการตั้งค่า") }
            } else {
                deleteButton()
            }
        },
        dismissButton = {
            if (hasScreenLock) deleteButton()
            cancelButton()
        },
    )
}

private fun openSecuritySettings(context: Context) {
    // Every phone has the main settings page, but not always this one.
    runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}

/** The last question before every record, plan and setting is gone. */
@Composable
fun DeleteEverythingDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ลบข้อมูลทั้งหมดถาวร?") },
        text = {
            Text(
                "รายจ่าย แผนเก็บเงิน บิล เงินเข้า หมวดหมู่ และการตั้งค่าทั้งหมดในเครื่องนี้จะถูกลบ " +
                    "พร้อมกุญแจเข้ารหัส จึงกู้คืนไม่ได้ ยกเว้นจากไฟล์สำรองที่สร้างไว้ก่อน"
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("ลบทั้งหมด", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}

/**
 * Sets a new PIN: typed twice, and not one anyone would guess first. [onDone] runs once it is saved
 * (the lock is then on).
 */
@Composable
fun PinSetupScreen(lock: AppLock, title: String, onDone: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val secureDevice = remember { deviceIsSecure(context) }

    BackHandler(enabled = first != null) {
        first = null
        message = null
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            PinPad(
                title = if (first == null) title else "ใส่ PIN เดิมอีกครั้ง",
                message = message ?: if (first == null) "6 หลัก ใช้เปิดแอปนี้ ไม่ต้องตรงกับรหัสล็อกเครื่อง" else null,
                isError = isError,
                enabled = !saving,
                onComplete = { pin ->
                    val chosen = first
                    when {
                        chosen == null && AppLock.isWeakPin(pin) -> {
                            message = "PIN นี้เดาง่ายเกินไป ลองตัวเลขอื่น"
                            isError = true
                        }
                        chosen == null -> {
                            first = pin
                            message = null
                            isError = false
                        }
                        pin != chosen -> {
                            first = null
                            message = "PIN สองครั้งไม่ตรงกัน เริ่มใหม่อีกครั้ง"
                            isError = true
                        }
                        else -> {
                            saving = true
                            scope.launch {
                                // The Keystore makes the PIN's key; it can fail on a broken phone.
                                val saved = withContext(Dispatchers.Default) { runCatching { lock.setPin(pin) }.isSuccess }
                                saving = false
                                if (saved) {
                                    onDone()
                                } else {
                                    first = null
                                    message = "ตั้ง PIN ไม่สำเร็จ ลองอีกครั้ง"
                                    isError = true
                                }
                            }
                        }
                    }
                },
                footer = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (secureDevice) {
                                "ถ้าลืม PIN ยืนยันด้วยรหัสล็อกหน้าจอของเครื่องแล้วตั้งใหม่ได้"
                            } else {
                                "เครื่องนี้ยังไม่ได้ตั้งรหัสล็อกหน้าจอ ถ้าลืม PIN จะต้องลบข้อมูลแล้วกู้จากไฟล์สำรอง"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 320.dp),
                        )
                        TextButton(onClick = onCancel) { Text("ยกเลิก") }
                    }
                },
            )
        }
    }
}

/**
 * Before an action that shows or removes all the data (export, turning the lock off, a new PIN,
 * deleting everything): with the lock on, the PIN or fingerprint is asked again first. Without a
 * lock the action runs straight away, since anyone holding the phone can open the app anyway.
 */
@Composable
fun rememberReauth(lock: AppLock): (reason: String, action: () -> Unit) -> Unit {
    var request by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    request?.let { (reason, action) ->
        Dialog(onDismissRequest = { request = null }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
                PinCheck(
                    lock = lock,
                    title = reason,
                    biometricTitle = reason,
                    autoBiometric = true,
                    onUnlocked = {
                        request = null
                        action()
                    },
                    footer = { TextButton(onClick = { request = null }) { Text("ยกเลิก") } },
                )
            }
        }
    }
    return remember(lock) {
        { reason, action -> if (lock.enabled) request = reason to action else action() }
    }
}

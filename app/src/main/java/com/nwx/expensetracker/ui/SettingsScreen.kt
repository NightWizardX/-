package com.nwx.expensetracker.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nwx.expensetracker.AppScope
import com.nwx.expensetracker.R
import com.nwx.expensetracker.data.Backup
import com.nwx.expensetracker.data.BackupContentException
import com.nwx.expensetracker.data.BackupCrypto
import com.nwx.expensetracker.data.CsvImport
import com.nwx.expensetracker.data.Documents
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.TIME_FORMAT
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.TooLargeException
import com.nwx.expensetracker.security.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate

@Composable
fun SettingsScreen(
    repo: Repository,
    lock: AppLock,
    onBack: () -> Unit,
    onCategories: () -> Unit,
    onPlan: () -> Unit,
    onSecurity: () -> Unit,
    onDeleteEverything: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val version by repo.changes.collectAsState()
    val lastBackup = remember(version) { repo.lastBackup }
    val lockVersion by lock.changes.collectAsState()
    val lockEnabled = remember(lockVersion) { lock.enabled }
    val reauth = rememberReauth(lock)
    val scope = rememberCoroutineScope()
    val savedBudget by rememberData<Long?>(null, version) { repo.monthlyBudget }
    var editBudget by rememberSaveable { mutableStateOf(false) }
    val budgetField = rememberTextFieldState()

    // Saved, not just remembered: the app may lock, or Android may close it, while a file picker is open.
    /** A new, still empty backup file, waiting for its password. */
    var backupTarget by rememberSaveable { mutableStateOf<String?>(null) }

    /** A backup file to restore, waiting for its password. */
    var restoreSource by rememberSaveable { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    /** A backup that opened and checked out, waiting for "replace my data?". */
    var opened by remember { mutableStateOf<Backup?>(null) }

    /** What is being done right now (the password is being stretched, a file written...). */
    var working by remember { mutableStateOf<String?>(null) }
    var confirmCsv by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    // The file work runs in AppScope: locking the app or leaving it must not stop it halfway.
    fun toast(message: String) = Toast.makeText(app, message, Toast.LENGTH_LONG).show()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = ByteArrayOutputStream()
                    val count = repo.exportCsv(csv)
                    Documents.write(app, uri, csv.toByteArray())
                    count
                }.onFailure { Documents.deleteIfEmpty(app, uri) }
                    .fold({ "ส่งออก $it รายการเรียบร้อย" }, { "ส่งออกไม่สำเร็จ เขียนไฟล์ไม่ได้ ลองเลือกที่เก็บอื่น" })
            }
            toast(msg)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching { Documents.open(app, uri).use { repo.importCsv(it) } }.fold(::importResult) { e ->
                    if (e is TooLargeException) {
                        "ไฟล์ใหญ่เกินไป (สูงสุด ${e.maxBytes / 1_000_000} MB) จึงไม่ได้นำเข้า"
                    } else {
                        "นำเข้าไม่สำเร็จ ข้อมูลเดิมยังอยู่ครบ ลองอีกครั้ง"
                    }
                }
            }
            toast(msg)
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) backupTarget = uri.toString()
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            passwordError = null
            restoreSource = uri.toString()
        }
    }

    val scroll = rememberScrollState()
    AppScreen(title = "ตั้งค่า", onBack = onBack, scrolled = { scroll.canScrollBackward }) { bars ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(contentPadding(bars)),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            RowGroup("วางแผนการใช้เงิน") {
                action("แผนเก็บเงินรายวัน", "ใส่เงินที่มี บิล และเงินที่อยากเก็บ แล้วแอปจะบอกทุกวันว่าใช้ได้อีกเท่าไร", "🎯", onClick = onPlan)
                action(
                    title = "งบต่อเดือน",
                    summary = when (val budget = savedBudget) {
                        null -> "" // still being read
                        0L -> "ยังไม่ได้ตั้ง"
                        else -> "${Money.format(budget)} ต่อเดือน · แสดงเมื่อไม่มีแผนเก็บเงิน"
                    },
                    emoji = "💰",
                ) {
                    savedBudget?.let {
                        budgetField.setTextAndPlaceCursorAtEnd(if (it > 0) Money.input(it) else "")
                        editBudget = true
                    }
                }
                action("จัดการหมวดหมู่", "เพิ่ม แก้ไข หรือซ่อนหมวดหมู่รายจ่าย", "🏷️", onClick = onCategories)
            }

            RowGroup("ความปลอดภัย") {
                action(
                    title = "ล็อกแอปและความปลอดภัย",
                    summary = if (lockEnabled) "ล็อกแอปเปิดอยู่" else "ล็อกแอปยังปิดอยู่ ตั้ง PIN ลายนิ้วมือ หรือห้ามจับภาพหน้าจอได้ที่นี่",
                    emoji = "🔒",
                    onClick = onSecurity,
                )
            }

            RowGroup(
                "ไฟล์สำรองแบบเข้ารหัส",
                note = "ข้อมูลอยู่ในเครื่องนี้เท่านั้น และไม่ถูกสำรองขึ้นคลาวด์อัตโนมัติ สร้างไฟล์สำรองเก็บไว้เป็นระยะ " +
                    "(เช่นใน Google Drive) ไฟล์มีทุกอย่างและเข้ารหัสด้วยรหัสผ่านที่คุณตั้ง ใช้ย้ายไปเครื่องใหม่หรือกู้ข้อมูลได้",
            ) {
                action(
                    title = "สร้างไฟล์สำรอง",
                    summary = lastBackup?.let { "สร้างล่าสุดเมื่อ ${ThaiDate.long(it)}" } ?: "ยังไม่เคยสร้างในเครื่องนี้",
                    emoji = "🔐",
                ) {
                    reauth("ใส่ PIN ก่อนสร้างไฟล์สำรอง") {
                        backupLauncher.launchPicker(context, "expenses-${LocalDate.now()}.$BACKUP_EXTENSION")
                    }
                }
                action("กู้จากไฟล์สำรอง", "แทนที่ข้อมูลในเครื่องนี้ด้วยข้อมูลในไฟล์", "♻️") {
                    restoreLauncher.launchPicker(context, arrayOf("*/*"))
                }
            }

            RowGroup("ไฟล์ CSV", note = "ไฟล์ CSV มีเฉพาะรายจ่าย และไม่เข้ารหัส ใครได้ไฟล์ไปก็อ่านได้") {
                action("ส่งออก CSV", "สำหรับเปิดใน Excel หรือ Google Sheets", "📤") {
                    reauth("ใส่ PIN ก่อนส่งออก") { confirmCsv = true }
                }
                action("นำเข้า CSV", "จากไฟล์ที่ส่งออกไว้ ข้ามรายการที่ซ้ำ", "📥") {
                    importLauncher.launchPicker(
                        context,
                        arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"),
                    )
                }
            }

            RowGroup(title = null) {
                action(
                    title = "ลบข้อมูลทั้งหมด",
                    summary = "ลบทุกอย่างของแอปนี้ออกจากเครื่อง รวมถึงกุญแจเข้ารหัส เช่น ก่อนขายหรือส่งต่อเครื่อง",
                    emoji = "🗑️",
                    danger = true,
                ) { reauth("ใส่ PIN ก่อนลบข้อมูล") { confirmDelete = true } }
            }

            Text(
                "${stringResource(R.string.app_name)} ${remember { versionName(context) }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // Only one dialog at a time; while work is under way, only the progress.
    val busy = working
    when {
        busy != null -> WorkingDialog(busy)

        backupTarget != null -> {
            val target = Uri.parse(backupTarget)
            BackupPasswordDialog(
                creating = true,
                error = null,
                onConfirm = { password ->
                    // The file is no longer waiting: this dialog must not come back for it after the app
                    // has been locked or closed, by which time the backup may be in it.
                    backupTarget = null
                    working = "กำลังสร้างไฟล์สำรอง…"
                    AppScope.launch {
                        var expenses = 0
                        val written = withContext(Dispatchers.IO) {
                            runCatching {
                                // Ready before the file is touched: it may be an older backup that the user is replacing.
                                val backup = repo.createBackup(password)
                                expenses = backup.expenseCount
                                Documents.write(app, target, backup.bytes).also { repo.lastBackup = LocalDate.now() }
                            }.onFailure { Documents.deleteIfEmpty(app, target) }
                        }
                        password.fill('\u0000')
                        working = null
                        toast(
                            when (written.getOrNull()) {
                                true -> "สร้างไฟล์สำรองแล้ว (รายจ่าย $expenses รายการ) จำรหัสผ่านไว้ให้ดี ลืมแล้วเปิดไฟล์ไม่ได้"
                                false -> "สร้างไฟล์สำรองแล้ว (รายจ่าย $expenses รายการ) แต่ยังอ่านกลับมาตรวจไม่ได้ " +
                                    "ลองเปิดด้วย \"กู้จากไฟล์สำรอง\" ดูก่อน แอปจะไม่แทนที่ข้อมูลจนกว่าคุณจะยืนยัน"
                                null -> "สร้างไฟล์สำรองไม่สำเร็จ ลองเลือกที่เก็บอื่น"
                            }
                        )
                    }
                },
                onDismiss = {
                    backupTarget = null
                    // The picker has already made the file; it would stay behind, empty.
                    AppScope.launch(Dispatchers.IO) { Documents.deleteIfEmpty(app, target) }
                },
            )
        }

        restoreSource != null -> {
            val source = Uri.parse(restoreSource)
            BackupPasswordDialog(
                creating = false,
                error = passwordError,
                onConfirm = { password ->
                    working = "กำลังเปิดไฟล์สำรอง…"
                    passwordError = null
                    AppScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { Documents.open(app, source).use { repo.readBackup(it, password) } }
                        }
                        password.fill('\u0000')
                        working = null
                        result.fold(
                            {
                                restoreSource = null
                                opened = it
                            },
                            { e ->
                                if (e is BackupCrypto.WrongPasswordException) {
                                    passwordError = "รหัสผ่านไม่ถูกต้อง หรือไฟล์ถูกแก้ไขหลังสร้าง"
                                } else {
                                    restoreSource = null
                                    toast(restoreProblem(e))
                                }
                            },
                        )
                    }
                },
                onDismiss = {
                    restoreSource = null
                    passwordError = null
                },
            )
        }

        opened != null -> {
            val backup = opened!!
            AlertDialog(
                onDismissRequest = { opened = null },
                title = { Text("แทนที่ข้อมูลในเครื่องด้วยไฟล์สำรอง?") },
                text = {
                    Text(
                        buildString {
                            backup.created?.let {
                                append("ไฟล์นี้สร้างเมื่อ ${ThaiDate.long(it.toLocalDate())} เวลา ${it.format(TIME_FORMAT)} น.\n")
                            }
                            append("มีรายจ่าย ${backup.expenseCount} รายการ และแผนเก็บเงิน ${backup.planCount} แผน\n\n")
                            append(
                                "ข้อมูลทุกอย่างที่อยู่ในเครื่องตอนนี้จะถูกแทนที่ด้วยข้อมูลในไฟล์ " +
                                    "สิ่งที่บันทึกหลังวันที่สร้างไฟล์จะหายไป"
                            )
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        working = "กำลังกู้ข้อมูล…"
                        AppScope.launch {
                            val result = withContext(Dispatchers.IO) { runCatching { repo.restoreBackup(backup) } }
                            working = null
                            opened = null
                            toast(result.fold({ "กู้ข้อมูลจากไฟล์สำรองแล้ว" }, { "กู้ข้อมูลไม่สำเร็จ ข้อมูลเดิมยังอยู่ครบ" }))
                        }
                    }) { Text("แทนที่ข้อมูล", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { opened = null }) { Text("ยกเลิก") } },
            )
        }

        editBudget -> BudgetDialog(
            field = budgetField,
            onSave = { budget ->
                scope.launch {
                    val saved = trySave { repo.monthlyBudget = budget }
                    if (saved) editBudget = false
                    val message = when {
                        !saved -> SAVE_FAILED
                        budget > 0 -> "ตั้งงบ ${Money.format(budget)}/เดือน แล้ว"
                        else -> "ปิดงบต่อเดือนแล้ว"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { editBudget = false },
        )

        confirmCsv -> AlertDialog(
            onDismissRequest = { confirmCsv = false },
            title = { Text("ส่งออกเป็น CSV?") },
            text = {
                Text(
                    "ไฟล์ CSV ไม่เข้ารหัส ใครได้ไฟล์ไปก็อ่านรายจ่าย ยอดเงิน และบันทึกช่วยจำได้ทั้งหมด\n\n" +
                        "ถ้าต้องการเก็บไว้สำรอง ใช้ \"สร้างไฟล์สำรอง\" ซึ่งเข้ารหัสด้วยรหัสผ่านแทน"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmCsv = false
                    exportLauncher.launchPicker(context, "expenses-${LocalDate.now()}.csv")
                }) { Text("ส่งออก CSV") }
            },
            dismissButton = { TextButton(onClick = { confirmCsv = false }) { Text("ยกเลิก") } },
        )

        confirmDelete -> DeleteEverythingDialog(
            onConfirm = {
                confirmDelete = false
                onDeleteEverything()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

private fun versionName(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** [field] is the caller's: the dialog's own state would not outlive the app being locked. */
@Composable
private fun BudgetDialog(field: TextFieldState, onSave: (Long) -> Unit, onDismiss: () -> Unit) {
    // Only an empty field turns the budget off; a typo like "5000.." must not.
    val budget = moneyOrNothing(field)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("งบต่อเดือน") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("แสดงในสรุปรายเดือนและรายปี (งบ × 12) ตอนที่ไม่มีแผนเก็บเงิน เพราะแผนมีงบของแต่ละวันอยู่แล้ว เว้นว่าง = ไม่ใช้งบ")
                OutlinedTextField(
                    state = field,
                    inputTransformation = MoneyInput,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    prefix = { Text("฿ ") },
                    isError = budget == null,
                    supportingText = if (budget == null) { { Text("จำนวนเงินไม่ถูกต้อง") } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    onKeyboardAction = { budget?.let(onSave) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
            }
        },
        confirmButton = { TextButton(enabled = budget != null, onClick = { budget?.let(onSave) }) { Text("บันทึก") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}

/** File name extension of encrypted backups. */
private const val BACKUP_EXTENSION = "etbackup"

private fun importResult(r: CsvImport): String =
    if (r.added == 0 && r.duplicates == 0) {
        "ไม่พบรายจ่ายที่อ่านได้ในไฟล์นี้ ใช้ไฟล์ CSV ที่ส่งออกจากแอปนี้"
    } else {
        listOfNotNull(
            "นำเข้า ${r.added} รายการใหม่",
            "ข้ามรายการซ้ำ ${r.duplicates} รายการ".takeIf { r.duplicates > 0 },
            "อ่านไม่ได้ ${r.unreadable} แถว (วันที่หรือยอดเงินไม่ถูกรูปแบบ)".takeIf { r.unreadable > 0 },
        ).joinToString(" · ")
    }

/** What to tell the user when a backup file can't be restored (other than a wrong password). */
private fun restoreProblem(e: Throwable): String = when {
    e is BackupCrypto.NotABackupException -> "ไฟล์นี้ไม่ใช่ไฟล์สำรองของแอปนี้"
    e is BackupCrypto.NewerFormatException || (e is BackupContentException && e.newer) ->
        "ไฟล์นี้มาจากแอปเวอร์ชันใหม่กว่า อัปเดตแอปก่อนแล้วลองอีกครั้ง"
    e is BackupContentException -> "ข้อมูลในไฟล์สำรองไม่ถูกต้อง จึงไม่ได้กู้ ข้อมูลเดิมยังอยู่ครบ"
    else -> "อ่านไฟล์ไม่ได้"
}

/**
 * The password of a backup file: set (twice) for a new one, or typed to open one. The password goes
 * out as a CharArray that the caller wipes once it is used.
 */
@Composable
private fun BackupPasswordDialog(creating: Boolean, error: String?, onConfirm: (CharArray) -> Unit, onDismiss: () -> Unit) {
    // Only remembered, never in the saved state: Android keeps that outside the app.
    val password = remember { TextFieldState() }
    val again = remember { TextFieldState() }
    var visible by remember { mutableStateOf(false) }
    val length = password.text.length
    val tooShort = length < BackupCrypto.MIN_PASSWORD_LENGTH
    val same = password.text.contentEquals(again.text)
    val canConfirm = if (creating) !tooShort && same else length > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        // A tap beside a new backup's dialog would throw away the file just made.
        properties = DialogProperties(dismissOnClickOutside = !creating),
        title = { Text(if (creating) "ตั้งรหัสผ่านไฟล์สำรอง" else "ใส่รหัสผ่านไฟล์สำรอง") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (creating) {
                    Text(
                        "ใช้เปิดไฟล์นี้ตอนกู้ข้อมูล อย่างน้อย ${BackupCrypto.MIN_PASSWORD_LENGTH} ตัวอักษร " +
                            "ไม่ต้องตรงกับ PIN ถ้าลืมรหัสผ่าน จะไม่มีใครเปิดไฟล์นี้ได้ รวมถึงผู้พัฒนาแอป",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                PasswordField(
                    state = password,
                    label = "รหัสผ่าน",
                    visible = visible,
                    error = error ?: if (creating && length > 0 && tooShort) {
                        "ยังสั้นไป ($length/${BackupCrypto.MIN_PASSWORD_LENGTH})"
                    } else {
                        null
                    },
                )
                if (creating) {
                    PasswordField(
                        state = again,
                        label = "ใส่รหัสผ่านอีกครั้ง",
                        visible = visible,
                        error = if (again.text.isNotEmpty() && !same) "รหัสผ่านสองช่องไม่ตรงกัน" else null,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.toggleable(value = visible, role = Role.Checkbox, onValueChange = { visible = it }),
                ) {
                    Checkbox(checked = visible, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text("แสดงรหัสผ่าน")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canConfirm, onClick = {
                val typed = password.text
                val chars = CharArray(typed.length) { typed[it] }
                password.clearText()
                again.clearText()
                onConfirm(chars)
            }) { Text(if (creating) "สร้างไฟล์" else "เปิดไฟล์") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}

@Composable
private fun PasswordField(state: TextFieldState, label: String, visible: Boolean, error: String?) {
    // Asks for a password keyboard: no suggestions, nothing learned from what is typed. No copying either.
    OutlinedSecureTextField(
        state = state,
        inputTransformation = InputTransformation.maxLengthReject(MAX_PASSWORD_LENGTH),
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        modifier = Modifier.fillMaxWidth(),
    )
}

private const val MAX_PASSWORD_LENGTH = 128

/** Stretching the password takes a moment; nothing else may be touched meanwhile. */
@Composable
private fun WorkingDialog(message: String) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Spacer(Modifier.width(16.dp))
                Text(message)
            }
        }
    }
}

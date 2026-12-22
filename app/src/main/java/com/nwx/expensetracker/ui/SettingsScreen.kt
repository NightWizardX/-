package com.nwx.expensetracker.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nwx.expensetracker.AppScope
import com.nwx.expensetracker.data.Backup
import com.nwx.expensetracker.data.BackupContentException
import com.nwx.expensetracker.data.BackupCrypto
import com.nwx.expensetracker.data.CATEGORY_COLORS
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.CsvImport
import com.nwx.expensetracker.data.Documents
import com.nwx.expensetracker.data.MAX_CATEGORY_NAME_LENGTH
import com.nwx.expensetracker.data.MAX_EMOJI_LENGTH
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val budgetField = rememberTextFieldState()

    /** The saved budget that [budgetField] was filled from: filling it again would undo what the user has typed since. */
    var budgetShown by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(savedBudget) {
        val saved = savedBudget
        if (saved != null && saved != budgetShown) {
            budgetField.setTextAndPlaceCursorAtEnd(if (saved > 0) Money.input(saved) else "")
            budgetShown = saved
        }
    }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ตั้งค่า") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsCard(
                "แผนเก็บเงินรายวัน",
                "บอกเงินที่มี วันเงินเข้า บิล และเป้าเก็บเงิน แอปจะบอกทุกวันว่าใช้ได้อีกเท่าไร",
            ) {
                OutlinedButton(onClick = onPlan, modifier = Modifier.fillMaxWidth()) { Text("เปิดแผนเก็บเงิน") }
            }

            SettingsCard(
                "งบประมาณต่อเดือน",
                "แสดงแถบงบในหน้าสรุปรายเดือน และรายปี (งบ × 12) แยกจากแผนเก็บเงิน เว้นว่าง = ไม่ใช้งบ",
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        state = budgetField,
                        inputTransformation = MoneyInput,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        prefix = { Text("฿ ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = {
                        val budgetText = budgetField.text.toString()
                        val parsed = Money.parse(budgetText)
                        // Only an empty field turns the budget off; a typo like "5000.." must not.
                        if (parsed == null && budgetText.isNotBlank()) {
                            Toast.makeText(context, "จำนวนเงินไม่ถูกต้อง", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        val v = parsed ?: 0L
                        scope.launch {
                            val message = when {
                                !trySave { repo.monthlyBudget = v } -> SAVE_FAILED
                                v > 0 -> "ตั้งงบ ${Money.format(v)}/เดือน แล้ว"
                                else -> "ปิดการใช้งบประมาณแล้ว"
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    }) { Icon(Icons.Filled.Check, contentDescription = "บันทึกงบ") }
                }
            }

            SettingsCard("หมวดหมู่", "เพิ่ม แก้ไข หรือซ่อนหมวดหมู่รายจ่าย") {
                OutlinedButton(onClick = onCategories, modifier = Modifier.fillMaxWidth()) { Text("จัดการหมวดหมู่") }
            }

            SettingsCard(
                "ล็อกแอปและความปลอดภัย",
                if (lockEnabled) "ล็อกแอปเปิดอยู่" else "ล็อกแอปยังปิดอยู่ ตั้ง PIN และลายนิ้วมือ หรือห้ามจับภาพหน้าจอได้ที่นี่",
            ) {
                OutlinedButton(onClick = onSecurity, modifier = Modifier.fillMaxWidth()) { Text("ตั้งค่าความปลอดภัย") }
            }

            SettingsCard(
                "ไฟล์สำรองแบบเข้ารหัส",
                "ข้อมูลอยู่ในเครื่องนี้เท่านั้น และไม่ถูกสำรองขึ้นคลาวด์อัตโนมัติ สร้างไฟล์สำรองเก็บไว้เป็นระยะ " +
                    "(เช่นใน Google Drive) ไฟล์มีทุกอย่าง ทั้งรายจ่าย แผน บิล เงินเข้า หมวดหมู่ และเข้ารหัสด้วยรหัสผ่านที่คุณตั้ง " +
                    "ใช้ย้ายไปเครื่องใหม่หรือกู้ข้อมูลได้\n\n" +
                    (lastBackup?.let { "สร้างไฟล์สำรองล่าสุดเมื่อ ${ThaiDate.long(it)}" } ?: "ยังไม่เคยสร้างไฟล์สำรองในเครื่องนี้"),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            reauth("ใส่ PIN ก่อนสร้างไฟล์สำรอง") {
                                backupLauncher.launchPicker(context, "expenses-${LocalDate.now()}.$BACKUP_EXTENSION")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("สร้างไฟล์สำรอง") }
                    OutlinedButton(
                        onClick = { restoreLauncher.launchPicker(context, arrayOf("*/*")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("กู้จากไฟล์สำรอง") }
                }
            }

            SettingsCard(
                "ส่งออกเป็น CSV",
                "สำหรับเปิดใน Excel / Google Sheets มีเฉพาะรายจ่าย และไม่เข้ารหัส ใครได้ไฟล์ไปก็อ่านได้ " +
                    "นำเข้ากลับมาได้ (รายการซ้ำจะถูกข้าม)",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { reauth("ใส่ PIN ก่อนส่งออก") { confirmCsv = true } },
                        modifier = Modifier.weight(1f),
                    ) { Text("ส่งออก CSV") }
                    OutlinedButton(
                        onClick = {
                            importLauncher.launchPicker(
                                context,
                                arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("นำเข้า CSV") }
                }
            }

            SettingsCard(
                "ลบข้อมูลทั้งหมด",
                "ลบทุกอย่างของแอปนี้ออกจากเครื่อง รวมถึงกุญแจเข้ารหัส เช่น ก่อนขายหรือส่งต่อเครื่อง",
            ) {
                OutlinedButton(
                    onClick = { reauth("ใส่ PIN ก่อนลบข้อมูล") { confirmDelete = true } },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("ลบข้อมูลทั้งหมด") }
            }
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

@Composable
internal fun SettingsCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(repo: Repository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by repo.changes.collectAsState()
    val categories by rememberData(emptyList<Category>(), version) { repo.categories() }
    var editing by remember { mutableStateOf<Category?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("จัดการหมวดหมู่") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = Category(name = "", emoji = "🏷️", color = CATEGORY_COLORS[categories.size % CATEGORY_COLORS.size])
            }) { Icon(Icons.Filled.Add, contentDescription = "เพิ่มหมวดหมู่") }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 88.dp),
        ) {
            items(categories, key = { it.id }) { cat ->
                ListItem(
                    onClick = { editing = cat },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { CategoryBadge(cat) },
                    supportingContent = listOfNotNull(
                        "ซ่อนอยู่ – ไม่แสดงตอนบันทึก".takeIf { cat.hidden },
                        "ค่าใช้จ่ายคงที่".takeIf { cat.fixed },
                    ).takeIf { it.isNotEmpty() }?.let { lines -> { Text(lines.joinToString(" · ")) } },
                ) {
                    Text(cat.name, color = if (cat.hidden) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified)
                }
                HorizontalDivider()
            }
        }
    }

    editing?.let { cat ->
        CategoryDialog(
            initial = cat,
            onDismiss = { editing = null },
            onSave = { updated ->
                editing = null
                scope.launch {
                    if (!trySave { repo.saveCategory(updated) }) Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
                }
            },
            onDelete = {
                editing = null
                scope.launch {
                    var deleted = false
                    val message = when {
                        !trySave { deleted = repo.deleteCategory(cat.id) } -> DELETE_FAILED
                        deleted -> "ลบหมวด ${cat.name} แล้ว"
                        else -> "หมวด ${cat.name} มีรายการอยู่ จึงซ่อนไว้แทนการลบ"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    initial: Category,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    onDelete: () -> Unit,
) {
    val nameField = remember { TextFieldState(initial.name) }
    val emojiField = remember { TextFieldState(initial.emoji) }
    var color by remember { mutableIntStateOf(initial.color) }
    var visible by remember { mutableStateOf(!initial.hidden) }
    var fixed by remember { mutableStateOf(initial.fixed) }
    val isNew = initial.id == 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "เพิ่มหมวดหมู่" else "แก้ไขหมวดหมู่") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        state = emojiField,
                        inputTransformation = atMost(MAX_EMOJI_LENGTH),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = { Text("อีโมจิ") },
                        modifier = Modifier.width(90.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        state = nameField,
                        inputTransformation = atMost(MAX_CATEGORY_NAME_LENGTH),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = { Text("ชื่อหมวด") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("สี", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CATEGORY_COLORS.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(Color(c), CircleShape)
                                .then(
                                    if (c == color) Modifier.border(BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface), CircleShape)
                                    else Modifier
                                )
                                .clickable { color = c },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ค่าใช้จ่ายคงที่")
                        Text(
                            "เช่น ค่าเช่า ค่าน้ำไฟ ไม่นับตอนดูว่าปกติใช้วันละเท่าไร",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = fixed, onCheckedChange = { fixed = it })
                }
                if (!isNew) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("แสดงตอนบันทึกรายจ่าย", modifier = Modifier.weight(1f))
                        Switch(checked = visible, onCheckedChange = { visible = it })
                    }
                }
            }
        },
        confirmButton = {
            val name = nameField.text.trim().toString()
            val emoji = emojiField.text.trim().toString()
            TextButton(
                enabled = name.isNotEmpty() && emoji.isNotEmpty(),
                onClick = { onSave(initial.copy(name = name, emoji = emoji, color = color, hidden = !visible, fixed = fixed)) },
            ) { Text("บันทึก") }
        },
        dismissButton = {
            Row {
                if (!isNew) {
                    TextButton(onClick = onDelete) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("ยกเลิก") }
            }
        },
    )
}

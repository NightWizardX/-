package com.nwx.expensetracker.ui

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.nwx.expensetracker.data.Bank
import com.nwx.expensetracker.data.Bill
import com.nwx.expensetracker.data.BudgetImpact
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.MAX_NOTE_LENGTH
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.PlanMath
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.Recorded
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.SlipInfo
import com.nwx.expensetracker.data.SlipReadException
import com.nwx.expensetracker.data.SlipReader
import com.nwx.expensetracker.data.TIME_FORMAT
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.safeTake
import com.nwx.expensetracker.data.toLocalDateTime
import com.nwx.expensetracker.data.toMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val LocalDateTimeSaver = Saver<LocalDateTime, String>(
    save = { it.toString() },
    restore = { runCatching { LocalDateTime.parse(it) }.getOrNull() },
)

/** Keeps what was read from a slip across process death (the card and the duplicate check use it). */
private val SlipSaver = listSaver<SlipInfo?, String>(
    save = { info ->
        if (info == null) emptyList() else listOf(
            info.amount?.toString().orEmpty(), info.date?.toString().orEmpty(), info.time?.toString().orEmpty(),
            info.bank?.name.orEmpty(), info.receiver.orEmpty(), info.memo.orEmpty(),
        )
    },
    restore = { v ->
        if (v.size != 6) null else SlipInfo(
            amount = v[0].toLongOrNull(),
            date = runCatching { LocalDate.parse(v[1]) }.getOrNull(),
            time = runCatching { LocalTime.parse(v[2]) }.getOrNull(),
            bank = Bank.entries.firstOrNull { it.name == v[3] },
            receiver = v[4].ifEmpty { null },
            memo = v[5].ifEmpty { null },
        )
    },
)

/** What an entry's money is for. At most one of these is set; none is ordinary spending. */
internal data class Purpose(
    /** Pays this bill: it comes out of the bill's money. */
    val billId: Long? = null,
    /** Goes into this pot: it is saved, and no expense. */
    val potId: Long? = null,
    /** Left out of the daily budget. */
    val excluded: Boolean = false,
) {
    val isSpending: Boolean get() = this == Purpose()
}

private val PurposeSaver = listSaver<Purpose, Any?>(
    save = { listOf(it.billId, it.potId, it.excluded) },
    restore = { (bill, pot, excluded) -> Purpose(bill as Long?, pot as Long?, excluded as Boolean) },
)

/** The bills and pots of the plan that covers the chosen day, if any does, and all there are. */
private class BudgetChoices(
    val hasPlan: Boolean,
    val planBills: List<Bill>,
    val allBills: List<Bill>,
    val planPots: List<Pot>,
    val allPots: List<Pot>,
)

/**
 * [slipUri]: a slip image to read as soon as the screen opens (picked on the dashboard or shared from another app).
 * [today]: the day whose budget the warning under the amount talks about.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditExpenseScreen(
    repo: Repository,
    expenseId: Long?,
    defaultDate: LocalDate,
    slipUri: String?,
    today: LocalDate,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = expenseId == null

    // The form survives the app being killed in the background (rememberSaveable), so a
    // half-typed entry is still there when the user comes back.
    var loaded by rememberSaveable { mutableStateOf(isNew) }
    val amountField = rememberTextFieldState()
    val amountText = amountField.text.toString()
    var categoryId by rememberSaveable { mutableLongStateOf(0L) }
    val noteField = rememberTextFieldState()
    var dateTime by rememberSaveable(stateSaver = LocalDateTimeSaver) {
        mutableStateOf(LocalDateTime.of(defaultDate, LocalTime.now().withSecond(0).withNano(0)))
    }
    var purpose by rememberSaveable(stateSaver = PurposeSaver) { mutableStateOf(Purpose()) }
    val isSavings = purpose.potId != null
    var purposeFromSlip by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    /** The amount that couldn't be saved: the field shows the error until something else is typed. */
    var refusedAmount by remember { mutableStateOf<String?>(null) }
    val amountError = refusedAmount == amountText
    // Guards against a double tap (or IME Done + button) inserting the same expense twice.
    var saving by remember { mutableStateOf(false) }
    // Slip reading: the last result, the note it filled in (replaced by the next slip unless the
    // user edited it), whether [slipUri] has been read, and the running OCR job.
    var slip by rememberSaveable(stateSaver = SlipSaver) { mutableStateOf<SlipInfo?>(null) }
    var slipNote by rememberSaveable { mutableStateOf("") }
    var slipUriRead by rememberSaveable { mutableStateOf(slipUri == null) }
    var reading by remember { mutableStateOf<Job?>(null) }
    var duplicate by remember { mutableStateOf<Recorded?>(null) }

    val categories by rememberData<List<Category>?>(null) { repo.categories() }
    val version by repo.changes.collectAsState()
    val expenseDate = dateTime.toLocalDate()
    val budget by rememberData<BudgetChoices?>(null, expenseDate, version) {
        val plan = repo.plans.planOn(expenseDate)
        BudgetChoices(
            hasPlan = plan != null,
            planBills = plan?.let { p -> repo.plans.planBills(p.id).map { it.first } }.orEmpty(),
            allBills = repo.plans.allBills(),
            planPots = plan?.let { p -> repo.plans.planPots(p.id).map { it.first } }.orEmpty(),
            allPots = repo.plans.allPots(),
        )
    }
    // The expense as it is saved now, so the budget warning replaces it instead of counting it twice.
    val original by rememberData<Expense?>(null, expenseId) { expenseId?.let { repo.expense(it) } }
    val amountFocus = remember { FocusRequester() }

    LaunchedEffect(expenseId) {
        if (expenseId != null) {
            // Already loaded means the form was restored with the user's unsaved edits; keep them.
            if (loaded) return@LaunchedEffect
            val e = readData { repo.expense(expenseId) }
            if (e == null) {
                Toast.makeText(context, "ไม่พบรายการนี้แล้ว", Toast.LENGTH_SHORT).show()
                onDone()
                return@LaunchedEffect
            }
            amountField.setTextAndPlaceCursorAtEnd(Money.input(e.amount))
            categoryId = e.categoryId
            noteField.setTextAndPlaceCursorAtEnd(e.note)
            dateTime = e.time.toLocalDateTime()
            purpose = Purpose(billId = e.billId, excluded = e.excluded)
            loaded = true
        } else if (slipUri == null) {
            delay(150)
            runCatching { amountFocus.requestFocus() }
        }
    }
    // Default to the most recently used category for new entries.
    LaunchedEffect(categories) {
        val shown = categories.orEmpty().filter { !it.hidden }
        if (isNew && shown.isNotEmpty() && shown.none { it.id == categoryId }) {
            val last = repo.lastCategoryId
            categoryId = (shown.firstOrNull { it.id == last } ?: shown.first()).id
        }
    }

    suspend fun applySlip(info: SlipInfo) {
        info.amount?.let { amountField.setTextAndPlaceCursorAtEnd(Money.input(it)) }
        val date = info.date
        when {
            date != null -> dateTime = LocalDateTime.of(date, info.time ?: dateTime.toLocalTime())
            info.time != null -> dateTime = LocalDateTime.of(dateTime.toLocalDate(), info.time)
        }
        val slipText = safeTake(info.note(), MAX_NOTE_LENGTH)
        val note = noteField.text.toString()
        if (note.isBlank() || note == slipNote) noteField.setTextAndPlaceCursorAtEnd(slipText)
        slipNote = slipText
        // Same memo (or receiver) as an earlier expense? Use that expense's category again. Otherwise
        // a memo naming a category ("ค่าเดินทาง" → เดินทาง) picks it.
        val earlier = readData { listOfNotNull(info.memo, info.receiver).firstNotNullOfOrNull { repo.categoryForNote(it) } }
        val named = info.memo?.let { m -> categories.orEmpty().firstOrNull { !it.hidden && it.name.length >= 2 && it.name in m }?.id }
        (earlier ?: named)?.let { categoryId = it }
        // A slip that pays one of the plan's bills or fills one of its pots is marked as doing so; the chip
        // shows it and can undo it.
        if (purpose.isSpending) {
            val date = dateTime.toLocalDate()
            val item = readData {
                repo.plans.planOn(date)?.let { repo.plans.status(it, date) }
                    ?.let { PlanMath.suggest(it.bills + it.pots, info.amount, info.memo, info.receiver) }
            }
            purpose = when (item) {
                is Bill -> Purpose(billId = item.id)
                is Pot -> Purpose(potId = item.id)
                null -> purpose
            }
            purposeFromSlip = item != null
        }
        slip = info
    }

    fun readSlip(uri: Uri) {
        if (reading != null) return
        reading = scope.launch {
            try {
                applySlip(SlipReader.read(context, uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Throwable: an unusual device could also fail to load the OCR library itself.
                Log.w("EditExpenseScreen", "Couldn't read the slip: ${if (e is SlipReadException) e.message else e.javaClass.simpleName}")
                val message = if (e is SlipReadException && e.badImage) "เปิดรูปนี้ไม่ได้ ลองเลือกรูปอีกครั้ง" else "อ่านสลิปไม่สำเร็จ"
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } finally {
                reading = null
                slipUriRead = true
            }
        }
    }

    val slipPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { readSlip(it) }
    }
    fun pickSlip() = slipPicker.launchPicker(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    LaunchedEffect(Unit) {
        if (!slipUriRead && slipUri != null) readSlip(slipUri.toUri())
    }
    // Warn when the slip seems to be recorded already (same amount within two minutes).
    LaunchedEffect(slip, amountText, dateTime) {
        val amount = Money.parse(amountText)
        duplicate = if (slip == null || amount == null) null else readData {
            repo.similar(amount, dateTime.toMillis(), expenseId ?: 0L)
        }
    }

    // What is left of today's budget, and how this entry changes it: shown under the amount from the start, so
    // that nothing moves while typing.
    var impact by remember { mutableStateOf<BudgetImpact?>(null) }
    LaunchedEffect(amountText, dateTime, purpose, original, loaded, today) {
        if (!loaded || (expenseId != null && original == null)) return@LaunchedEffect
        val amount = Money.parse(amountText)
        if (amount == null) {
            impact = readData { repo.plans.impact(today, original, original) }
            return@LaunchedEffect
        }
        delay(200)
        val time = dateTime.toMillis()
        val (billId, potId, excluded) = purpose
        impact = readData {
            if (potId != null) {
                repo.plans.impact(today, original, null, Deposit(potId = potId, amount = amount, time = time))
            } else {
                repo.plans.impact(today, original, Expense(expenseId ?: 0L, amount, categoryId, "", time, billId, excluded))
            }
        }
    }

    fun save() {
        if (saving || !loaded || reading != null) return
        val amount = Money.parse(amountText)
        if (amount == null) {
            refusedAmount = amountText
            return
        }
        val (billId, potId, excluded) = purpose
        if (potId == null && categoryId == 0L) {
            Toast.makeText(context, "กรุณาเลือกหมวดหมู่", Toast.LENGTH_SHORT).show()
            return
        }
        val note = noteField.text.trim().toString()
        val time = dateTime.toMillis()
        val category = categoryId
        saving = true
        scope.launch {
            val done = trySave {
                if (potId != null) {
                    repo.plans.saveDeposit(Deposit(potId = potId, amount = amount, time = time, note = note), insteadOf = expenseId)
                } else {
                    repo.saveExpense(Expense(expenseId ?: 0L, amount, category, note, time, billId, excluded))
                    repo.lastCategoryId = category
                }
            }
            if (done) {
                val what = if (potId != null) "บันทึกเงินเก็บ" else "บันทึก"
                Toast.makeText(context, "$what ${Money.format(amount)} แล้ว", Toast.LENGTH_SHORT).show()
                onDone()
            } else {
                saving = false // the form stays as it is, to try again
                Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
            }
        }
    }

    val scroll = rememberScrollState()

    AppScreen(
        title = if (!isNew) "แก้ไขรายจ่าย" else if (isSavings) "บันทึกเงินเก็บ" else "บันทึกรายจ่าย",
        onBack = onDone,
        scrolled = { scroll.canScrollBackward },
        actions = {
            if (!isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "ลบ")
                }
            }
        },
        bottomBar = {
            BottomBar {
                Button(
                    onClick = { save() },
                    enabled = loaded && !saving && reading == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                ) {
                    Text(if (isSavings && !isNew) "เปลี่ยนเป็นเงินเก็บ" else "บันทึก", style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(horizontal = sideMargin()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(slip != null) {
                slip?.let { SlipCard(it, duplicate, today, onPickAnother = ::pickSlip, modifier = Modifier.padding(top = 8.dp)) }
            }
            // Beside each other, unless the text is so large that little of the amount would be seen.
            val stacked = LocalDensity.current.fontScale > 1.7f
            val slipButton = isNew && slip == null
            Row(
                Modifier
                    .padding(top = 4.dp)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    state = amountField,
                    inputTransformation = MoneyInput,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = { Text("จำนวนเงิน (บาท)") },
                    prefix = { Text("฿ ", style = MaterialTheme.typography.headlineMedium) },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    isError = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    onKeyboardAction = { save() },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(amountFocus)
                        .semantics { if (amountError) error(NO_AMOUNT) },
                )
                if (slipButton && !stacked) {
                    // As high as the box beside it, which begins below the upper half of its label.
                    val label = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
                    SlipButton(
                        onClick = ::pickSlip,
                        wide = false,
                        modifier = Modifier
                            .padding(top = label / 2)
                            .fillMaxHeight(),
                    )
                }
            }
            val note = if (amountError) NO_AMOUNT to true else impact?.let { budgetNote(it, purpose) }
            note?.let { (text, warn) ->
                FactsText(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = if (warn) FontWeight.SemiBold else FontWeight.Normal,
                    // A screen reader says a warning as soon as it is there.
                    modifier = Modifier.semantics { if (warn) liveRegion = LiveRegionMode.Polite },
                )
            }
            if (slipButton && stacked) SlipButton(::pickSlip, wide = true, modifier = Modifier.fillMaxWidth())

            val choosable = categories?.filter { !it.hidden || it.id == categoryId }
            if (choosable?.isEmpty() == true && !isSavings) {
                Text(
                    "ไม่มีหมวดหมู่ให้เลือก เพิ่มหรือเลิกซ่อนได้ที่ ตั้งค่า > จัดการหมวดหมู่",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            AnimatedVisibility(!isSavings) { CategoryGrid(choosable.orEmpty(), categoryId, onSelect = { categoryId = it }) }
            if (isSavings) {
                Text(
                    "เงินเก็บไม่นับเป็นรายจ่าย ดูว่าเก็บแล้วเท่าไรได้ที่หน้าแผนเก็บเงิน",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WhenChip(
                        dateTime = dateTime,
                        today = today,
                        onDay = { dateTime = dateTime.with(it) },
                        onOtherDay = { showDate = true },
                        onTime = { showTime = true },
                    )
                    val choices = budget
                    if (choices != null && (choices.hasPlan || !purpose.isSpending)) {
                        BudgetChip(
                            // The plan's, and the one already chosen if that isn't in the plan.
                            bills = choices.allBills.filter { it.id == purpose.billId || it in choices.planBills },
                            pots = choices.allPots.filter { it.id == purpose.potId || it in choices.planPots },
                            purpose = purpose,
                            isToday = expenseDate == today,
                            onChoose = {
                                purpose = it
                                purposeFromSlip = false
                            },
                        )
                    }
                }
                if (purposeFromSlip) {
                    Text(
                        "เลือก${if (isSavings) "เงินเก็บ" else "บิล"}นี้ให้จากสลิป ถ้าไม่ใช่ แตะเพื่อเปลี่ยน",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                state = noteField,
                inputTransformation = atMost(MAX_NOTE_LENGTH),
                lineLimits = TextFieldLineLimits.SingleLine,
                label = { Text("บันทึกช่วยจำ (ไม่บังคับ)") },
                placeholder = { Text("เช่น ข้าวมันไก่, ค่า BTS") },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { save() },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (reading != null) SlipScanDialog(onCancel = { reading?.cancel() })

    if (showDate) {
        DayDialog(
            day = expenseDate,
            onDismiss = { showDate = false },
            onPicked = {
                dateTime = dateTime.with(it)
                showDate = false
            },
        )
    }

    if (showTime) {
        TimeDialog(
            time = dateTime.toLocalTime(),
            onDismiss = { showTime = false },
            onPicked = {
                dateTime = dateTime.withHour(it.hour).withMinute(it.minute)
                showTime = false
            },
        )
    }

    if (confirmDelete && expenseId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("ลบรายการนี้?") },
            text = { Text("${Money.parse(amountText)?.let { Money.format(it) } ?: ""} จะถูกลบถาวร") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        if (trySave { repo.deleteExpense(expenseId) }) {
                            onDone()
                        } else {
                            Toast.makeText(context, DELETE_FAILED, Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("ยกเลิก") } },
        )
    }
}

private const val NO_AMOUNT = "กรุณาใส่จำนวนเงินที่มากกว่า 0"

/**
 * The line under the amount: how this entry changes today's budget, or what is left of that while it changes
 * nothing, which its [purpose] may be the reason for. Second: whether it is a warning.
 */
internal fun budgetNote(impact: BudgetImpact, purpose: Purpose): Pair<String, Boolean> {
    val before = impact.before
    val after = impact.after
    val unchanged = after.limit == before.limit && after.spent == before.spent
    val tomorrow = impact.tomorrowLimit
    return when {
        unchanged && after.remaining < 0 -> "วันนี้ใช้เกินงบแล้ว ${Money.format(-after.remaining)}" to true
        unchanged -> when {
            purpose.billId != null -> "ใช้เงินที่กันไว้ให้บิล วันนี้ยังใช้ได้อีก "
            purpose.potId != null -> "เก็บจากเงินที่กันไว้ วันนี้ยังใช้ได้อีก "
            purpose.excluded -> "ไม่นับในงบ วันนี้ยังใช้ได้อีก "
            else -> "วันนี้ใช้ได้อีก "
        } + Money.format(after.remaining) to false
        after.remaining < 0 -> "เกินงบวันนี้ ${Money.format(-after.remaining)} · " + when (tomorrow) {
            null -> "วันนี้เป็นวันสุดท้ายของรอบ"
            0L -> "เงินใช้ของรอบนี้จะหมด"
            else -> "พรุ่งนี้ใช้ได้ ${Money.format(tomorrow)}"
        } to true
        after.spent != before.spent -> "หลังบันทึก วันนี้ใช้ได้อีก ${Money.format(after.remaining)}" to false
        // An expense of an earlier day, or more for a bill or a pot than the plan holds back for it.
        else -> "งบวันนี้ ${Money.format(before.limit)} → ${Money.format(after.limit)}" to (after.limit < before.limit)
    }
}

/** When it was paid: nearly always just now, so everything else is in a menu. */
@Composable
private fun WhenChip(dateTime: LocalDateTime, today: LocalDate, onDay: (LocalDate) -> Unit, onOtherDay: () -> Unit, onTime: () -> Unit) {
    val day = dateTime.toLocalDate()
    val yesterday = today.minusDays(1)
    MenuChip("${ThaiDate.brief(day, today)} ${dateTime.format(TIME_FORMAT)} น.", standsOut = day != today, icon = Icons.Filled.DateRange) { choice ->
        choice("วันนี้", null, day == today) { onDay(today) }
        choice("เมื่อวาน", null, day == yesterday) { onDay(yesterday) }
        choice("เลือกวันอื่น", null, day != today && day != yesterday, onOtherDay)
        choice("เปลี่ยนเวลา", null, false, onTime)
    }
}

/** Whether the money is today's to spend, was held back for a bill or for saving, or isn't part of the budget. */
@Composable
private fun BudgetChip(bills: List<Bill>, pots: List<Pot>, purpose: Purpose, isToday: Boolean, onChoose: (Purpose) -> Unit) {
    val choices = buildList {
        add(Triple(if (isToday) "นับในงบวันนี้" else "นับในงบรายวัน", null, Purpose()))
        bills.forEach { add(Triple("จ่ายบิล: ${it.name}", "ใช้เงินที่กันไว้ให้บิลนี้", Purpose(billId = it.id))) }
        pots.forEach { add(Triple(savingInto(it), "ใช้เงินที่กันไว้เก็บ ไม่นับเป็นรายจ่าย", Purpose(potId = it.id))) }
        add(Triple("ไม่นับในงบ", "เช่น จ่ายบัตรเครดิตที่บันทึกตอนรูดไปแล้ว", Purpose(excluded = true)))
    }
    // A bill that no longer exists counts as ordinary spending.
    val (label, _, chosen) = choices.firstOrNull { (_, _, it) -> it == purpose } ?: choices.first()
    MenuChip(label, standsOut = !chosen.isSpending) { choice ->
        choices.forEach { (name, explanation, it) -> choice(name, explanation, it == chosen) { onChoose(it) } }
    }
}

/**
 * A chip that says what is chosen, and opens a menu to change it. It [standsOut] while that isn't what is
 * chosen most of the time. [choices] gets a function that adds one to the menu: its name, an explanation,
 * whether it is chosen now, and what choosing it does.
 */
@Composable
private fun MenuChip(
    label: String,
    standsOut: Boolean,
    icon: ImageVector? = null,
    choices: @Composable (choice: @Composable (String, String?, Boolean, () -> Unit) -> Unit) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = CHIP_TEXT) },
            leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) } },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            colors = if (standsOut) {
                AssistChipDefaults.assistChipColors(
                    containerColor = cs.secondaryContainer,
                    labelColor = cs.onSecondaryContainer,
                    leadingIconContentColor = cs.onSecondaryContainer,
                    trailingIconContentColor = cs.onSecondaryContainer,
                )
            } else {
                AssistChipDefaults.assistChipColors()
            },
            border = if (standsOut) null else AssistChipDefaults.assistChipBorder(enabled = true),
            modifier = Modifier.semantics { role = Role.DropdownList },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices { name, explanation, chosen, onChoose ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(name)
                            if (explanation != null) Text(explanation, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    },
                    onClick = {
                        open = false
                        onChoose()
                    },
                    trailingIcon = if (chosen) { { Icon(Icons.Filled.Check, contentDescription = null) } } else null,
                    modifier = Modifier.semantics { selected = chosen },
                )
            }
        }
    }
}

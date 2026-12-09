package com.nwx.expensetracker.ui

import android.widget.Toast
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Bill
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanMath
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.safeTake
import com.nwx.expensetracker.data.startMillis
import com.nwx.expensetracker.data.toLocalDateTime
import com.nwx.expensetracker.data.toUtcMillis
import com.nwx.expensetracker.data.utcToLocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One bill in the form. [key] tells rows apart (new rows have no [id] yet); amounts stay as typed. */
private data class BillRow(val key: Long, val id: Long, val name: String, val amount: String) {
    val isBlank: Boolean get() = name.isBlank() && amount.isBlank()
}

private val BillRowsSaver = listSaver<List<BillRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.key.toString(), it.id.toString(), it.name, it.amount) } },
    restore = { flat ->
        flat.chunked(4).mapNotNull { c ->
            val key = c.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            if (c.size == 4) BillRow(key, c[1].toLongOrNull() ?: 0L, c[2], c[3]) else null
        }
    },
)

/** The kinds of [Cycle] the form offers, in the order of its buttons. */
private enum class PayKind(val label: String) {
    MONTHLY("รายเดือน"),
    WEEKLY("รายสัปดาห์"),
    GOVERNMENT("ข้าราชการ"),
}

private enum class BillProblem(val message: String) {
    NAME("ใส่ชื่อบิล"),
    AMOUNT("ใส่จำนวนเงินที่มากกว่า 0"),
    DUPLICATE("ชื่อซ้ำกับบิลอื่น"),
}

/** Everything around the plan being edited that the form needs, read once. */
private class PlanContext(
    /** The plan being edited; null for a new one. */
    val existing: Plan?,
    /** For a new plan: the plan running today, which the new one ends (or replaces, if it began today). */
    val current: Plan?,
    /** First day of the next plan after this one starts: this one must end before it. */
    val nextStart: LocalDate?,
    /** Recorded from the plan's first day on, for the live preview. */
    val expenses: List<Expense>,
    val incomes: List<Income>,
    /** What the user usually spends per day; null without enough history. */
    val usual: Long?,
    /** Spending already recorded today, which a plan starting today counts. */
    val spentToday: Long,
)

/**
 * Sets up a new budget period starting today ([planId] null) or edits an existing one: when money
 * comes in, the money there is now, the period's bills, the savings target and what happens to each
 * day's leftover. The bottom bar shows the daily limit these give as they are typed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlanEditScreen(planId: Long?, today: LocalDate, onDone: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val isNew = planId == null

    // Saveable so a half-filled form survives the app being killed in the background.
    var loaded by rememberSaveable { mutableStateOf(false) }
    var payKind by rememberSaveable { mutableStateOf(PayKind.MONTHLY) }
    var monthDay by rememberSaveable { mutableIntStateOf(25) }
    var weekDay by rememberSaveable { mutableIntStateOf(DayOfWeek.MONDAY.value) }
    /** yyyy-MM-dd chosen by the user; empty = the day before the next payday. */
    var customEnd by rememberSaveable { mutableStateOf("") }
    var moneyText by rememberSaveable { mutableStateOf("") }
    var targetText by rememberSaveable { mutableStateOf("") }
    var reserveText by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(LeftoverMode.ROLLOVER) }
    var bills by rememberSaveable(stateSaver = BillRowsSaver) { mutableStateOf(emptyList<BillRow>()) }
    var nextKey by rememberSaveable { mutableLongStateOf(-1L) }
    var showErrors by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    var dayMenu by remember { mutableStateOf(false) }
    val moneyFocus = remember { FocusRequester() }

    val ctx by produceState<PlanContext?>(null, planId, today) {
        value = withContext(Dispatchers.IO) {
            val all = repo.plans.allPlans()
            val existing = planId?.let { id -> all.firstOrNull { it.id == id } }
            val start = existing?.start ?: today
            val until = start.plusDays(Plan.MAX_DAYS.toLong())
            val expenses = repo.expenses(start.startMillis(), until.startMillis())
            PlanContext(
                existing = existing,
                current = if (planId == null) all.firstOrNull { today in it } else null,
                nextStart = all.filter { it.id != planId && it.start.isAfter(start) }.minOfOrNull { it.start },
                expenses = expenses,
                incomes = repo.plans.incomes(start.startMillis(), until.startMillis()),
                usual = repo.plans.usualDailySpending(today),
                spentToday = expenses
                    .filter { !it.excluded && it.billId == null && it.time.toLocalDateTime().toLocalDate() == today }
                    .sumOf { it.amount },
            )
        }
    }

    // Fill the form once: from the plan being edited, or from the latest plan for a new period.
    LaunchedEffect(ctx) {
        val c = ctx ?: return@LaunchedEffect
        if (loaded) return@LaunchedEffect
        val base: Plan?
        val initialBills: List<Pair<Bill, Long>>
        if (planId != null) {
            val p = c.existing
            if (p == null) {
                Toast.makeText(context, "ไม่พบแผนนี้แล้ว", Toast.LENGTH_SHORT).show()
                onDone()
                return@LaunchedEffect
            }
            base = p
            initialBills = withContext(Dispatchers.IO) { repo.plans.planBills(p.id) }
            moneyText = Money.input(p.startingMoney)
            if (p.end != p.cycle.periodEnd(p.start)) customEnd = p.end.toString()
        } else {
            base = withContext(Dispatchers.IO) { repo.plans.latest() }
            initialBills = withContext(Dispatchers.IO) { repo.plans.activeBills().map { it to it.amount } }
        }
        if (base != null) {
            when (val cycle = base.cycle) {
                is Cycle.Monthly -> {
                    payKind = PayKind.MONTHLY
                    monthDay = cycle.day
                }
                is Cycle.Weekly -> {
                    payKind = PayKind.WEEKLY
                    weekDay = cycle.day.value
                }
                Cycle.GovernmentSalary -> payKind = PayKind.GOVERNMENT
            }
            targetText = if (base.target > 0) Money.input(base.target) else ""
            reserveText = if (base.reserve > 0) Money.input(base.reserve) else ""
            mode = base.mode
        }
        bills = initialBills.map { (b, planned) -> BillRow(b.id, b.id, b.name, Money.input(planned)) }
        loaded = true
        if (isNew) {
            delay(150)
            runCatching { moneyFocus.requestFocus() }
        }
    }

    val c = ctx
    val cycle: Cycle = when (payKind) {
        PayKind.MONTHLY -> Cycle.Monthly(monthDay)
        PayKind.WEEKLY -> Cycle.Weekly(DayOfWeek.of(weekDay))
        PayKind.GOVERNMENT -> Cycle.GovernmentSalary
    }
    val start = c?.existing?.start ?: today
    val finishedPlan = c?.existing?.end?.isBefore(today) == true
    val latestEnd = listOfNotNull(start.plusDays(Plan.MAX_DAYS - 1L), c?.nextStart?.minusDays(1)).min()
    // A running or new plan can't be made to end before today; that would end it now.
    val earliestEnd = minOf(if (finishedPlan) start else maxOf(start, today), latestEnd)
    val end = (customEnd.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: cycle.periodEnd(start))
        .coerceIn(earliestEnd, latestEnd)

    val money = Money.parse(moneyText)
    val target = if (targetText.isBlank()) 0L else Money.parse(targetText)
    val reserve = if (reserveText.isBlank()) 0L else Money.parse(reserveText)
    val filledBills = bills.filterNot { it.isBlank }
    val billProblems: Map<Long, BillProblem> = buildMap {
        val names = HashSet<String>()
        for (r in filledBills) {
            val name = r.name.trim()
            when {
                name.isEmpty() -> put(r.key, BillProblem.NAME)
                Money.parse(r.amount) == null -> put(r.key, BillProblem.AMOUNT)
                !names.add(name.lowercase()) -> put(r.key, BillProblem.DUPLICATE)
            }
        }
    }
    val planBills = filledBills.mapNotNull { r -> Money.parse(r.amount)?.let { Bill(id = r.id, name = r.name.trim(), amount = it) } }
    val billsTotal = planBills.sumOf { it.amount }
    val draft = if (money != null && target != null && reserve != null) {
        Plan(planId ?: 0L, start, end, cycle, money, target, reserve, mode)
    } else {
        null
    }
    val status = remember(draft, planBills, c, today) {
        if (draft == null || c == null) null else PlanMath.status(draft, planBills.map { it to it.amount }, c.expenses, c.incomes, today)
    }

    fun save() {
        if (saving || !loaded) return
        showErrors = true
        val d = draft
        when {
            d == null -> Toast.makeText(context, "ตรวจจำนวนเงินอีกครั้ง", Toast.LENGTH_SHORT).show()
            billProblems.isNotEmpty() -> Toast.makeText(context, "ตรวจรายการบิลอีกครั้ง", Toast.LENGTH_SHORT).show()
            status == null || status.forSpending <= 0 ->
                Toast.makeText(context, "เงินไม่พอสำหรับบิล เป้า และเงินสำรอง", Toast.LENGTH_SHORT).show()
            else -> {
                saving = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { repo.plans.save(d, planBills) }.isSuccess }
                    if (ok) {
                        Toast.makeText(context, if (isNew) "เริ่มแผนแล้ว" else "บันทึกแผนแล้ว", Toast.LENGTH_SHORT).show()
                        onDone()
                    } else {
                        saving = false
                        Toast.makeText(context, "บันทึกแผนไม่สำเร็จ", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "ตั้งแผนเก็บเงิน" else "แก้ไขแผน") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    PlanPreview(
                        isNew = isNew,
                        draft = draft,
                        status = status,
                        usual = c?.usual,
                        billsTotal = billsTotal,
                        onTarget = { targetText = if (it > 0) Money.input(it) else "" },
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { save() },
                        enabled = loaded && !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) { Text(if (isNew) "เริ่มแผน" else "บันทึก", style = MaterialTheme.typography.titleMedium) }
                }
            }
        },
    ) { padding ->
        if (!loaded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            FormSection("เงินเข้าเมื่อไร") {
                // With large text a label takes two lines: every button then grows to the same height.
                SingleChoiceSegmentedButtonRow(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    PayKind.entries.forEach { kind ->
                        SegmentedButton(
                            selected = payKind == kind,
                            onClick = {
                                payKind = kind
                                customEnd = ""
                            },
                            shape = SegmentedButtonDefaults.itemShape(kind.ordinal, PayKind.entries.size),
                            modifier = Modifier.fillMaxHeight(),
                            // No check mark, so three labels fit side by side on a small phone.
                            icon = {},
                        ) { Text(kind.label, textAlign = TextAlign.Center) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                when (payKind) {
                    PayKind.MONTHLY -> ExposedDropdownMenuBox(expanded = dayMenu, onExpandedChange = { dayMenu = it }) {
                        OutlinedTextField(
                            value = monthDayLabel(monthDay),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("เงินเดือนเข้า") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dayMenu) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = dayMenu, onDismissRequest = { dayMenu = false }) {
                            (1..31).forEach { d ->
                                DropdownMenuItem(
                                    text = { Text(monthDayLabel(d)) },
                                    onClick = {
                                        monthDay = d
                                        customEnd = ""
                                        dayMenu = false
                                    },
                                )
                            }
                        }
                    }
                    PayKind.WEEKLY -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DayOfWeek.values().forEach { dow ->
                            FilterChip(
                                selected = weekDay == dow.value,
                                onClick = {
                                    weekDay = dow.value
                                    customEnd = ""
                                },
                                label = { Text(weekDayLabel(dow.value)) },
                            )
                        }
                    }
                    PayKind.GOVERNMENT -> Column {
                        Text("เงินเดือนออกครั้งหน้า: วัน${ThaiDate.long(cycle.nextPayday(start))}")
                        Text(
                            "ตามหลักเกณฑ์กรมบัญชีกลางแบบรับรอบเดียว: 3 วันทำการก่อนวันทำการสุดท้ายของเดือน " +
                                "ไม่นับเสาร์–อาทิตย์และวันหยุดราชการ ถ้าเดือนไหนประกาศวันอื่น กด “เปลี่ยน” " +
                                "แล้วเลือกวันก่อนเงินเดือนออก",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("รอบนี้ ${planRange(start, end)} (${ChronoUnit.DAYS.between(start, end) + 1} วัน)")
                        Text(
                            if (customEnd.isNotEmpty()) "กำหนดวันสุดท้ายเอง" else "ถึงวันก่อนเงินเข้าครั้งหน้า",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (customEnd.isNotEmpty()) {
                        TextButton(onClick = { customEnd = "" }) { Text("ตามวันเงินเข้า") }
                    } else {
                        TextButton(onClick = { pickEnd = true }) { Text("เปลี่ยน") }
                    }
                }
                val current = c?.current
                if (isNew && current != null) {
                    Text(
                        if (current.start == start) "แผนที่เริ่มวันนี้จะถูกแทนที่ด้วยแผนนี้"
                        else "รอบเดิม ${planRange(current)} จะเปลี่ยนเป็นจบเมื่อวาน (${ThaiDate.dayMonth(start.minusDays(1))})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            FormSection(if (isNew) "ตอนนี้มีเงินใช้ได้เท่าไร" else "เงินตั้งต้นของรอบ") {
                val spentToday = c?.spentToday ?: 0L
                MoneyField(
                    value = moneyText,
                    onValueChange = { moneyText = it },
                    label = "เงินที่มี (ไม่รวมเงินเก็บ)",
                    isError = showErrors && money == null,
                    supporting = when {
                        showErrors && money == null -> "ใส่จำนวนเงินที่มากกว่า 0"
                        isNew && spentToday > 0 -> "บวกรายจ่ายวันนี้ที่บันทึกแล้ว (${Money.format(spentToday)}) กลับเข้าไปด้วย เพราะนับอยู่ในแผนนี้"
                        else -> null
                    },
                    modifier = Modifier.focusRequester(moneyFocus),
                )
            }

            FormSection("บิลที่ต้องจ่ายในรอบนี้", "ค่าเช่า ค่าโทรศัพท์ ผ่อนของ ฯลฯ แอปกันเงินไว้ให้ และจำไว้ใช้รอบถัดไป") {
                bills.forEach { row ->
                    key(row.key) {
                        BillEditor(
                            row = row,
                            problem = if (showErrors) billProblems[row.key] else null,
                            onChange = { updated -> bills = bills.map { if (it.key == row.key) updated else it } },
                            onRemove = { bills = bills.filter { it.key != row.key } },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        enabled = bills.size < Bill.MAX_COUNT,
                        onClick = {
                            bills = bills + BillRow(nextKey, 0L, "", "")
                            nextKey -= 1
                        },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("เพิ่มบิล")
                    }
                    if (billsTotal > 0) {
                        Text(
                            "รวม ${Money.format(billsTotal)}",
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            FormSection("อยากเก็บรอบนี้เท่าไร") {
                MoneyField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = "เป้าเก็บเงินรอบนี้",
                    isError = target == null,
                    supporting = if (target == null) "จำนวนเงินไม่ถูกต้อง" else "เว้นว่างได้ถ้ายังไม่ตั้งเป้า",
                )
                Spacer(Modifier.height(8.dp))
                MoneyField(
                    value = reserveText,
                    onValueChange = { reserveText = it },
                    label = "เงินสำรองฉุกเฉิน (ไม่บังคับ)",
                    isError = reserve == null,
                    supporting = if (reserve == null) "จำนวนเงินไม่ถูกต้อง" else "กันไว้ไม่แตะ และไม่นับเป็นเงินเก็บ",
                )
            }

            FormSection("เงินที่เหลือของแต่ละวัน") {
                ModeOption(
                    selected = mode == LeftoverMode.ROLLOVER,
                    title = "ทบไปวันถัดไป (แนะนำ)",
                    description = "วันไหนใช้ไม่หมด วันต่อ ๆ ไปใช้ได้มากขึ้นเล็กน้อย",
                    onClick = { mode = LeftoverMode.ROLLOVER },
                )
                ModeOption(
                    selected = mode == LeftoverMode.SAVE,
                    title = "เก็บเพิ่ม",
                    description = "วันไหนใช้ไม่หมด ส่วนที่เหลือกลายเป็นเงินเก็บทันที ลิมิตวันถัดไปเท่าเดิม",
                    onClick = { mode = LeftoverMode.SAVE },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (pickEnd) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = end.toUtcMillis(),
            selectableDates = DateRangeSelectable(earliestEnd, latestEnd),
        )
        DatePickerDialog(
            onDismissRequest = { pickEnd = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { customEnd = it.utcToLocalDate().toString() }
                    pickEnd = false
                }) { Text("ตกลง") }
            },
            dismissButton = { TextButton(onClick = { pickEnd = false }) { Text("ยกเลิก") } },
        ) {
            DatePicker(
                state = state,
                title = { Text("วันสุดท้ายของรอบ", modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            )
        }
    }
}

/** The daily limit the form gives, whether the plan works at all, and how it compares with usual spending. */
@Composable
private fun PlanPreview(
    isNew: Boolean,
    draft: Plan?,
    status: PlanStatus?,
    usual: Long?,
    billsTotal: Long,
    onTarget: (Long) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    if (draft == null || status == null) {
        Text("ใส่เงินที่มีเพื่อดูว่าใช้ได้วันละเท่าไร", color = cs.onSurfaceVariant)
        return
    }
    val p = status.forSpending
    // For a new plan: the target that leaves the usual daily spending, if that means lowering it.
    val suggested = if (isNew && usual != null) PlanMath.targetFor(usual, draft, billsTotal, 0)?.takeIf { it < draft.target } else null
    if (p <= 0) {
        Text(
            if (p == 0L) "ไม่เหลือเงินให้ใช้เลย หลังกันบิล เป้า และเงินสำรอง"
            else "เงินไม่พอสำหรับบิล เป้า และเงินสำรอง ขาด ${Money.format(-p)}",
            color = cs.error,
            fontWeight = FontWeight.SemiBold,
        )
        HintWithAction("ลดเป้าหรือเงินสำรอง หรือเอาบิลที่ไม่ต้องจ่ายในรอบนี้ออก", cs.onSurfaceVariant, suggested, onTarget)
        return
    }
    val day = status.today
    val (label, amount) = when {
        day != null -> (if (isNew) "ใช้ได้วันละ" else "ลิมิตวันนี้") to day.limit
        status.finished -> "รอบนี้เก็บได้" to status.saved
        else -> "ใช้ได้วันละ" to p / draft.days
    }
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            AnimatedMoney(
                value = amount,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = cs.primary,
            )
        }
        Text(
            "ใช้ได้ทั้งรอบ ${Money.format(p)}\n${draft.days} วัน",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
    }
    val limit = day?.limit
    if (limit != null && usual != null && usual > 0) {
        if (limit < usual) {
            val pct = (usual - limit) * 100 / usual
            HintWithAction(
                "ปกติใช้วันละ ${Money.format(usual)} แผนนี้ให้วันละ ${Money.format(limit)} (−$pct%)",
                cs.error,
                suggested,
                onTarget,
            )
        } else {
            Text(
                "ปกติใช้วันละ ${Money.format(usual)} · แผนนี้พอใช้ ✓",
                style = MaterialTheme.typography.bodySmall,
                color = cs.primary,
            )
        }
    }
}

/** A line of advice, with a button that lowers the target to [suggested] when there is one. */
@Composable
private fun HintWithAction(text: String, color: Color, suggested: Long?, onTarget: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        if (suggested != null) {
            TextButton(onClick = { onTarget(suggested) }) { Text("ลดเป้าเป็น ${Money.format(suggested)}") }
        }
    }
}

@Composable
private fun FormSection(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isError: Boolean,
    supporting: String?,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> moneyInput(v)?.let(onValueChange) },
        label = { Text(label) },
        prefix = { Text("฿ ") },
        singleLine = true,
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun BillEditor(row: BillRow, problem: BillProblem?, onChange: (BillRow) -> Unit, onRemove: () -> Unit) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = row.name,
                onValueChange = { onChange(row.copy(name = safeTake(it, Bill.MAX_NAME_LENGTH))) },
                label = { Text("ชื่อบิล") },
                singleLine = true,
                isError = problem == BillProblem.NAME || problem == BillProblem.DUPLICATE,
                modifier = Modifier.weight(1.4f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = row.amount,
                onValueChange = { v -> moneyInput(v)?.let { onChange(row.copy(amount = it)) } },
                label = { Text("บาท") },
                singleLine = true,
                isError = problem == BillProblem.AMOUNT,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "เอาบิล ${row.name} ออก")
            }
        }
        if (problem != null) {
            Text(problem.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, description: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

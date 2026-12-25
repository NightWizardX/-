package com.nwx.expensetracker.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Bill
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanItem
import com.nwx.expensetracker.data.PlanMath
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.startMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The lists in the form, and what it says about them. */
private enum class ItemKind(val nameLabel: String, val add: String, val noName: String, val sameName: String, val remove: String) {
    BILL("ชื่อบิล", add = "เพิ่มบิล", noName = "ใส่ชื่อบิล", sameName = "ชื่อซ้ำกับบิลอื่น", remove = "เอาบิล %s ออก"),
    POT("ชื่อเงินเก็บ", add = "เพิ่มรายการเก็บ", noName = "ใส่ชื่อเงินเก็บ", sameName = "ชื่อซ้ำกับรายการอื่น", remove = "เอาเงินเก็บ %s ออก"),
}

/** One bill or pot in the form. [key] tells rows apart (new rows have no [id] yet); amounts stay as typed. */
private class ItemRow(val key: Long, val id: Long, name: String, amount: String) {
    val nameField = TextFieldState(name)
    val amountField = TextFieldState(amount)
    val name: String get() = nameField.text.toString()
    val amount: String get() = amountField.text.toString()

    /** Nothing was filled in. The name of the first pot is there from the start, so it doesn't count. */
    fun isBlank(kind: ItemKind): Boolean =
        amount.isBlank() && (name.isBlank() || kind == ItemKind.POT && name.trim() == Pot.DEFAULT_NAME)
}

private val ItemRowsSaver = listSaver<List<ItemRow>, String>(
    save = { rows -> rows.flatMap { listOf(it.key.toString(), it.id.toString(), it.name, it.amount) } },
    restore = { flat ->
        flat.chunked(4).mapNotNull { c ->
            val key = c.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            if (c.size == 4) ItemRow(key, c[1].toLongOrNull() ?: 0L, c[2], c[3]) else null
        }
    },
)

private enum class ItemProblem { NAME, AMOUNT, SAME_NAME }

/** What is wrong with [rows] that have been filled in, by their keys. */
private fun problems(rows: List<ItemRow>): Map<Long, ItemProblem> = buildMap {
    val names = HashSet<String>()
    for (r in rows) {
        val name = r.name.trim()
        when {
            name.isEmpty() -> put(r.key, ItemProblem.NAME)
            Money.parse(r.amount) == null -> put(r.key, ItemProblem.AMOUNT)
            !names.add(name.lowercase()) -> put(r.key, ItemProblem.SAME_NAME)
        }
    }
}

/** What the plan holds back for the [rows] that have an amount; [make] is the constructor of a bill or a pot. */
private fun <T : PlanItem> items(rows: List<ItemRow>, make: (id: Long, name: String, amount: Long, active: Boolean) -> T): List<T> =
    rows.mapNotNull { r -> Money.parse(r.amount)?.let { make(r.id, r.name.trim(), it, true) } }

/** The kinds of [Cycle] the form offers, in the order of its buttons. */
private enum class PayKind(val label: String) {
    MONTHLY("รายเดือน"),
    WEEKLY("รายสัปดาห์"),
    GOVERNMENT("ข้าราชการ"),
}

/** Everything around the plan being edited that the form needs, read once. */
private class PlanContext(
    /** The plan being edited; null for a new one. */
    val existing: Plan?,
    /** For a new plan: the plan running today, which the new one ends (or replaces, if it began today). */
    val current: Plan?,
    /** For a new plan: the one before it. */
    val last: Plan?,
    /** First day of the next plan after this one starts: this one must end before it. */
    val nextStart: LocalDate?,
    /** Recorded from the plan's first day on, for the live preview. */
    val expenses: List<Expense>,
    val incomes: List<Income>,
    val deposits: List<Deposit>,
    /** What the user usually spends per day; null without enough history. */
    val usual: Long?,
)

/**
 * Sets up a new budget period starting today ([planId] null) or edits an existing one: when money
 * comes in, the money there is now, what is held back of it for bills and savings, and what happens to
 * each day's leftover. The bottom bar shows the daily limit these give as they are typed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlanEditScreen(repo: Repository, planId: Long?, today: LocalDate, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = planId == null

    // Saveable so a half-filled form survives the app being killed in the background.
    var loaded by rememberSaveable { mutableStateOf(false) }
    var payKind by rememberSaveable { mutableStateOf(PayKind.MONTHLY) }
    var monthDay by rememberSaveable { mutableIntStateOf(25) }
    var weekDay by rememberSaveable { mutableIntStateOf(DayOfWeek.MONDAY.value) }
    /** yyyy-MM-dd chosen by the user; empty = the day before the next payday. */
    var customEnd by rememberSaveable { mutableStateOf("") }
    val moneyField = rememberTextFieldState()
    val reserveField = rememberTextFieldState()
    var mode by rememberSaveable { mutableStateOf(LeftoverMode.ROLLOVER) }
    var bills by rememberSaveable(stateSaver = ItemRowsSaver) { mutableStateOf(emptyList<ItemRow>()) }
    var pots by rememberSaveable(stateSaver = ItemRowsSaver) { mutableStateOf(emptyList<ItemRow>()) }
    var nextKey by rememberSaveable { mutableLongStateOf(-1L) }
    var showErrors by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    var dayMenu by remember { mutableStateOf(false) }
    val moneyFocus = remember { FocusRequester() }

    fun newRow(name: String = "") = ItemRow(nextKey, 0L, name, "").also { nextKey -= 1 }

    val ctx by rememberData<PlanContext?>(null, planId, today) {
        val all = repo.plans.allPlans()
        val existing = planId?.let { id -> all.firstOrNull { it.id == id } }
        val start = existing?.start ?: today
        val until = start.plusDays(Plan.MAX_DAYS.toLong())
        PlanContext(
            existing = existing,
            current = if (planId == null) all.firstOrNull { today in it } else null,
            last = if (planId == null) all.firstOrNull() else null,
            nextStart = all.filter { it.id != planId && it.start.isAfter(start) }.minOfOrNull { it.start },
            expenses = repo.expenses(start.startMillis(), until.startMillis()),
            incomes = repo.plans.incomes(start.startMillis(), until.startMillis()),
            deposits = repo.plans.deposits(start.startMillis(), until.startMillis()),
            usual = repo.plans.usualDailySpending(today),
        )
    }

    // Fill the form once: from the plan being edited, or from the latest plan for a new period.
    LaunchedEffect(ctx) {
        val c = ctx ?: return@LaunchedEffect
        if (loaded) return@LaunchedEffect
        val base: Plan?
        val initialBills: List<Pair<Bill, Long>>
        val initialPots: List<Pair<Pot, Long>>
        if (planId != null) {
            val p = c.existing
            if (p == null) {
                Toast.makeText(context, "ไม่พบแผนนี้แล้ว", Toast.LENGTH_SHORT).show()
                onDone()
                return@LaunchedEffect
            }
            base = p
            initialBills = readData { repo.plans.planBills(p.id) }
            initialPots = readData { repo.plans.planPots(p.id) }
            moneyField.setTextAndPlaceCursorAtEnd(Money.input(p.startingMoney))
            if (p.end != p.cycle.periodEnd(p.start)) customEnd = p.end.toString()
        } else {
            base = c.last
            initialBills = readData { repo.plans.activeBills().map { it to it.amount } }
            initialPots = readData { repo.plans.activePots().map { it to it.amount } }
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
            reserveField.setTextAndPlaceCursorAtEnd(if (base.reserve > 0) Money.input(base.reserve) else "")
            mode = base.mode
        }
        fun rows(items: List<Pair<PlanItem, Long>>) = items.map { (item, planned) -> ItemRow(item.id, item.id, item.name, Money.input(planned)) }
        bills = rows(initialBills)
        // Someone who just saves only has to fill in how much.
        pots = rows(initialPots).ifEmpty { listOf(newRow(Pot.DEFAULT_NAME)) }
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

    val money = Money.parse(moneyField.text.toString())
    val reserve = moneyOrNothing(reserveField)
    val filledBills = bills.filterNot { it.isBlank(ItemKind.BILL) }
    val filledPots = pots.filterNot { it.isBlank(ItemKind.POT) }
    val billProblems = problems(filledBills)
    val potProblems = problems(filledPots)
    val planBills = items(filledBills, ::Bill)
    val planPots = items(filledPots, ::Pot)
    val billsTotal = planBills.sumOf { it.amount }
    val target = planPots.sumOf { it.amount }
    // A new plan is given what there is now. What was recorded earlier today counts in it as well, so it
    // begins with what there was before that.
    val startingMoney = if (isNew && c != null) money?.let { PlanMath.startingMoney(it, today, c.expenses, c.incomes, c.deposits) } else money
    val draft = if (startingMoney != null && reserve != null) {
        Plan(planId ?: 0L, start, end, cycle, startingMoney, target, reserve, mode)
    } else {
        null
    }
    val status = remember(draft, planBills, planPots, c, today) {
        if (draft == null || c == null) {
            null
        } else {
            PlanMath.status(draft, planBills.map { it to it.amount }, c.expenses, c.incomes, today, planPots.map { it to it.amount }, c.deposits)
        }
    }

    fun save() {
        if (saving || !loaded) return
        showErrors = true
        val d = draft
        when {
            d == null -> Toast.makeText(context, "ตรวจจำนวนเงินอีกครั้ง", Toast.LENGTH_SHORT).show()
            billProblems.isNotEmpty() -> Toast.makeText(context, "ตรวจรายการบิลอีกครั้ง", Toast.LENGTH_SHORT).show()
            potProblems.isNotEmpty() -> Toast.makeText(context, "ตรวจรายการเงินเก็บอีกครั้ง", Toast.LENGTH_SHORT).show()
            status == null || status.forSpending <= 0 ->
                Toast.makeText(context, "เงินไม่พอสำหรับบิล เงินเก็บ และเงินสำรอง", Toast.LENGTH_SHORT).show()
            else -> {
                saving = true
                scope.launch {
                    if (trySave { repo.plans.save(d, planBills, planPots) }) {
                        Toast.makeText(context, if (isNew) "เริ่มแผนแล้ว" else "บันทึกแผนแล้ว", Toast.LENGTH_SHORT).show()
                        onDone()
                    } else {
                        saving = false
                        Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val scroll = rememberScrollState()

    AppScreen(
        title = if (isNew) "ตั้งแผนเก็บเงิน" else "แก้ไขแผน",
        onBack = onDone,
        scrolled = { scroll.canScrollBackward },
        bottomBar = {
            BottomBar {
                PlanPreview(
                    isNew = isNew,
                    draft = draft,
                    status = status,
                    usual = c?.usual,
                    billsTotal = billsTotal,
                    // With several pots, which of them gets less is not for the app to say.
                    onTarget = filledPots.singleOrNull()?.let { pot -> { pot.amountField.setTextAndPlaceCursorAtEnd(Money.input(it)) } },
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { save() },
                    enabled = loaded && !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                ) { Text(if (isNew) "เริ่มแผน" else "บันทึก", style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { padding ->
        if (!loaded) {
            Loading(Modifier.padding(padding))
            return@AppScreen
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scroll)
                .padding(horizontal = sideMargin(), vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            FormSection("เงินเข้าเมื่อไร") {
                ChoiceButtons(PayKind.entries, payKind, PayKind::label, onSelect = {
                    payKind = it
                    customEnd = ""
                })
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
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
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
                    PayKind.WEEKLY -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.values().forEach { dow ->
                            FilterChip(
                                selected = weekDay == dow.value,
                                onClick = {
                                    weekDay = dow.value
                                    customEnd = ""
                                },
                                label = { Text(weekDayLabel(dow.value), modifier = CHIP_TEXT) },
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
                        Text("รอบนี้ ${ThaiDate.range(start, end)} (${ChronoUnit.DAYS.between(start, end) + 1} วัน)")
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

            FormSection(
                if (isNew) "ตอนนี้มีเงินเท่าไร" else "เงินตั้งต้นของรอบ",
                if (isNew) "เช่น เงินเดือนที่เพิ่งเข้า ยังไม่ต้องหักบิลหรือเงินเก็บ แอปหักให้เอง" else null,
            ) {
                MoneyField(
                    state = moneyField,
                    label = "เงินที่มี (ไม่รวมเงินเก็บเดิม)",
                    isError = showErrors && money == null,
                    supporting = when {
                        showErrors && money == null -> "ใส่จำนวนเงินที่มากกว่า 0"
                        isNew && c != null -> recordedToday(
                            spent = PlanMath.spentOn(today, c.expenses),
                            putAside = PlanMath.putAsideOn(today, c.deposits),
                            received = PlanMath.receivedOn(today, c.incomes),
                        )
                        else -> null
                    },
                    modifier = Modifier.focusRequester(moneyFocus),
                )
                // The same salary every period need not be typed again.
                val last = c?.last
                if (last != null && moneyField.text.isEmpty()) {
                    val asBefore = PlanMath.moneyNow(last.startingMoney, today, c.expenses, c.incomes, c.deposits)
                    if (asBefore > 0) {
                        HintWithAction(
                            "รอบก่อนเริ่มด้วย ${Money.format(last.startingMoney)}",
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            action = "ใช้ยอดเดิม",
                            onAction = { moneyField.setTextAndPlaceCursorAtEnd(Money.input(asBefore)) },
                        )
                    }
                }
            }

            FormSection("บิลที่ต้องจ่ายในรอบนี้", "ค่าเช่า ค่าโทรศัพท์ ผ่อนของ ฯลฯ แอปกันเงินไว้ให้ และจำไว้ใช้รอบถัดไป") {
                ItemRows(
                    ItemKind.BILL,
                    bills,
                    problems = if (showErrors) billProblems else emptyMap(),
                    total = billsTotal,
                    onAdd = { bills = bills + newRow() },
                    onRemove = { row -> bills = bills.filter { it.key != row.key } },
                )
            }

            FormSection("เงินที่จะเก็บในรอบนี้", "ฝากธนาคาร กองทุน ทอง ฯลฯ แอปกันเงินไว้ให้เหมือนบิล และจำไว้ใช้รอบถัดไป") {
                ItemRows(
                    ItemKind.POT,
                    pots,
                    problems = if (showErrors) potProblems else emptyMap(),
                    total = target,
                    onAdd = { pots = pots + newRow(if (pots.isEmpty()) Pot.DEFAULT_NAME else "") },
                    onRemove = { row -> pots = pots.filter { it.key != row.key } },
                )
                if (filledPots.isEmpty()) {
                    Text(
                        "เว้นว่างได้ถ้ารอบนี้ยังไม่เก็บ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                MoneyField(
                    state = reserveField,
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
                    description = "วันไหนใช้ไม่หมด ส่วนที่เหลือกลายเป็นเงินเก็บทันที งบวันถัดไปเท่าเดิม",
                    onClick = { mode = LeftoverMode.SAVE },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (pickEnd) {
        DayDialog(
            day = end,
            onDismiss = { pickEnd = false },
            onPicked = {
                customEnd = it.toString()
                pickEnd = false
            },
            title = "วันสุดท้ายของรอบ",
            from = earliestEnd,
            to = latestEnd,
        )
    }
}

/** Why what was recorded today need not be added to the money there is now, or taken off it; null when there is nothing. */
private fun recordedToday(spent: Long, putAside: Long, received: Long): String? {
    val recorded = listOfNotNull(
        "รายจ่าย ${Money.format(spent)}".takeIf { spent > 0 },
        "เงินเก็บ ${Money.format(putAside)}".takeIf { putAside > 0 },
        "เงินเข้า ${Money.format(received)}".takeIf { received > 0 },
    )
    return if (recorded.isEmpty()) null else "ใส่ยอดที่เหลืออยู่ตอนนี้ได้เลย ${recorded.joinToString(" และ")} ที่บันทึกไว้วันนี้ แอปคิดให้เอง"
}

/**
 * The daily limit the form gives, whether the plan works at all, and how it compares with usual spending.
 * [onTarget]: saves less, so that the usual spending is left; null when that is for the user to do.
 */
@Composable
private fun PlanPreview(
    isNew: Boolean,
    draft: Plan?,
    status: PlanStatus?,
    usual: Long?,
    billsTotal: Long,
    onTarget: ((Long) -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    if (draft == null || status == null) {
        Text("ใส่เงินที่มีเพื่อดูว่าใช้ได้วันละเท่าไร", color = cs.onSurfaceVariant)
        return
    }
    val p = status.forSpending
    // For a new plan: what may be saved to leave the usual daily spending, if that is less than planned.
    val suggested = if (isNew && usual != null) {
        PlanMath.targetFor(usual, draft, billsTotal, status.incomes.sumOf { it.amount })?.takeIf { it > 0 && it < draft.target }
    } else {
        null
    }

    @Composable
    fun Advice(text: String, color: Color) = when {
        suggested == null -> HintWithAction(text, color)
        onTarget == null -> HintWithAction("$text · ถ้าเก็บรวม ${Money.format(suggested)} จะพอใช้", color)
        else -> HintWithAction(text, color, action = "เก็บ ${Money.format(suggested)} แทน", onAction = { onTarget(suggested) })
    }

    if (p <= 0) {
        Text(
            if (p == 0L) "ไม่เหลือเงินให้ใช้เลย หลังกันบิล เงินเก็บ และเงินสำรอง"
            else "เงินไม่พอสำหรับบิล เงินเก็บ และเงินสำรอง ขาด ${Money.format(-p)}",
            color = cs.error,
            fontWeight = FontWeight.SemiBold,
        )
        Advice("ลดเงินเก็บหรือเงินสำรอง หรือเอาบิลที่ไม่ต้องจ่ายในรอบนี้ออก", cs.onSurfaceVariant)
        return
    }
    val day = status.today
    val (label, amount) = when {
        day != null -> (if (isNew) "ใช้ได้วันละ" else "งบวันนี้") to day.limit
        status.finished -> "รอบนี้เก็บได้" to status.saved
        else -> "ใช้ได้วันละ" to p / draft.days
    }
    // What the whole period has goes below the amount of a day where large text leaves no room beside it.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) {
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            AnimatedMoney(
                value = amount,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = cs.primary,
            )
        }
        FactsText(
            "ใช้ได้ทั้งรอบ ${Money.format(p)} · ${draft.days} วัน",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
    }
    val limit = day?.limit
    if (limit != null && usual != null && usual > 0) {
        if (limit < usual) {
            val pct = (usual - limit) * 100 / usual
            Advice("ปกติใช้วันละ ${Money.format(usual)} แผนนี้ให้วันละ ${Money.format(limit)} (−$pct%)", cs.error)
        } else {
            FactsText(
                "ปกติใช้วันละ ${Money.format(usual)} · แผนนี้พอใช้ ✓",
                style = MaterialTheme.typography.bodySmall,
                color = cs.primary,
            )
        }
    }
}

/** The amount in a field that may stay empty (0). Null: what is there is no amount. */
internal fun moneyOrNothing(field: TextFieldState): Long? {
    val text = field.text.toString()
    return if (text.isBlank()) 0L else Money.parse(text)
}

/** A line of advice, with a button that follows it when there is an [action]. */
@Composable
private fun HintWithAction(text: String, color: Color, action: String? = null, onAction: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun FormSection(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun MoneyField(
    state: TextFieldState,
    label: String,
    isError: Boolean,
    supporting: String?,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        state = state,
        inputTransformation = MoneyInput,
        lineLimits = TextFieldLineLimits.SingleLine,
        label = { Text(label) },
        prefix = { Text("฿ ") },
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/** The [rows] of a list, a button for another one, and what they come to. */
@Composable
private fun ItemRows(
    kind: ItemKind,
    rows: List<ItemRow>,
    problems: Map<Long, ItemProblem>,
    total: Long,
    onAdd: () -> Unit,
    onRemove: (ItemRow) -> Unit,
) {
    rows.forEach { row -> key(row.key) { ItemEditor(kind, row, problems[row.key], onRemove = { onRemove(row) }) } }
    // The sum goes below the button rather than break in two where large text leaves no room beside it.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(enabled = rows.size < PlanItem.MAX_COUNT, onClick = onAdd) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(kind.add)
        }
        if (total > 0) {
            Text("รวม ${Money.format(total)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ItemEditor(kind: ItemKind, row: ItemRow, problem: ItemProblem?, onRemove: () -> Unit) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                state = row.nameField,
                inputTransformation = atMost(PlanItem.MAX_NAME_LENGTH),
                lineLimits = TextFieldLineLimits.SingleLine,
                label = { Text(kind.nameLabel) },
                isError = problem == ItemProblem.NAME || problem == ItemProblem.SAME_NAME,
                modifier = Modifier.weight(1.4f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                state = row.amountField,
                inputTransformation = MoneyInput,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = { Text("บาท") },
                isError = problem == ItemProblem.AMOUNT,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = kind.remove.format(row.name))
            }
        }
        if (problem != null) {
            Text(
                when (problem) {
                    ItemProblem.NAME -> kind.noName
                    ItemProblem.AMOUNT -> "ใส่จำนวนเงินที่มากกว่า 0"
                    ItemProblem.SAME_NAME -> kind.sameName
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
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

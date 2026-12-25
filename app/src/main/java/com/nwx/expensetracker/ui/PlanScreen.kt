package com.nwx.expensetracker.ui

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Bar
import com.nwx.expensetracker.data.BillStatus
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.Deposit
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.MAX_NOTE_LENGTH
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Pot
import com.nwx.expensetracker.data.PotStatus
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.toLocalDateTime
import com.nwx.expensetracker.data.toMillis
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs

internal fun planRange(plan: Plan): String = ThaiDate.range(plan.start, plan.end)

private val DAY_NAMES = listOf("จันทร์", "อังคาร", "พุธ", "พฤหัสฯ", "ศุกร์", "เสาร์", "อาทิตย์")

internal fun monthDayLabel(day: Int): String = if (day == 31) "สิ้นเดือน" else "ทุกวันที่ $day"

internal fun weekDayLabel(day: Int): String = DAY_NAMES[day - 1]

internal fun cycleLabel(cycle: Cycle): String = when (cycle) {
    is Cycle.Monthly -> "เงินเข้า" + if (cycle.day == 31) "สิ้นเดือน" else "ทุกวันที่ ${cycle.day}"
    is Cycle.Weekly -> "เงินเข้าทุกวัน" + weekDayLabel(cycle.day.value)
    Cycle.GovernmentSalary -> "เงินเข้าวันเงินเดือนข้าราชการออก"
}

/** Putting money into [pot], in words. The first pot is just called savings, which there is no need to say twice. */
internal fun savingInto(pot: Pot): String = if (pot.name == Pot.DEFAULT_NAME) "เก็บเงิน" else "เก็บเงิน: ${pot.name}"

/** What a finished (or, while it runs, the current) period saves, against its target. */
internal fun savedText(status: PlanStatus): String {
    val saved = status.saved
    val target = status.plan.target
    return when {
        saved < 0 -> "ใช้เกินแผน ${Money.format(-saved)}"
        target == 0L -> "เก็บได้ ${Money.format(saved)}"
        saved >= target -> "เก็บได้ ${Money.format(saved)} · ถึงเป้า ${Money.format(target)} ✓"
        else -> "เก็บได้ ${Money.format(saved)} · ต่ำกว่าเป้า ${Money.format(target - saved)}"
    }
}

/** Shown on the dashboard until the user starts a plan or closes it. */
@Composable
internal fun PlanInviteCard(onStart: () -> Unit, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(start = 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🐷 ตั้งงบรายวันเพื่อเก็บเงิน",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "ไม่ต้องแสดงอีก") }
            }
            Text(
                "บอกเงินที่มี วันเงินเข้า บิล และเงินที่อยากเก็บ แอปจะบอกทุกวันว่าใช้ได้อีกเท่าไร " +
                    "ถ้าไม่ใช้เกินงบของแต่ละวัน สิ้นรอบจะเก็บได้ตามเป้า",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 16.dp),
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onStart) { Text("ตั้งแผนเก็บเงิน") }
        }
    }
}

/** The result of a period that has ended. Each action is left out when it is null. */
@Composable
internal fun PlanFinishedCard(
    status: PlanStatus,
    onNewPlan: (() -> Unit)?,
    onOpen: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    /** Name the period in the title; off where the screen already shows it. */
    showRange: Boolean = true,
) {
    val reached = status.saved >= status.plan.target && status.saved >= 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(start = 16.dp, end = if (onDismiss != null) 0.dp else 16.dp, top = if (onDismiss != null) 0.dp else 16.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${if (reached) "🎉" else "🙂"} ${if (showRange) "รอบ ${planRange(status.plan)} " else "รอบนี้"}จบแล้ว",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "ปิด") }
                }
            }
            Spacer(Modifier.height(4.dp))
            FactsText(
                savedText(status),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.SemiBold,
            )
            if (onNewPlan != null || onOpen != null) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onNewPlan != null) Button(onClick = onNewPlan) { Text("เริ่มรอบใหม่") }
                    if (onOpen != null) TextButton(onClick = onOpen) { Text("ดูสรุป") }
                }
            }
        }
    }
}

private class PlanScreenData(
    /** The plan shown; null when there is none. */
    val status: PlanStatus?,
    /** It is the latest plan, so a new period can follow it. */
    val isLatest: Boolean,
    val history: List<PlanStatus>,
    /** All that was ever put into each pot, by its id; empty for an earlier plan, whose page is about that period. */
    val putAside: Map<Long, Long>,
)

/**
 * One budget plan: today's budget, savings, each day's limit against what was spent, bills, money in, and
 * (for the current plan) the periods before it. [planId]: null = the current plan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(
    repo: Repository,
    planId: Long?,
    today: LocalDate,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onNewPlan: () -> Unit,
    onOpenPlan: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by repo.changes.collectAsState()
    val data by rememberData<PlanScreenData?>(null, planId, today, version) {
        val all = repo.plans.allPlans()
        val plan = if (planId != null) all.firstOrNull { it.id == planId } else all.firstOrNull { today in it } ?: all.firstOrNull()
        PlanScreenData(
            status = plan?.let { repo.plans.status(it, today) },
            isLatest = plan != null && plan.id == all.first().id,
            history = if (planId != null) emptyList() else all
                .filter { it.id != plan?.id && it.end.isBefore(today) }
                .take(12)
                .map { repo.plans.status(it, today) },
            putAside = if (planId != null) emptyMap() else repo.plans.putAside(),
        )
    }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingIncome by rememberSaveable { mutableStateOf(false) }
    var deletingIncome by remember { mutableStateOf<Income?>(null) }
    /** The pot that money was put into, or [ANY_POT] to choose one; null while not asking. */
    var puttingAside by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingDeposit by remember { mutableStateOf<Deposit?>(null) }

    val scroll = rememberScrollState()

    AppScreen(
        title = "แผนเก็บเงิน",
        onBack = onBack,
        scrolled = { scroll.canScrollBackward },
        actions = {
            val s = data?.status
            if (s != null) {
                IconButton(onClick = { onEdit(s.plan.id) }) { Icon(Icons.Filled.Edit, contentDescription = "แก้ไขแผน") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "เพิ่มเติม") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("เริ่มรอบใหม่วันนี้") },
                            onClick = {
                                menu = false
                                onNewPlan()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("ลบแผนนี้") },
                            onClick = {
                                menu = false
                                confirmDelete = true
                            },
                        )
                    }
                }
            }
        },
    ) { bars ->
        val d = data
        when {
            d == null -> Loading(Modifier.padding(bars))
            d.status == null -> NoPlanYet(Modifier.padding(bars), onNewPlan)
            // Laid out only once there is something in it: until then it would forget how far it was scrolled.
            else -> PlanDetails(
                data = d,
                status = d.status,
                today = today,
                scroll = scroll,
                padding = contentPadding(bars, top = 4.dp),
                onNewPlan = onNewPlan,
                onEdit = { onEdit(d.status.plan.id) },
                onAddIncome = { addingIncome = true },
                onDeleteIncome = { deletingIncome = it },
                onPutAside = { puttingAside = it?.pot?.id ?: ANY_POT },
                onDeleteDeposit = { deletingDeposit = it },
                onOpenPlan = onOpenPlan,
            )
        }
    }

    /** Now, or noon of an earlier day. */
    fun timeOn(date: LocalDate): Long = LocalDateTime.of(date, if (date == today) LocalTime.now() else LocalTime.NOON).toMillis()

    val status = data?.status
    if (addingIncome && status != null) {
        val plan = status.plan
        IncomeDialog(
            today = today,
            from = plan.start,
            to = minOf(today, plan.end),
            onDismiss = { addingIncome = false },
            onSave = { amount, date, note ->
                addingIncome = false
                val time = timeOn(date)
                scope.launch {
                    val saved = trySave { repo.plans.saveIncome(Income(amount = amount, time = time, note = note)) }
                    Toast.makeText(context, if (saved) "บันทึกเงินเข้า ${Money.format(amount)} แล้ว" else SAVE_FAILED, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    val pots = status?.pots.orEmpty().filter { puttingAside == ANY_POT || it.pot.id == puttingAside }
    if (pots.isNotEmpty() && status != null) {
        DepositDialog(
            pots = pots,
            finished = status.finished,
            today = today,
            from = status.plan.start,
            to = minOf(today, status.plan.end),
            onDismiss = { puttingAside = null },
            onSave = { pot, amount, date ->
                puttingAside = null
                val deposit = Deposit(potId = pot.id, amount = amount, time = timeOn(date))
                scope.launch {
                    val saved = trySave { repo.plans.saveDeposit(deposit) }
                    Toast.makeText(context, if (saved) "บันทึกเงินเก็บ ${Money.format(amount)} แล้ว" else SAVE_FAILED, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    /** Asks before something is taken out of the plan again. */
    @Composable
    fun DeleteDialog(title: String, text: String, onClose: () -> Unit, delete: () -> Unit) = AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onClose()
                scope.launch {
                    if (!trySave { delete() }) Toast.makeText(context, DELETE_FAILED, Toast.LENGTH_LONG).show()
                }
            }) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("ยกเลิก") } },
    )

    deletingIncome?.let { income ->
        DeleteDialog(
            title = "ลบเงินเข้า ${Money.format(income.amount)}?",
            text = "งบของแต่ละวันจะคิดใหม่โดยไม่มีเงินก้อนนี้",
            onClose = { deletingIncome = null },
            delete = { repo.plans.deleteIncome(income.id) },
        )
    }

    deletingDeposit?.let { deposit ->
        DeleteDialog(
            title = "ลบเงินเก็บ ${Money.format(deposit.amount)}?",
            text = "ยอดที่เก็บแล้วและงบของแต่ละวันจะคิดใหม่โดยไม่มีเงินก้อนนี้",
            onClose = { deletingDeposit = null },
            delete = { repo.plans.deleteDeposit(deposit.id) },
        )
    }

    if (confirmDelete && status != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("ลบแผนรอบ ${planRange(status.plan)}?") },
            text = { Text("ลบเฉพาะแผน (เงินตั้งต้น บิล และเงินที่จะเก็บของรอบนี้) รายจ่าย เงินเข้า และเงินที่เก็บแล้วยังอยู่ครบ") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        if (trySave { repo.plans.delete(status.plan.id) }) {
                            onBack()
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

@Composable
private fun NoPlanYet(modifier: Modifier, onNewPlan: () -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("🐷", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("ยังไม่มีแผนเก็บเงิน", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "บอกเงินที่มีตอนนี้ วันเงินเข้า บิล และเงินที่อยากเก็บ แอปจะคิดให้ว่าแต่ละวันใช้ได้เท่าไร " +
                "ถ้าไม่ใช้เกินงบของแต่ละวัน สิ้นรอบจะเก็บได้ตามเป้า",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onNewPlan) { Text("เริ่มตั้งแผน") }
    }
}

@Composable
private fun PlanDetails(
    data: PlanScreenData,
    status: PlanStatus,
    today: LocalDate,
    scroll: ScrollState,
    padding: PaddingValues,
    onNewPlan: () -> Unit,
    onEdit: () -> Unit,
    onAddIncome: () -> Unit,
    onDeleteIncome: (Income) -> Unit,
    /** Null: into a pot still to be chosen. */
    onPutAside: (PotStatus?) -> Unit,
    onDeleteDeposit: (Deposit) -> Unit,
    onOpenPlan: (Long) -> Unit,
) {
    val plan = status.plan
    val day = status.today
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("รอบ ${planRange(plan)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FactsText(
                buildString {
                    when {
                        day != null -> append("วันที่ ${plan.days - day.daysLeft + 1} จาก ${plan.days}")
                        status.finished -> append("จบแล้ว")
                        else -> append("เริ่ม ${ThaiDate.long(plan.start)}")
                    }
                    append(" · ")
                    append(cycleLabel(plan.cycle))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            day != null -> Appear { TodayBudgetCard(status) }
            status.finished -> Appear { PlanFinishedCard(status, onNewPlan = if (data.isLatest) onNewPlan else null, showRange = false) }
        }

        // The card above has said what is wrong; this is what can be done about it.
        if (day != null && day.left < 0) {
            SectionCard(title = "ทางเลือกตอนนี้") {
                Text(
                    "บันทึกเงินเข้าถ้ามี หรือปรับเงินเก็บและเงินสำรองของรอบนี้ แล้วแอปจะคิดงบของวันที่เหลือให้ใหม่",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onAddIncome) { Text("บันทึกเงินเข้า") }
                    OutlinedButton(onClick = onEdit) { Text("ปรับแผน") }
                }
            }
        }

        SavingsCard(status, data.putAside, today, onPutAside = onPutAside, onDelete = onDeleteDeposit, onEdit = onEdit)

        MoneyCard(status)

        if (status.days.isNotEmpty()) {
            SectionCard(title = "งบแต่ละวันเทียบกับที่ใช้จริง") {
                val days = status.days
                val bars = remember(days) {
                    val step = if (days.size <= 10) 1 else (days.size + 6) / 7
                    days.mapIndexed { i, d -> Bar(d.date.dayOfMonth.toString(), d.spent, ThaiDate.long(d.date), i % step == 0) }
                }
                val limits = remember(days) { days.map { it.limit } }
                BarChart(bars, limits = limits)
            }
        }

        SectionCard(title = "บิลของรอบนี้") {
            if (status.bills.isEmpty()) {
                Text("ไม่มีบิลในรอบนี้", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            status.bills.forEach { BillStatusRow(it) }
            Text(
                "ตอนบันทึกรายจ่าย เลือก \"จ่ายบิล\" แล้วรายการนั้นจะไม่ลดงบรายวัน",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        SectionCard(title = "เงินเข้าระหว่างรอบ") {
            if (status.incomes.isEmpty()) {
                Text(
                    "ยังไม่มี · เงินที่ได้ระหว่างรอบ เช่น งานเสริม ทำให้งบรายวันเพิ่มตั้งแต่วันที่ได้รับ " +
                        "ส่วนเงินเดือนที่เริ่มรอบใหม่ ให้เริ่มรอบใหม่แทน",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            status.incomes.forEach { income ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "+${Money.format(income.amount)}",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            ThaiDate.relative(income.time.toLocalDateTime().toLocalDate(), today) +
                                (if (income.note.isNotBlank()) " · ${income.note}" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeleteIncome(income) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "ลบเงินเข้า ${Money.format(income.amount)}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!today.isBefore(plan.start)) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onAddIncome) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("เงินเข้า")
                }
            }
        }

        if (data.history.isNotEmpty()) {
            SectionCard(title = "รอบที่ผ่านมา") {
                data.history.forEach { h ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenPlan(h.plan.id) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(planRange(h.plan), fontWeight = FontWeight.Medium)
                            Text(
                                savedText(h),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

/** Where the money for the period goes: P = M + I − B − G − E, and what has been spent of it. */
@Composable
private fun MoneyCard(status: PlanStatus) {
    val plan = status.plan
    val income = status.incomes.sumOf { it.amount }
    val bills = status.bills.sumOf { if (it.isPaid) it.paid else it.planned }
    val spent = status.days.sumOf { it.spent }
    val day = status.today
    SectionCard(title = "เงินของรอบนี้") {
        MoneyLine("เงินตั้งต้น", Money.format(plan.startingMoney))
        if (income > 0) MoneyLine("เงินเข้าระหว่างรอบ", "+" + Money.format(income))
        if (bills > 0) MoneyLine("บิล", "−" + Money.format(bills))
        if (plan.target > 0) MoneyLine("เงินเก็บ", "−" + Money.format(plan.target))
        if (plan.reserve > 0) MoneyLine("เงินสำรอง (ไม่แตะ)", "−" + Money.format(plan.reserve))
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        MoneyLine("ใช้ได้ทั้งรอบ", Money.format(status.forSpending), bold = true)
        MoneyLine("ใช้ไปแล้ว", Money.format(spent))
        if (day != null) {
            if (day.savedExtra > 0) MoneyLine("กันเป็นเงินเก็บเพิ่มแล้ว", Money.format(day.savedExtra))
            MoneyLine(
                if (day.left >= 0) "เหลือใช้ถึงสิ้นรอบ" else "ใช้เกินแผน",
                Money.format(abs(day.left)),
                bold = true,
                color = if (day.left < 0) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        } else if (status.finished) {
            MoneyLine("เก็บได้", Money.format(status.saved), bold = true)
        }
        Text(
            "เงินที่เหลือของแต่ละวัน: " + when (plan.mode) {
                LeftoverMode.ROLLOVER -> "ทบไปวันถัดไป"
                LeftoverMode.SAVE -> "กันเป็นเงินเก็บเพิ่ม"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun MoneyLine(label: String, value: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    // The label and its amount are one stop for a screen reader.
    Row(Modifier.padding(vertical = 2.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = color, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
        Text(value, color = color, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** A tick for what is done, an empty circle for what isn't. The text beside it says the same. */
@Composable
private fun DoneMark(done: Boolean) {
    if (done) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    } else {
        Box(
            Modifier
                .padding(2.dp)
                .size(20.dp)
                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
    }
}

/** What the period puts aside: like the bills, but ticked off here, because it isn't an expense. */
@Composable
private fun SavingsCard(
    status: PlanStatus,
    /** All that was ever put into each pot, by its id. */
    putAside: Map<Long, Long>,
    today: LocalDate,
    onPutAside: (PotStatus?) -> Unit,
    onDelete: (Deposit) -> Unit,
    onEdit: () -> Unit,
) {
    val pots = status.pots
    val due = pots.any { it.due > 0 }
    // Nothing has come in yet that could be put aside.
    val begun = !today.isBefore(status.plan.start)
    SectionCard(title = "เงินเก็บของรอบนี้") {
        if (pots.isEmpty()) {
            Text("ยังไม่ได้ตั้งว่ารอบนี้จะเก็บเท่าไร", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!status.finished) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onEdit) { Text("ตั้งเงินเก็บ") }
            }
        }
        pots.forEach { p ->
            PotStatusRow(
                p,
                // The sum below is all there is to say about a single pot.
                total = if (putAside.size > 1) putAside[p.pot.id] else null,
                onPutAside = if (begun && p.due > 0) { { onPutAside(p) } } else null,
                onDelete = onDelete,
            )
        }
        if (due) {
            Text(
                "เงินส่วนนี้กันออกจากงบรายวันแล้ว โอนเข้าบัญชีเงินเก็บเมื่อไร กด \"เก็บแล้ว\"",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (putAside.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            MoneyLine("เก็บแล้วรวมทุกรอบ", Money.format(putAside.values.sum()), bold = true, color = MaterialTheme.colorScheme.primary)
        }
        if (begun && pots.isNotEmpty() && !due) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onPutAside(null) }) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("เก็บเพิ่ม")
            }
        }
    }
}

@Composable
private fun PotStatusRow(
    p: PotStatus,
    /** All that was ever put into it; null to leave that out. */
    total: Long?,
    onPutAside: (() -> Unit)?,
    onDelete: (Deposit) -> Unit,
) {
    val done = p.due == 0L
    val single = p.deposits.singleOrNull()?.takeIf { done }
    val state = listOfNotNull(
        when {
            single != null -> "เก็บแล้ว ${ThaiDate.dayMonth(single.day())}"
            p.deposits.isEmpty() -> "ยังไม่ได้เก็บ"
            done -> "เก็บแล้ว ${p.deposits.size} ครั้ง"
            else -> "เก็บแล้ว ${Money.format(p.putAside)}"
        },
        "เหลืออีก ${Money.format(p.due)}".takeIf { !done && p.deposits.isNotEmpty() },
        "ตั้งไว้ ${Money.format(p.planned)}".takeIf { done && p.planned > 0 && p.putAside != p.planned },
        total?.let { "สะสม ${Money.format(it)}" },
        single?.note?.ifBlank { null },
    ).joinToString(" · ")
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // The empty circle asks for a tap as much as the button does.
    val tick = if (onPutAside == null) Modifier.semantics(mergeDescendants = true) {}
    else Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "เก็บแล้ว", onClick = onPutAside)
    Row(tick.padding(vertical = 6.dp)) {
        DoneMark(done)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.pot.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(Money.format(if (done) p.putAside else p.planned), fontWeight = FontWeight.SemiBold)
            }
            when {
                single != null -> DepositRow(p, single, state, onDelete)
                // The button is below the amount, and below the words too where they leave no room beside them.
                onPutAside != null -> FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    FactsText(state, style = small, color = muted)
                    FilledTonalButton(
                        onClick = onPutAside,
                        modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End).width(IntrinsicSize.Max),
                    ) { Text("เก็บแล้ว") }
                }
                else -> FactsText(state, style = small, color = muted)
            }
            if (single == null) {
                p.deposits.forEach { d ->
                    val facts = listOfNotNull(ThaiDate.dayMonth(d.day()), Money.format(d.amount), d.note.ifBlank { null })
                    DepositRow(p, d, facts.joinToString(" · "), onDelete)
                }
            }
        }
    }
}

/** What there is to say about money put aside, and a way to take that back. */
@Composable
private fun DepositRow(p: PotStatus, deposit: Deposit, facts: String, onDelete: (Deposit) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FactsText(
            facts,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onDelete(deposit) }) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "ลบ${p.pot.name} ${Money.format(deposit.amount)} ${ThaiDate.dayMonth(deposit.day())}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Deposit.day(): LocalDate = time.toLocalDateTime().toLocalDate()

@Composable
private fun BillStatusRow(b: BillStatus) {
    Row(Modifier.padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        DoneMark(b.isPaid)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(b.bill.name, fontWeight = FontWeight.Medium)
            val paidOn = b.paidOn
            Text(
                if (paidOn == null) "ยังไม่จ่าย"
                else "จ่ายแล้ว ${ThaiDate.dayMonth(paidOn)}" + if (b.paid != b.planned) " · ตั้งไว้ ${Money.format(b.planned)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(Money.format(if (b.isPaid) b.paid else b.planned), fontWeight = FontWeight.SemiBold)
    }
}

/** Stands for no pot in particular: the dialog asks which. No pot has this id. */
private const val ANY_POT = 0L

/** Money put into one of [pots], on a day from [from] to [to]. What the plan holds back for it is filled in. */
@Composable
private fun DepositDialog(
    pots: List<PotStatus>,
    /** The period is over: nothing changes in its daily budget any more. */
    finished: Boolean,
    today: LocalDate,
    from: LocalDate,
    to: LocalDate,
    onDismiss: () -> Unit,
    onSave: (pot: Pot, amount: Long, date: LocalDate) -> Unit,
) {
    var chosen by rememberSaveable { mutableLongStateOf(pots.first().pot.id) }
    val pot = pots.firstOrNull { it.pot.id == chosen } ?: pots.first()
    val due = pot.due
    val amountField = rememberTextFieldState(if (due > 0) Money.input(due) else "")
    var day by rememberSaveable { mutableLongStateOf(to.toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    var picking by remember { mutableStateOf(false) }
    val amount = Money.parse(amountField.text.toString())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (due > 0) savingInto(pot.pot) else "เก็บเพิ่ม") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pots.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pots.forEach { p ->
                            FilterChip(
                                selected = p == pot,
                                onClick = { chosen = p.pot.id },
                                label = { Text(p.pot.name, modifier = CHIP_TEXT) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    state = amountField,
                    inputTransformation = MoneyInput,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = { Text("จำนวนเงิน (บาท)") },
                    prefix = { Text("฿ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                AssistChip(
                    onClick = { picking = true },
                    label = { Text(ThaiDate.relative(date, today), modifier = CHIP_TEXT) },
                    leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                )
                if (!finished) {
                    val beyond = (amount ?: 0L) - due
                    Text(
                        when {
                            due == 0L -> "มากกว่าที่ตั้งไว้ งบรายวันอาจลดลง"
                            beyond > 0 -> "เกินที่กันไว้ ${Money.format(beyond)} งบรายวันอาจลดลง"
                            else -> "เงินก้อนนี้กันไว้แล้ว งบรายวันไม่เปลี่ยน"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null, onClick = { amount?.let { onSave(pot.pot, it, date) } }) { Text("เก็บแล้ว") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )

    if (picking) {
        DayDialog(
            day = date,
            onDismiss = { picking = false },
            onPicked = {
                day = it.toEpochDay()
                picking = false
            },
            title = "วันที่เก็บเงิน",
            from = from,
            to = to,
        )
    }
}

/** Money received during the period, on a day from [from] to [to]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncomeDialog(
    today: LocalDate,
    from: LocalDate,
    to: LocalDate,
    onDismiss: () -> Unit,
    onSave: (amount: Long, date: LocalDate, note: String) -> Unit,
) {
    val amountField = rememberTextFieldState()
    val noteField = rememberTextFieldState()
    var day by rememberSaveable { mutableLongStateOf(to.toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    var picking by remember { mutableStateOf(false) }
    val amount = Money.parse(amountField.text.toString())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("เงินเข้า") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    state = amountField,
                    inputTransformation = MoneyInput,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = { Text("จำนวนเงิน (บาท)") },
                    prefix = { Text("฿ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    state = noteField,
                    inputTransformation = atMost(MAX_NOTE_LENGTH),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    label = { Text("ที่มา (ไม่บังคับ)") },
                    placeholder = { Text("เช่น งานเสริม, ขายของ") },
                )
                AssistChip(
                    onClick = { picking = true },
                    label = { Text(ThaiDate.relative(date, today), modifier = CHIP_TEXT) },
                    leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                )
                Text(
                    "งบรายวันเพิ่มขึ้นตั้งแต่วันที่ได้รับ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null, onClick = { amount?.let { onSave(it, date, noteField.text.trim().toString()) } }) { Text("บันทึก") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )

    if (picking) {
        DayDialog(
            day = date,
            onDismiss = { picking = false },
            onPicked = {
                day = it.toEpochDay()
                picking = false
            },
            title = "วันที่ได้รับเงิน",
            from = from,
            to = to,
        )
    }
}

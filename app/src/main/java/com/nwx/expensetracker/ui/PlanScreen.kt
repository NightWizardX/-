package com.nwx.expensetracker.ui

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Bar
import com.nwx.expensetracker.data.BillStatus
import com.nwx.expensetracker.data.Cycle
import com.nwx.expensetracker.data.DayBudget
import com.nwx.expensetracker.data.Income
import com.nwx.expensetracker.data.LeftoverMode
import com.nwx.expensetracker.data.MAX_NOTE_LENGTH
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Plan
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.toLocalDateTime
import com.nwx.expensetracker.data.toMillis
import com.nwx.expensetracker.data.toUtcMillis
import com.nwx.expensetracker.data.utcToLocalDate
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs

/** "25 พ.ย. – 24 ธ.ค. 69"; both years when the period runs into the next year. */
internal fun planRange(start: LocalDate, end: LocalDate): String =
    if (start.year == end.year) "${ThaiDate.dayMonth(start)} – ${ThaiDate.short(end)}"
    else "${ThaiDate.short(start)} – ${ThaiDate.short(end)}"

internal fun planRange(plan: Plan): String = planRange(plan.start, plan.end)

private val DAY_NAMES = listOf("จันทร์", "อังคาร", "พุธ", "พฤหัสฯ", "ศุกร์", "เสาร์", "อาทิตย์")

internal fun monthDayLabel(day: Int): String = if (day == 31) "สิ้นเดือน" else "ทุกวันที่ $day"

internal fun weekDayLabel(day: Int): String = DAY_NAMES[day - 1]

internal fun cycleLabel(cycle: Cycle): String = when (cycle) {
    is Cycle.Monthly -> "เงินเข้า" + if (cycle.day == 31) "สิ้นเดือน" else "ทุกวันที่ ${cycle.day}"
    is Cycle.Weekly -> "เงินเข้าทุกวัน" + weekDayLabel(cycle.day.value)
    Cycle.GovernmentSalary -> "เงินเข้าวันเงินเดือนข้าราชการออก"
}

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

/** The card's emoji: how much of today's limit is used. */
private fun planMood(day: DayBudget): String = when {
    day.limit == 0L -> if (day.spent > 0) "😱" else "😶"
    day.spent > day.limit -> "😱"
    day.spent * 10 > day.limit * 8 -> "😬"
    day.spent * 2 > day.limit -> "🙂"
    else -> "😎"
}

/** "อีก 22 วันเงินเข้า · เป้า ฿3,000 ✓" */
private fun planOutlook(status: PlanStatus, day: DayBudget): String = buildString {
    append(if (day.daysLeft == 1) "พรุ่งนี้เงินเข้า" else "อีก ${day.daysLeft} วันเงินเข้า")
    val target = status.plan.target
    when {
        day.left < 0 && target > 0 -> append(" · ขาดจากเป้า ${Money.format(-day.left)}")
        day.left < 0 -> append(" · ใช้เกินแผน ${Money.format(-day.left)}")
        target > 0 -> append(" · เป้า ${Money.format(target)} ✓")
    }
    if (day.savedExtra > 0) append(" · เก็บเพิ่มแล้ว ${Money.format(day.savedExtra)}")
}

/** While a plan runs: what is left to spend today, on the dashboard and the plan screen. */
@Composable
internal fun TodayBudgetCard(status: PlanStatus, onClick: (() -> Unit)? = null) {
    val day = status.today ?: return
    val cs = MaterialTheme.colorScheme
    val onHero = cs.onPrimary
    val over = day.remaining < 0
    val ratio = when {
        day.limit > 0 -> day.spent.toFloat() / day.limit
        day.spent > 0 -> 1f
        else -> 0f
    }
    val animRatio by animateFloatAsState(
        targetValue = ratio.coerceIn(0f, 1f),
        animationSpec = tween(1000, easing = FastOutSlowInEasing),
        label = "todayRatio",
    )
    // Green (the card's own color) → yellow from 80% of the limit → red once over it.
    val barColor by animateColorAsState(
        when {
            over -> Color(0xFFFFCDD2)
            ratio >= 0.8f -> Color(0xFFFFE082)
            else -> onHero
        },
        label = "todayColor",
    )
    val shape = RoundedCornerShape(24.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(cs.tertiary, cs.primary)))
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (over) "วันนี้ใช้เกินลิมิต" else "วันนี้ใช้ได้อีก",
                        style = MaterialTheme.typography.labelLarge,
                        color = onHero,
                        modifier = Modifier.weight(1f),
                    )
                    MoodEmoji(planMood(day))
                }
                AnimatedMoney(
                    value = abs(day.remaining),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = onHero,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "ลิมิตวันนี้ ${Money.format(day.limit)} · ใช้ไป ${Money.format(day.spent)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = onHero.copy(alpha = 0.9f),
                )
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { animRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = barColor,
                    trackColor = onHero.copy(alpha = 0.25f),
                    strokeCap = StrokeCap.Round,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .background(onHero.copy(alpha = 0.18f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        planOutlook(status, day),
                        style = MaterialTheme.typography.labelMedium,
                        color = onHero,
                        fontWeight = if (day.left < 0) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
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
                "บอกเงินที่มี วันเงินเข้า บิล และเป้าที่อยากเก็บ แอปจะบอกทุกวันว่าใช้ได้อีกเท่าไร " +
                    "ถ้าไม่ใช้เกินลิมิตของแต่ละวัน สิ้นรอบจะเก็บได้ตามเป้า",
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
            Text(savedText(status), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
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
)

/**
 * One budget plan: today's budget, each day's limit against what was spent, bills, money in, and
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
        )
    }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addingIncome by rememberSaveable { mutableStateOf(false) }
    var deletingIncome by remember { mutableStateOf<Income?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("แผนเก็บเงิน") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                },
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
            )
        },
    ) { padding ->
        val d = data
        when {
            d == null -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            d.status == null -> NoPlanYet(Modifier.padding(padding), onNewPlan)
            else -> PlanDetails(
                data = d,
                status = d.status,
                today = today,
                modifier = Modifier.padding(padding),
                onNewPlan = onNewPlan,
                onEdit = { onEdit(d.status.plan.id) },
                onAddIncome = { addingIncome = true },
                onDeleteIncome = { deletingIncome = it },
                onOpenPlan = onOpenPlan,
            )
        }
    }

    val status = data?.status
    if (addingIncome && status != null) {
        val plan = status.plan
        IncomeDialog(
            from = plan.start,
            to = minOf(today, plan.end),
            onDismiss = { addingIncome = false },
            onSave = { amount, date, note ->
                addingIncome = false
                val time = LocalDateTime.of(date, if (date == today) LocalTime.now() else LocalTime.NOON).toMillis()
                scope.launch {
                    val saved = trySave { repo.plans.saveIncome(Income(amount = amount, time = time, note = note)) }
                    Toast.makeText(context, if (saved) "บันทึกเงินเข้า ${Money.format(amount)} แล้ว" else SAVE_FAILED, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    deletingIncome?.let { income ->
        AlertDialog(
            onDismissRequest = { deletingIncome = null },
            title = { Text("ลบเงินเข้า ${Money.format(income.amount)}?") },
            text = { Text("ลิมิตรายวันจะคิดใหม่โดยไม่มีเงินก้อนนี้") },
            confirmButton = {
                TextButton(onClick = {
                    deletingIncome = null
                    scope.launch {
                        if (!trySave { repo.plans.deleteIncome(income.id) }) Toast.makeText(context, DELETE_FAILED, Toast.LENGTH_LONG).show()
                    }
                }) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingIncome = null }) { Text("ยกเลิก") } },
        )
    }

    if (confirmDelete && status != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("ลบแผนรอบ ${planRange(status.plan)}?") },
            text = { Text("ลบเฉพาะแผน (เงินตั้งต้น บิล และเป้าของรอบนี้) รายจ่ายและเงินเข้าที่บันทึกไว้ยังอยู่ครบ") },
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
            "บอกเงินที่มีตอนนี้ วันเงินเข้า บิล และเป้าที่อยากเก็บ แอปจะคิดให้ว่าแต่ละวันใช้ได้เท่าไร " +
                "ถ้าไม่ใช้เกินลิมิตของแต่ละวัน สิ้นรอบจะเก็บได้ตามเป้า",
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
    modifier: Modifier,
    onNewPlan: () -> Unit,
    onEdit: () -> Unit,
    onAddIncome: () -> Unit,
    onDeleteIncome: (Income) -> Unit,
    onOpenPlan: (Long) -> Unit,
) {
    val plan = status.plan
    val day = status.today
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("รอบ ${planRange(plan)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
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

        if (day != null && day.left < 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("เงินสำหรับใช้ของรอบนี้หมดแล้ว", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "ใช้เกินแผนไป ${Money.format(-day.left)} ถ้าไม่มีเงินเข้าเพิ่ม เงินเก็บรอบนี้จะต่ำกว่าเป้า " +
                            "บันทึกเงินเข้าถ้ามี หรือปรับเป้าและเงินสำรองของรอบนี้",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onAddIncome) { Text("+ เงินเข้า") }
                        OutlinedButton(onClick = onEdit) { Text("ปรับแผน") }
                    }
                }
            }
        }

        MoneyCard(status)

        if (status.days.isNotEmpty()) {
            SectionCard(title = "ลิมิตเทียบกับที่ใช้จริง") {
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
                "ตอนบันทึกรายจ่าย เลือก \"จ่ายบิล\" แล้วรายการนั้นจะไม่ลดลิมิตรายวัน",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        SectionCard(title = "เงินเข้าระหว่างรอบ") {
            if (status.incomes.isEmpty()) {
                Text(
                    "ยังไม่มี · เงินที่ได้ระหว่างรอบ เช่น งานเสริม ทำให้ลิมิตเพิ่มตั้งแต่วันที่ได้รับ " +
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
                        Icon(Icons.Filled.Delete, contentDescription = "ลบเงินเข้า ${Money.format(income.amount)}")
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
        MoneyLine("บิล", "−" + Money.format(bills))
        MoneyLine("เป้าเก็บเงิน", "−" + Money.format(plan.target))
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
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = color, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
        Text(value, color = color, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun BillStatusRow(b: BillStatus) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (b.isPaid) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = "จ่ายแล้ว",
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
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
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

/** Money received during the period, on a day from [from] to [to]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IncomeDialog(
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
                    label = { Text(ThaiDate.relative(date)) },
                    leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                )
                Text(
                    "ลิมิตรายวันเพิ่มขึ้นตั้งแต่วันที่ได้รับ",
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
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.toUtcMillis(),
            selectableDates = DateRangeSelectable(from, to),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = it.utcToLocalDate().toEpochDay() }
                    picking = false
                }) { Text("ตกลง") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("ยกเลิก") } },
        ) { DatePicker(state = state) }
    }
}

/** Lets a date picker choose only days from [from] to [to]. */
@OptIn(ExperimentalMaterial3Api::class)
internal class DateRangeSelectable(private val from: LocalDate, private val to: LocalDate) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
        val d = utcTimeMillis.utcToLocalDate()
        return !d.isBefore(from) && !d.isAfter(to)
    }

    override fun isSelectableYear(year: Int): Boolean = year in from.year..to.year
}

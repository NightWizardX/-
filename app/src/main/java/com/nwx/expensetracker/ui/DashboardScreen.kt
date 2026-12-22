package com.nwx.expensetracker.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.BarSpan
import com.nwx.expensetracker.data.CategoryTotal
import com.nwx.expensetracker.data.DashboardData
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.TIME_FORMAT
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.categoryOf
import com.nwx.expensetracker.data.toLocalDateTime
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

/** The daily budget card's data: the current or just-finished plan, and which card the user closed. */
private class PlanCardData(val status: PlanStatus?, val dismissed: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    repo: Repository,
    period: Period,
    today: LocalDate,
    onPeriodChange: (Period) -> Unit,
    onAdd: () -> Unit,
    onSlip: () -> Unit,
    onEdit: (Long) -> Unit,
    onSettings: () -> Unit,
    onPlan: () -> Unit,
    onNewPlan: () -> Unit,
) {
    val context = LocalContext.current
    val version by repo.changes.collectAsState()
    val data by rememberData<DashboardData?>(null, period, version) { repo.dashboard(period) }
    val planCard by rememberData<PlanCardData?>(null, today, version) {
        PlanCardData(repo.plans.dashboardStatus(today), repo.planCardDismissed)
    }
    val listState = rememberLazyListState()
    var filterCategory by rememberSaveable(period) { mutableStateOf<Long?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var dragX by remember { mutableFloatStateOf(0f) }

    val shift: (Int) -> Unit = { n ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onPeriodChange(period.shift(n))
    }
    // [onFailed] brings the swiped row back.
    val onDelete: (Expense, onFailed: () -> Unit) -> Unit = { e, onFailed ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            if (!trySave { repo.deleteExpense(e.id) }) {
                onFailed()
                Toast.makeText(context, DELETE_FAILED, Toast.LENGTH_LONG).show()
                return@launch
            }
            val result = snackbar.showSnackbar(
                message = "ลบ ${Money.format(e.amount)} แล้ว",
                actionLabel = "เลิกทำ",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && !trySave { repo.restoreExpense(e) }) {
                Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
            }
        }
    }

    AppScreen(
        title = "รายจ่ายของฉัน",
        onBack = null,
        scrolled = { listState.canScrollBackward },
        actions = {
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "ตั้งค่า") }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            // Side by side, so that they cover as little of the list as they can.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FloatingActionButton(
                    onClick = onSlip,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ) { Icon(ReceiptIcon, contentDescription = "บันทึกจากรูปสลิป") }
                val atTop by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex < 2 } }
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    expanded = atTop,
                    // Screen readers read the icon: Material hides the text from them, which goes when scrolling.
                    icon = { Icon(Icons.Filled.Add, contentDescription = "บันทึกรายจ่าย") },
                    text = { Text("บันทึกรายจ่าย") },
                )
            }
        },
    ) { bars ->
        // No list before there is something in it: an empty one would forget how far it was scrolled.
        val d = data
        if (d == null) {
            Loading(Modifier.padding(bars))
            return@AppScreen
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // Swipe left/right anywhere (except on a transaction row) to change period.
                .pointerInput(period) {
                    val threshold = 72.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { dragX = 0f },
                        onDragEnd = {
                            when {
                                dragX > threshold -> shift(-1)
                                dragX < -threshold -> shift(1)
                            }
                            dragX = 0f
                        },
                        onDragCancel = { dragX = 0f },
                    ) { change, amount ->
                        change.consume()
                        dragX += amount
                    }
                },
            contentPadding = contentPadding(bars, top = 4.dp, bottom = 96.dp), // clear of the floating buttons
        ) {
            // The plan card shares the first item with the period selector: a card that loads in as
            // an item of its own above the first one would be put above the visible part of the list.
            item(key = "type") {
                Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    planCard?.let { card ->
                        PlanCardSlot(
                            card = card,
                            onOpen = onPlan,
                            onNewPlan = onNewPlan,
                            onDismiss = { id -> repo.planCardDismissed = id },
                        )
                    }
                    ChoiceButtons(PeriodType.entries, period.type, PeriodType::label, onSelect = { type ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPeriodChange(
                            if (type == PeriodType.RANGE) Period(type, period.start, period.end)
                            else Period.of(type, period.anchor())
                        )
                    })
                }
            }
            item(key = "nav") {
                Box(
                    Modifier
                        .padding(vertical = 4.dp)
                        .graphicsLayer {
                            translationX = dragX * 0.4f
                            alpha = 1f - (abs(dragX) / 500f).coerceAtMost(0.5f)
                        }
                ) {
                    PeriodNavigator(
                        period = period,
                        today = today,
                        onShift = shift,
                        onPick = { showPicker = true },
                        onToday = { onPeriodChange(Period.of(period.type, LocalDate.now())) },
                    )
                }
            }

            item(key = "summary") {
                Appear { SummaryCard(d, period) }
            }
            if (d.total > 0) {
                item(key = "bars") {
                    Box(
                        Modifier
                            .animateItem()
                            .padding(top = CARD_GAP)
                    ) {
                        Appear(delayMillis = 100) {
                            SectionCard(title = barTitle(period.barSpan)) {
                                BarChart(d.bars, average = d.avgPerBar, per = period.barSpan.label)
                            }
                        }
                    }
                }
                item(key = "categories") {
                    Box(
                        Modifier
                            .animateItem()
                            .padding(top = CARD_GAP)
                    ) {
                        Appear(delayMillis = 200) {
                            CategoryCard(d, filterCategory) { id ->
                                filterCategory = if (filterCategory == id) null else id
                            }
                        }
                    }
                }
            }
            transactionList(
                d = d,
                filter = filterCategory,
                listState = listState,
                onEdit = onEdit,
                onDelete = onDelete,
                onClearFilter = { filterCategory = null },
            )
        }
    }

    if (showPicker) {
        PeriodPickerDialog(
            period = period,
            onDismiss = { showPicker = false },
            onPicked = {
                showPicker = false
                onPeriodChange(it)
            },
        )
    }
}

/** Today's budget while a plan runs, the result once it ends, or an invitation to start one. */
@Composable
private fun PlanCardSlot(card: PlanCardData, onOpen: () -> Unit, onNewPlan: () -> Unit, onDismiss: (Long) -> Unit) {
    val status = card.status
    when {
        status == null -> if (card.dismissed != Repository.INVITE_DISMISSED) {
            Appear { PlanInviteCard(onStart = onNewPlan, onDismiss = { onDismiss(Repository.INVITE_DISMISSED) }) }
        }
        status.finished -> if (card.dismissed != status.plan.id) {
            Appear { PlanFinishedCard(status, onNewPlan = onNewPlan, onOpen = onOpen, onDismiss = { onDismiss(status.plan.id) }) }
        }
        status.today != null -> Appear { TodayBudgetCard(status, onClick = onOpen) }
    }
}

private val CARD_GAP = 12.dp

private fun barTitle(span: BarSpan) = when (span) {
    BarSpan.HOUR -> "รายจ่ายตามช่วงเวลาของวัน"
    BarSpan.DAY -> "รายจ่ายรายวัน"
    BarSpan.MONTH -> "รายจ่ายรายเดือน"
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun PeriodNavigator(period: Period, today: LocalDate, onShift: (Int) -> Unit, onPick: () -> Unit, onToday: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onShift(-1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "ก่อนหน้า")
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "เลือกช่วงเวลา", role = Role.Button, onClick = onPick)
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.DateRange,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                // The label slides in the direction you moved in time.
                AnimatedContent(
                    targetState = period,
                    transitionSpec = {
                        val forward = targetState.start > initialState.start
                        (slideInHorizontally(tween(300)) { w -> if (forward) w else -w } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(300)) { w -> if (forward) -w else w } + fadeOut(tween(200)))
                    },
                    label = "periodLabel",
                ) { p ->
                    Text(
                        p.label(),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { onShift(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "ถัดไป")
            }
        }
        if (period.type != PeriodType.RANGE && today !in period) {
            TextButton(onClick = onToday, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when (period.type) {
                        PeriodType.DAY -> "กลับไปวันนี้"
                        PeriodType.WEEK -> "กลับไปสัปดาห์นี้"
                        PeriodType.YEAR -> "กลับไปปีนี้"
                        else -> "กลับไปเดือนนี้"
                    }
                )
            }
        }
    }
}

private fun prevName(type: PeriodType) = when (type) {
    PeriodType.DAY -> "เมื่อวาน"
    PeriodType.WEEK -> "สัปดาห์ก่อน"
    PeriodType.MONTH -> "เดือนก่อน"
    PeriodType.YEAR -> "ปีก่อน"
    PeriodType.RANGE -> "ช่วงก่อนหน้า"
}

private fun moodEmoji(d: DashboardData, period: Period): String {
    if (d.periodBudget > 0) {
        val ratio = d.total.toFloat() / d.periodBudget
        return when {
            ratio > 1f -> "😱"
            ratio > 0.8f -> "😬"
            ratio > 0.5f -> "🙂"
            else -> "😎"
        }
    }
    return when {
        d.total == 0L -> "🌱"
        d.prevTotal == 0L -> "💸"
        d.total < d.prevTotal -> "😊"
        d.total > d.prevTotal -> "😅"
        else -> "🙂"
    }
}

/** Gradient hero card with a count-up total, an animated budget bar, and bubbles that drift a little whenever [period] changes. */
@Composable
private fun SummaryCard(d: DashboardData, period: Period) {
    val cs = MaterialTheme.colorScheme
    val onHero = cs.onPrimary
    // They come to rest: moving on and on would distract from the numbers and use up the battery.
    var driftTo by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(period) { driftTo = 1f - driftTo }
    val drift by animateFloatAsState(driftTo, tween(4_000), label = "drift")

    Card(
        // One stop for a screen reader.
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(cs.primary, cs.tertiary)))
                .drawBehind {
                    val bubble = shadeUnder(onHero, 0.08f)
                    drawCircle(
                        bubble,
                        radius = size.height * 0.75f,
                        center = Offset(size.width * (0.92f - 0.08f * drift), size.height * (0.05f + 0.15f * drift)),
                    )
                    drawCircle(
                        bubble,
                        radius = size.height * 0.35f,
                        center = Offset(size.width * (0.10f + 0.06f * drift), size.height * (1.05f - 0.1f * drift)),
                    )
                    drawCircle(
                        bubble,
                        radius = size.height * 0.12f,
                        center = Offset(size.width * (0.55f + 0.1f * drift), size.height * (0.25f + 0.2f * drift)),
                    )
                }
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ใช้ไปทั้งหมด",
                        style = MaterialTheme.typography.labelLarge,
                        color = onHero,
                        modifier = Modifier.weight(1f),
                    )
                    MoodEmoji(moodEmoji(d, period))
                }
                AnimatedMoney(
                    value = d.total,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = onHero,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append("${d.expenses.size} รายการ")
                        when {
                            period.type == PeriodType.YEAR -> append(" · เฉลี่ย ${Money.format(d.avgPerMonth)}/เดือน")
                            period.days > 1 -> append(" · เฉลี่ย ${Money.format(d.avgPerDay)}/วัน")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = onHero.copy(alpha = 0.9f),
                )
                Spacer(Modifier.height(10.dp))
                ComparePill(d.total, d.prevTotal, prevName(period.type), onHero)

                val budget = d.periodBudget
                if (budget > 0) {
                    Spacer(Modifier.height(14.dp))
                    val budgetName = if (period.type == PeriodType.YEAR) "งบทั้งปี" else "งบเดือนนี้"
                    val ratio = d.total.toFloat() / budget
                    val over = d.total > budget
                    val barColor by animateColorAsState(
                        if (over) redBeside(onHero) else onHero,
                        label = "budgetColor",
                    )
                    Meter(ratio, color = barColor, track = onHero.copy(alpha = 0.25f), height = 10.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (over) "เกิน$budgetName ${Money.format(d.total - budget)} ($budgetName ${Money.format(budget)})"
                        else "$budgetName ${Money.format(budget)} · เหลือ ${Money.format(budget - d.total)} (${(ratio * 100).toInt()}%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = onHero,
                        fontWeight = if (over) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/** Emoji that pops in with a springy bounce whenever the mood changes. */
@Composable
internal fun MoodEmoji(emoji: String) {
    var shown by rememberSaveable { mutableStateOf("") }
    val scale = remember { Animatable(if (shown == emoji) 1f else 0f) }
    LaunchedEffect(emoji) {
        if (shown == emoji) return@LaunchedEffect
        shown = emoji
        scale.snapTo(0.3f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessLow))
    }
    // For the eye only: what it stands for is said in words beside it.
    Text(emoji, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.scale(scale.value).clearAndSetSemantics {})
}

@Composable
private fun ComparePill(total: Long, prev: Long, prevName: String, onHero: Color) {
    val text = if (prev == 0L) {
        "$prevName ไม่มีรายจ่าย"
    } else {
        val diff = total - prev
        val pct = abs(diff * 100 / prev)
        when {
            diff > 0 -> "▲ ใช้มากกว่า$prevName $pct% (${Money.format(prev)})"
            diff < 0 -> "▼ ใช้น้อยกว่า$prevName $pct% เก่งมาก!"
            else -> "เท่ากับ$prevName"
        }
    }
    Pill(text, onHero)
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun CategoryCard(d: DashboardData, selected: Long?, onSelect: (Long) -> Unit) {
    val selectedIndex = d.byCategory.indexOfFirst { it.category.id == selected }.takeIf { it >= 0 }
    SectionCard(title = "แยกตามหมวดหมู่") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            DonutChart(
                slices = d.byCategory.map { Color(it.category.color) to it.total },
                modifier = Modifier.size(190.dp),
                selectedIndex = selectedIndex,
                onSliceClick = { i -> onSelect(d.byCategory[i].category.id) },
            ) {
                AnimatedContent(
                    targetState = selectedIndex?.let { d.byCategory[it] },
                    transitionSpec = {
                        (fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 0.8f)) togetherWith
                            (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.8f))
                    },
                    label = "donutCenter",
                ) { ct ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (ct == null) {
                            Text("${d.byCategory.size} หมวด", style = MaterialTheme.typography.labelMedium)
                            AnimatedMoney(
                                value = d.total,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                compact = true,
                            )
                        } else {
                            Text(ct.category.emoji, style = MaterialTheme.typography.headlineSmall)
                            Text(
                                ct.category.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                Money.compact(ct.total),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        d.byCategory.forEachIndexed { i, ct ->
            CategoryRow(ct, d.total, selected == ct.category.id, index = i) { onSelect(ct.category.id) }
        }
        Text(
            "แตะกราฟหรือหมวดหมู่เพื่อกรองรายการด้านล่าง",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun CategoryRow(ct: CategoryTotal, total: Long, selected: Boolean, index: Int, onClick: () -> Unit) {
    val share = if (total > 0) ct.total.toFloat() / total else 0f
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        label = "rowBg",
    )
    val badgeScale by animateFloatAsState(
        if (selected) 1.15f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "badge",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.scale(badgeScale)) { CategoryBadge(ct.category, 36.dp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ct.category.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(Money.format(ct.total), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The bars fill one after another, shortly after the card appears.
                Meter(
                    share,
                    color = Color(ct.category.color),
                    track = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f),
                    height = 6.dp,
                    delayMillis = 250 + index * 80,
                )
                Text(
                    "  ${(share * 100).toInt()}% · ${ct.count} ครั้ง",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun LazyListScope.transactionList(
    d: DashboardData,
    filter: Long?,
    listState: LazyListState,
    onEdit: (Long) -> Unit,
    onDelete: (Expense, onFailed: () -> Unit) -> Unit,
    onClearFilter: () -> Unit,
) {
    val list = if (filter == null) d.expenses else d.expenses.filter { it.categoryId == filter }
    item(key = "list-title") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .animateItem()
                .padding(top = 24.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (filter == null) "รายการทั้งหมด"
                    else "รายการ: ${categoryOf(filter, d.categories).name}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                if (list.isNotEmpty()) {
                    Text(
                        "ปัดรายการไปทางซ้ายเพื่อลบ · ปัดที่ว่างเพื่อเปลี่ยนช่วงเวลา",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (filter != null) {
                IconButton(onClick = onClearFilter) { Icon(Icons.Filled.Close, contentDescription = "ล้างตัวกรอง") }
            }
        }
    }
    if (list.isEmpty()) {
        item(key = "empty") { EmptyState(Modifier.animateItem()) }
        return
    }
    var rowIndex = 0
    val byDay = list.groupBy { it.time.toLocalDateTime().toLocalDate() }
    byDay.forEach { (day, dayItems) ->
        item(key = "day-$day") {
            Row(
                Modifier
                    .animateItem()
                    .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp)
                    .semantics(mergeDescendants = true) { heading() }
            ) {
                Text(
                    ThaiDate.relative(day),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                    Money.format(dayItems.sumOf { it.amount }),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        dayItems.forEachIndexed { i, e ->
            val stagger = rowIndex.coerceAtMost(8) * 50
            rowIndex++
            item(key = e.id) {
                // Rows make an entrance with the screen or a new period; one that is scrolled to is just there.
                val scrolledTo = remember { Snapshot.withoutReadObservation { listState.isScrollInProgress } }
                Box(
                    Modifier
                        .animateItem()
                        .padding(top = if (i == 0) 0.dp else ListItemDefaults.SegmentedGap)
                ) {
                    Appear(delayMillis = stagger, enabled = !scrolledTo) {
                        SwipeableExpenseRow(e, d, ListItemDefaults.segmentedShapes(i, dayItems.size), onEdit, onDelete)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        repeat(3) {
            rise.animateTo(-14f, tween(700, easing = FastOutSlowInEasing))
            rise.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "🧾",
            style = MaterialTheme.typography.displayMedium,
            modifier = Modifier.graphicsLayer { translationY = rise.value.dp.toPx() }.clearAndSetSemantics {},
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "ยังไม่มีรายจ่ายในช่วงนี้\nกดปุ่ม \"บันทึกรายจ่าย\" เพื่อเริ่มจดได้เลย",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableExpenseRow(
    e: Expense,
    d: DashboardData,
    shapes: ListItemShapes,
    onEdit: (Long) -> Unit,
    onDelete: (Expense, onFailed: () -> Unit) -> Unit,
) {
    // Not a saved state: "undo" puts the row back under the same key, where a saved "swiped away"
    // would delete it once more.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val scope = rememberCoroutineScope()
    val delete by rememberUpdatedState {
        // Brings the row back if it couldn't be deleted.
        onDelete(e) { scope.launch { state.reset() } }
    }
    // The box calls onDismiss again whenever it is given another one, so it always gets this one.
    val onDismiss = remember { { _: SwipeToDismissBoxValue -> delete() } }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = onDismiss,
        backgroundContent = {
            // Nothing behind a row that isn't being swiped: it would show at the corners of a pressed one.
            val swiped by remember(state) { derivedStateOf { state.dismissDirection != SwipeToDismissBoxValue.Settled } }
            if (!swiped) return@SwipeToDismissBox
            val armed = state.targetValue == SwipeToDismissBoxValue.EndToStart
            val bg by animateColorAsState(
                if (armed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.errorContainer,
                label = "swipeBg",
            )
            val iconScale by animateFloatAsState(
                if (armed) 1.3f else 0.9f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "swipeIcon",
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(bg, shapes.shape)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "ลบ",
                    tint = if (armed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.scale(iconScale),
                )
            }
        },
    ) {
        ExpenseRow(
            e,
            d,
            shapes,
            onEdit,
            // A screen reader can't swipe the row; it offers this instead.
            Modifier.semantics {
                customActions = listOf(CustomAccessibilityAction("ลบ") { delete(); true })
            },
        )
    }
}

@Composable
private fun ExpenseRow(e: Expense, d: DashboardData, shapes: ListItemShapes, onEdit: (Long) -> Unit, modifier: Modifier = Modifier) {
    val cat = categoryOf(e.categoryId, d.categories)
    SegmentedListItem(
        onClick = { onEdit(e.id) },
        shapes = shapes,
        modifier = modifier.fillMaxWidth(),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { CategoryBadge(cat) },
        supportingContent = {
            Text(
                // A no-break space: large text wraps before the time, not within it.
                "${cat.name} · ${e.time.toLocalDateTime().format(TIME_FORMAT)}\u00A0น." + when {
                    e.billId != null -> " · จ่ายบิล"
                    e.excluded -> " · ไม่นับในงบ"
                    else -> ""
                }
            )
        },
        trailingContent = {
            Text(
                Money.format(e.amount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
    ) {
        Text(e.note.ifBlank { cat.name }, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PeriodPickerDialog(period: Period, onDismiss: () -> Unit, onPicked: (Period) -> Unit) {
    if (period.type == PeriodType.RANGE) {
        DayRangeDialog(period.start, period.end, onDismiss) { first, last -> onPicked(Period(PeriodType.RANGE, first, last)) }
    } else {
        DayDialog(
            day = period.start,
            onDismiss = onDismiss,
            onPicked = { onPicked(Period.of(period.type, it)) },
            title = when (period.type) {
                PeriodType.WEEK -> "เลือกวันในสัปดาห์ที่จะดู"
                PeriodType.MONTH -> "เลือกวันในเดือนที่จะดู"
                PeriodType.YEAR -> "เลือกวันในปีที่จะดู"
                else -> "เลือกวันที่จะดู"
            },
        )
    }
}

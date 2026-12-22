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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.BarSpan
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.CategoryTotal
import com.nwx.expensetracker.data.DashboardData
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.Period
import com.nwx.expensetracker.data.PeriodType
import com.nwx.expensetracker.data.PlanStatus
import com.nwx.expensetracker.data.Repository
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.categoryOf
import com.nwx.expensetracker.data.toLocalDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** How many of the expenses recorded last are shown near the top. */
private const val LATEST_COUNT = 3

/** What the dashboard shows whatever the period: how the plan is doing, and the expenses recorded last. */
private class Overview(plan: PlanStatus?, closedCard: Long, val latest: List<Expense>) {
    /** The plan that today is in. Today's budget is what matters then, so its card is the one that stands out. */
    val running: PlanStatus? = plan?.takeIf { it.today != null }

    /** The plan that has ended, until its card is closed or a new one starts. */
    val ended: PlanStatus? = plan?.takeIf { it.finished && it.plan.id != closedCard }

    val invite: Boolean = plan == null && closedCard != Repository.INVITE_DISMISSED
}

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
    val data by rememberData<DashboardData?>(null, period, today, version) { repo.dashboard(period, today) }
    val overview by rememberData<Overview?>(null, today, version) {
        Overview(repo.plans.dashboardStatus(today), repo.planCardDismissed, repo.latestExpenses(LATEST_COUNT))
    }
    val listState = rememberLazyListState()
    var filterCategory by rememberSaveable(period) { mutableStateOf<Long?>(null) }
    // The kind of period that is being chosen: "เลือกเอง" is asked for its days before it replaces the one shown.
    var choosing by rememberSaveable { mutableStateOf<PeriodType?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // What was deleted while the snackbar shows. There is one snackbar for all of it, and one "undo".
    val deleted = remember { mutableListOf<Expense>() }
    var undo by remember { mutableStateOf<Job?>(null) }
    // [onFailed] brings the swiped row back.
    val onDelete: (Expense, onFailed: () -> Unit) -> Unit = { e, onFailed ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            if (!trySave { repo.deleteExpense(e.id) }) {
                onFailed()
                Toast.makeText(context, DELETE_FAILED, Toast.LENGTH_LONG).show()
                return@launch
            }
            deleted += e
            undo?.cancel()
            undo = launch {
                val result = snackbar.showSnackbar(
                    message = if (deleted.size == 1) "ลบ ${Money.format(e.amount)} แล้ว"
                    else "ลบ ${deleted.size} รายการแล้ว รวม ${Money.format(deleted.sumOf { it.amount })}",
                    actionLabel = "เลิกทำ",
                    duration = SnackbarDuration.Long, // 10 seconds: time to notice what a stray finger did
                )
                val undone = deleted.toList()
                deleted.clear()
                if (result == SnackbarResult.ActionPerformed && !trySave { repo.restoreExpenses(undone) }) {
                    Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
                }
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
            val atTop by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex < 2 } }
            RecordButtons(expanded = atTop, onAdd = onAdd, onSlip = onSlip)
        },
    ) { bars ->
        // No list before all that is in it is there: an empty one would forget how far it was scrolled, and
        // what comes later would push away what is being looked at.
        val d = data
        val o = overview
        if (d == null || o == null) {
            Loading(Modifier.padding(bars))
            return@AppScreen
        }
        val days = remember(d, filterCategory) {
            d.expenses.filter { filterCategory == null || it.categoryId == filterCategory }.groupBy { it.day() }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding(bars, top = 4.dp, bottom = 96.dp), // clear of the floating buttons
        ) {
            fun latest() = latestExpenses(
                latest = o.latest,
                categories = d.categories,
                today = today,
                onEdit = onEdit,
                onDelete = onDelete,
                // The list at the end has them all, if it is about the same days.
                onShowAll = if (d.expenses.size > o.latest.size && o.latest.any { it.day() in d.period }) {
                    { scope.launch { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - listSize(days)) } }
                } else {
                    null
                },
            )

            // Always there, even with nothing in it: a card that came in above the first item would be put
            // above the visible part of the list.
            item(key = "plan") {
                when {
                    o.running != null -> Appear { TodayBudgetCard(o.running, onOpen = onPlan) }
                    o.ended != null -> Appear {
                        PlanFinishedCard(
                            o.ended,
                            onNewPlan = onNewPlan,
                            onOpen = onPlan,
                            onDismiss = { repo.planCardDismissed = o.ended.plan.id },
                        )
                    }
                }
            }
            if (o.running != null) latest()
            item(key = "type") {
                ChoiceButtons(
                    PeriodType.entries, period.type, PeriodType::label,
                    onSelect = { type ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (type == PeriodType.RANGE) choosing = type else onPeriodChange(Period.of(type, period.anchor(today)))
                    },
                    modifier = Modifier
                        .animateItem()
                        .padding(top = if (o.running != null || o.ended != null) 20.dp else 0.dp),
                )
            }
            item(key = "nav") {
                PeriodNavigator(
                    period = period,
                    today = today,
                    onShift = { n ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPeriodChange(period.shift(n))
                    },
                    onPick = { choosing = period.type },
                    onToday = { onPeriodChange(Period.of(period.type, today)) },
                    modifier = Modifier
                        .animateItem()
                        .padding(vertical = 4.dp),
                )
            }
            item(key = "summary") {
                Box(Modifier.animateItem()) {
                    Appear { if (o.running != null) SummaryCard(d, today) else BigSummaryCard(d, today) }
                }
            }
            if (o.running == null) latest()
            if (o.invite) {
                item(key = "invite") {
                    Box(
                        Modifier
                            .animateItem()
                            .padding(top = if (o.latest.isEmpty()) CARD_GAP else 20.dp)
                    ) {
                        Appear { PlanInviteCard(onStart = onNewPlan, onDismiss = { repo.planCardDismissed = Repository.INVITE_DISMISSED }) }
                    }
                }
            }
            if (d.total > 0) {
                item(key = "bars") {
                    Box(
                        Modifier
                            .animateItem()
                            .padding(top = if (o.running != null || o.latest.isEmpty() || o.invite) CARD_GAP else 20.dp)
                    ) {
                        Appear(delayMillis = 100) {
                            SectionCard(title = barTitle(d.period.barSpan)) {
                                BarChart(d.bars, average = d.avgPerBar, per = d.period.barSpan.label)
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
            allExpenses(
                d = d,
                days = days,
                filter = filterCategory,
                today = today,
                listState = listState,
                onEdit = onEdit,
                onDelete = onDelete,
                onClearFilter = { filterCategory = null },
            )
        }
    }

    choosing?.let { type ->
        PeriodDialog(
            type = type,
            shown = period,
            today = today,
            onDismiss = { choosing = null },
            onPicked = {
                choosing = null
                onPeriodChange(it)
            },
        )
    }
}

private fun Expense.day(): LocalDate = time.toLocalDateTime().toLocalDate()

/** The two ways to record an expense. Their names go while the list is scrolled: they cover part of it. */
@Composable
private fun RecordButtons(expanded: Boolean, onAdd: () -> Unit, onSlip: () -> Unit) {
    // Side by side; where large text leaves no room for that, one above the other.
    FlowRow(
        modifier = Modifier.padding(start = 32.dp), // the margins at both sides of the screen
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Screen readers read the icons: Material hides the texts from them.
        ExtendedFloatingActionButton(
            onClick = onSlip,
            expanded = expanded,
            containerColor = MaterialTheme.colorScheme.primaryContainer, // the invitation it may lie on is secondaryContainer
            icon = { Icon(ReceiptIcon, contentDescription = "บันทึกจากรูปสลิป") },
            text = { Text("สลิป") },
        )
        ExtendedFloatingActionButton(
            onClick = onAdd,
            expanded = expanded,
            containerColor = MaterialTheme.colorScheme.primary,
            icon = { Icon(Icons.Filled.Add, contentDescription = "บันทึกรายจ่าย") },
            text = { Text("บันทึกรายจ่าย") },
        )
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
private fun PeriodNavigator(
    period: Period,
    today: LocalDate,
    onShift: (Int) -> Unit,
    onPick: () -> Unit,
    onToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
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

/** What was recorded last, whatever the day: to see at once that it is right, and to put it right if not. */
private fun LazyListScope.latestExpenses(
    latest: List<Expense>,
    categories: Map<Long, Category>,
    today: LocalDate,
    onEdit: (Long) -> Unit,
    onDelete: (Expense, onFailed: () -> Unit) -> Unit,
    onShowAll: (() -> Unit)?,
) {
    if (latest.isEmpty()) return
    item(key = "latest-title") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .animateItem()
                .padding(top = 8.dp)
                .heightIn(min = 48.dp),
        ) {
            Text(
                "รายการล่าสุด",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (onShowAll != null) TextButton(onClick = onShowAll) { Text("ดูทั้งหมด") }
        }
    }
    latest.forEachIndexed { i, e ->
        item(key = "latest-${e.id}") {
            Box(
                Modifier
                    .animateItem()
                    .padding(top = if (i == 0) 0.dp else ListItemDefaults.SegmentedGap)
            ) {
                Appear(delayMillis = 50 * (i + 1)) {
                    ExpenseRow(
                        e, categories, ListItemDefaults.segmentedShapes(i, latest.size), onEdit, onDelete,
                        day = e.day().takeIf { it != today }?.let { ThaiDate.brief(it, today) },
                    )
                }
            }
        }
    }
}

/** How many items [allExpenses] puts at the end of the screen. */
private fun listSize(days: Map<LocalDate, List<Expense>>): Int =
    1 + if (days.isEmpty()) 1 else days.size + days.values.sumOf { it.size }

/** The expenses of the period, or those of one category ([filter]), by day. */
private fun LazyListScope.allExpenses(
    d: DashboardData,
    days: Map<LocalDate, List<Expense>>,
    filter: Long?,
    today: LocalDate,
    listState: LazyListState,
    onEdit: (Long) -> Unit,
    onDelete: (Expense, onFailed: () -> Unit) -> Unit,
    onClearFilter: () -> Unit,
) {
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
                Text(
                    d.period.label() + if (days.isEmpty()) "" else " · ปัดรายการไปทางซ้ายเพื่อลบ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (filter != null) {
                IconButton(onClick = onClearFilter) { Icon(Icons.Filled.Close, contentDescription = "ล้างตัวกรอง") }
            }
        }
    }
    if (days.isEmpty()) {
        item(key = "empty") { EmptyState(Modifier.animateItem()) }
        return
    }
    var rowIndex = 0
    days.forEach { (day, dayItems) ->
        item(key = "day-$day") {
            Row(
                Modifier
                    .animateItem()
                    .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp)
                    .semantics(mergeDescendants = true) { heading() }
            ) {
                Text(
                    ThaiDate.relative(day, today),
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
                        ExpenseRow(e, d.categories, ListItemDefaults.segmentedShapes(i, dayItems.size), onEdit, onDelete)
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

/** Chooses the days, or the week, month or year, to look at. [shown]: those looked at so far. */
@Composable
private fun PeriodDialog(type: PeriodType, shown: Period, today: LocalDate, onDismiss: () -> Unit, onPicked: (Period) -> Unit) {
    when (type) {
        PeriodType.DAY, PeriodType.WEEK -> DayDialog(
            day = shown.anchor(today),
            onDismiss = onDismiss,
            onPicked = { onPicked(Period.of(type, it)) },
            title = if (type == PeriodType.DAY) "เลือกวันที่จะดู" else "เลือกวันในสัปดาห์ที่จะดู",
        )
        PeriodType.MONTH -> MonthDialog(YearMonth.from(shown.start), YearMonth.from(today), onDismiss) { onPicked(Period.of(type, it.atDay(1))) }
        PeriodType.YEAR -> YearDialog(shown.start.year, today.year, onDismiss) { onPicked(Period.of(type, LocalDate.of(it, 1, 1))) }
        PeriodType.RANGE -> DayRangeDialog(shown.start, shown.end, onDismiss) { first, last -> onPicked(Period(type, first, last)) }
    }
}

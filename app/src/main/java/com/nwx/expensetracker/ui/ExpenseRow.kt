package com.nwx.expensetracker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.Expense
import com.nwx.expensetracker.data.Money
import com.nwx.expensetracker.data.TIME_FORMAT
import com.nwx.expensetracker.data.categoryOf
import com.nwx.expensetracker.data.toLocalDateTime
import kotlinx.coroutines.launch

/**
 * An expense in a list. Tapping it opens it, and a swipe to the left deletes it: [onDelete] gets what brings
 * the row back, should that fail. [day] is said before the time where the list doesn't tell the day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpenseRow(
    e: Expense,
    categories: Map<Long, Category>,
    shapes: ListItemShapes,
    onEdit: (Long) -> Unit,
    onDelete: (Expense, onFailed: () -> Unit) -> Unit,
    day: String? = null,
) {
    // Not a saved state: "undo" puts the row back under the same key, where a saved "swiped away"
    // would delete it once more.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val scope = rememberCoroutineScope()
    val delete by rememberUpdatedState { onDelete(e) { scope.launch { state.reset() } } }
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
        val cat = categoryOf(e.categoryId, categories)
        SegmentedListItem(
            onClick = { onEdit(e.id) },
            shapes = shapes,
            modifier = Modifier
                .fillMaxWidth()
                // A screen reader can't swipe the row; it offers this instead.
                .semantics { customActions = listOf(CustomAccessibilityAction("ลบ") { delete(); true }) },
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = { CategoryBadge(cat) },
            supportingContent = {
                // A no-break space: large text wraps before the time, not within it.
                val time = "${e.time.toLocalDateTime().format(TIME_FORMAT)}\u00A0น."
                Text(
                    listOfNotNull(
                        cat.name,
                        if (day != null) "$day $time" else time,
                        when {
                            e.billId != null -> "จ่ายบิล"
                            e.excluded -> "ไม่นับในงบ"
                            else -> null
                        },
                    ).joinToString(" · ")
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
}

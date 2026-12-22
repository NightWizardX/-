package com.nwx.expensetracker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.Category

private val GAP = 6.dp
private val CELL = RoundedCornerShape(16.dp)

/** All [categories] at a glance, to choose one with a tap: as many side by side as their names leave room for. */
@Composable
internal fun CategoryGrid(categories: List<Category>, selectedId: Long, onSelect: (Long) -> Unit, modifier: Modifier = Modifier) {
    // Room for a name like เครื่องดื่ม on one line, also with large text.
    val name = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.fontSize.toDp() } * 4.2f
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = gridColumns(categories.size, maxWidth, minCell = maxOf(60.dp, name))
        Column(
            Modifier
                .selectableGroup()
                .semantics { contentDescription = "หมวดหมู่" },
            verticalArrangement = Arrangement.spacedBy(GAP),
        ) {
            categories.chunked(columns).forEach { row ->
                // All as high as the highest, which has its name on two lines.
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    row.forEach { category ->
                        CategoryCell(
                            category = category,
                            selected = category.id == selectedId,
                            onSelect = { onSelect(category.id) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * How many cells go side by side: as many as fit, or fewer if that takes no more rows. Ten on a tablet are two
 * rows of five, not nine and one.
 */
internal fun gridColumns(count: Int, room: Dp, minCell: Dp): Int {
    if (count == 0) return 1
    val fit = ((room + GAP) / (minCell + GAP)).toInt().coerceIn(1, count)
    val rows = (count + fit - 1) / fit
    return (count + rows - 1) / rows
}

@Composable
private fun CategoryCell(category: Category, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val background by animateColorAsState(if (selected) cs.secondaryContainer else cs.surfaceContainerLow, label = "cell")
    Column(
        modifier
            .clip(CELL)
            .background(background)
            .then(if (selected) Modifier.border(2.dp, cs.primary, CELL) else Modifier)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CategoryBadge(category, 40.dp)
        Text(
            category.name,
            // Over two lines of about the same length, not with one short word on the second.
            style = MaterialTheme.typography.labelMedium.copy(lineBreak = LineBreak.Heading),
            color = if (selected) cs.onSecondaryContainer else cs.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

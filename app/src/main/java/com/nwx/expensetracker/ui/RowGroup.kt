package com.nwx.expensetracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A group of connected rows under a [title], each added with one of the functions of [RowGroupScope]. */
@Composable
internal fun RowGroup(title: String?, note: String? = null, content: RowGroupScope.() -> Unit) {
    val group = RowGroupScope().apply(content)
    Column {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    .semantics { heading() },
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = if (group.hasChoices) Modifier.selectableGroup() else Modifier,
        ) {
            group.rows.forEachIndexed { i, row -> row(ListItemDefaults.segmentedShapes(i, group.rows.size)) }
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
    }
}

/** The colours of the app's rows: those of its cards. */
@Composable
internal fun rowColors(): ListItemColors =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)

internal class RowGroupScope {
    /** Each row is given the shape for its place in the group. */
    val rows = mutableListOf<@Composable (ListItemShapes) -> Unit>()

    var hasChoices = false
        private set

    /** Opens or does something. [danger]: something that can't be undone. */
    fun action(title: String, summary: String?, emoji: String, danger: Boolean = false, onClick: () -> Unit) {
        rows += { shapes ->
            SegmentedListItem(
                onClick = onClick,
                shapes = shapes,
                colors = rowColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { RowEmoji(emoji) },
                supportingContent = summary?.let { { Text(it) } },
            ) {
                Text(title, fontWeight = FontWeight.Medium, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        }
    }

    /** Is on or off. */
    fun switch(title: String, summary: String?, emoji: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        rows += { shapes ->
            SegmentedListItem(
                shapes = shapes,
                modifier = Modifier
                    .clip(shapes.shape)
                    .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
                colors = rowColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { RowEmoji(emoji) },
                supportingContent = summary?.let { { Text(it) } },
                trailingContent = { Switch(checked = checked, onCheckedChange = null) },
            ) { Text(title, fontWeight = FontWeight.Medium) }
        }
    }

    /** One of the group's rows is chosen. */
    fun choice(title: String, selected: Boolean, onSelect: () -> Unit) {
        hasChoices = true
        rows += { shapes ->
            SegmentedListItem(
                selected = selected,
                onClick = onSelect,
                shapes = shapes,
                colors = rowColors(),
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = { RadioButton(selected = selected, onClick = null) },
            ) { Text(title) }
        }
    }
}

@Composable
private fun RowEmoji(emoji: String) = EmojiBadge(emoji, MaterialTheme.colorScheme.secondaryContainer)

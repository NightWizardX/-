package com.nwx.expensetracker.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.CATEGORY_COLORS
import com.nwx.expensetracker.data.Category
import com.nwx.expensetracker.data.MAX_CATEGORY_NAME_LENGTH
import com.nwx.expensetracker.data.MAX_EMOJI_LENGTH
import com.nwx.expensetracker.data.Repository
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(repo: Repository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by repo.changes.collectAsState()
    val categories by rememberData(emptyList<Category>(), version) { repo.categories() }
    var editing by remember { mutableStateOf<Category?>(null) }

    val list = rememberLazyListState()
    AppScreen(
        title = "จัดการหมวดหมู่",
        onBack = onBack,
        scrolled = { list.canScrollBackward },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = Category(name = "", emoji = "🏷️", color = CATEGORY_COLORS[categories.size % CATEGORY_COLORS.size])
            }) { Icon(Icons.Filled.Add, contentDescription = "เพิ่มหมวดหมู่") }
        },
    ) { bars ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = contentPadding(bars, bottom = 96.dp), // clear of the floating button
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(categories, key = { _, cat -> cat.id }) { i, cat ->
                SegmentedListItem(
                    onClick = { editing = cat },
                    shapes = ListItemDefaults.segmentedShapes(i, categories.size),
                    modifier = Modifier.animateItem(),
                    colors = rowColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { CategoryBadge(cat) },
                    supportingContent = listOfNotNull(
                        "ซ่อนอยู่ – ไม่แสดงตอนบันทึก".takeIf { cat.hidden },
                        "ค่าใช้จ่ายคงที่".takeIf { cat.fixed },
                    ).takeIf { it.isNotEmpty() }?.let { lines -> { Text(lines.joinToString(" · ")) } },
                ) {
                    Text(
                        cat.name,
                        fontWeight = FontWeight.Medium,
                        color = if (cat.hidden) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                    )
                }
            }
        }
    }

    editing?.let { cat ->
        CategoryDialog(
            initial = cat,
            onDismiss = { editing = null },
            onSave = { updated ->
                editing = null
                scope.launch {
                    if (!trySave { repo.saveCategory(updated) }) Toast.makeText(context, SAVE_FAILED, Toast.LENGTH_LONG).show()
                }
            },
            onDelete = {
                editing = null
                scope.launch {
                    var deleted = false
                    val message = when {
                        !trySave { deleted = repo.deleteCategory(cat.id) } -> DELETE_FAILED
                        deleted -> "ลบหมวด ${cat.name} แล้ว"
                        else -> "หมวด ${cat.name} มีรายการอยู่ จึงซ่อนไว้แทนการลบ"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    initial: Category,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    onDelete: () -> Unit,
) {
    val nameField = remember { TextFieldState(initial.name) }
    val emojiField = remember { TextFieldState(initial.emoji) }
    var color by remember { mutableIntStateOf(initial.color) }
    var visible by remember { mutableStateOf(!initial.hidden) }
    var fixed by remember { mutableStateOf(initial.fixed) }
    val isNew = initial.id == 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "เพิ่มหมวดหมู่" else "แก้ไขหมวดหมู่") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        state = emojiField,
                        inputTransformation = atMost(MAX_EMOJI_LENGTH),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = { Text("อีโมจิ") },
                        modifier = Modifier.width(90.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        state = nameField,
                        inputTransformation = atMost(MAX_CATEGORY_NAME_LENGTH),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = { Text("ชื่อหมวด") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("สี", style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
                FlowRow(Modifier.selectableGroup()) {
                    CATEGORY_COLORS.forEachIndexed { i, c -> ColorChoice(c, COLOR_NAMES[i], selected = c == color) { color = c } }
                }
                SwitchRow(
                    "ค่าใช้จ่ายคงที่",
                    "เช่น ค่าเช่า ค่าน้ำไฟ ไม่นับตอนดูว่าปกติใช้วันละเท่าไร",
                    checked = fixed,
                    onChange = { fixed = it },
                )
                if (!isNew) SwitchRow("แสดงตอนบันทึกรายจ่าย", null, checked = visible, onChange = { visible = it })
            }
        },
        confirmButton = {
            val name = nameField.text.trim().toString()
            val emoji = emojiField.text.trim().toString()
            TextButton(
                enabled = name.isNotEmpty() && emoji.isNotEmpty(),
                onClick = { onSave(initial.copy(name = name, emoji = emoji, color = color, hidden = !visible, fixed = fixed)) },
            ) { Text("บันทึก") }
        },
        dismissButton = {
            Row {
                if (!isNew) {
                    TextButton(onClick = onDelete) { Text("ลบ", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("ยกเลิก") }
            }
        },
    )
}

/** What a screen reader calls each of [CATEGORY_COLORS]. */
private val COLOR_NAMES = listOf(
    "แดง", "ส้มแดง", "ส้ม", "เหลือง", "เขียวอ่อน", "เขียว", "เขียวหัวเป็ด", "ฟ้าอมเขียว", "ฟ้า", "น้ำเงิน", "ม่วงเข้ม", "ม่วง",
    "ชมพู", "น้ำตาล", "เทา",
)

/** A colour to pick: a small circle that is easy to hit. */
@Composable
private fun ColorChoice(color: Int, name: String, selected: Boolean, onSelect: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = "สี$name" },
    ) {
        Box(
            Modifier
                .size(if (selected) 40.dp else 32.dp)
                .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                .padding(if (selected) 6.dp else 0.dp)
                .background(Color(color), CircleShape)
        )
    }
}

@Composable
private fun SwitchRow(title: String, note: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

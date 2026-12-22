package com.nwx.expensetracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.isInputValid
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.ThaiDate
import com.nwx.expensetracker.data.toUtcMillis
import com.nwx.expensetracker.data.utcToLocalDate
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/** The dates in Material's pickers as everywhere in this app: in Thai, with the Buddhist year. */
@OptIn(ExperimentalMaterial3Api::class)
private class ThaiDates(private val month: (LocalDate) -> String) : DatePickerFormatter {
    override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? = monthMillis?.utcToLocalDate()?.let(month)

    override fun formatDate(dateMillis: Long?, locale: Locale, forContentDescription: Boolean): String? =
        dateMillis?.utcToLocalDate()?.let { if (forContentDescription) ThaiDate.long(it) else ThaiDate.medium(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
private val RANGE_FORMAT = ThaiDates(ThaiDate::monthYear)

/**
 * The month above the days, which opens a list of years to choose from. Material doesn't let an app
 * change that these are Christian years, so the month shows both kinds as long as there is room.
 */
private val MONTHS_WITH_YEARS = listOf<(LocalDate) -> String>(
    { "${ThaiDate.monthYear(it)} (ค.ศ. ${it.year})" },
    { "${ThaiDate.monthAbbrYear(it)} (ค.ศ. ${it.year})" },
    { "${ThaiDate.monthAbbrYear(it)} (${it.year})" },
    ThaiDate::monthAbbrYear,
)

/** What Material's 360 dp wide picker leaves for the month beside the arrows: with a longer one they'd be gone. */
private val ROOM_FOR_MONTH = 184.dp

/** The first of [MONTHS_WITH_YEARS] that fits with the phone's font and text size, whatever the month. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberDayFormat(): DatePickerFormatter {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val room = with(LocalDensity.current) { ROOM_FOR_MONTH.toPx() }
    return remember(measurer, style, room) {
        ThaiDates(
            MONTHS_WITH_YEARS.dropLast(1).firstOrNull { text ->
                (1..12).all { measurer.measure(text(LocalDate.of(2026, it, 1)), style, maxLines = 1).size.width <= room }
            } ?: MONTHS_WITH_YEARS.last(),
        )
    }
}

/** Only the days from [from] to [to]. */
@OptIn(ExperimentalMaterial3Api::class)
private class Between(private val from: LocalDate, private val to: LocalDate) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis.utcToLocalDate() in from..to

    override fun isSelectableYear(year: Int): Boolean = year in from.year..to.year
}

/** Material's pickers are always 360 dp wide. On a narrower screen they are drawn smaller, instead of cut off at both sides. */
private val FIT_SCREEN = Modifier.graphicsLayer {
    val fit = (size.width / 360.dp.toPx()).coerceAtMost(1f)
    scaleX = fit
    scaleY = fit
}

/** Chooses a day, from [from] to [to]. Without the switch to typing a date: Material reads a typed year as a Christian one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayDialog(
    day: LocalDate,
    onDismiss: () -> Unit,
    onPicked: (LocalDate) -> Unit,
    title: String = "เลือกวันที่",
    from: LocalDate = LocalDate.MIN,
    to: LocalDate = LocalDate.MAX,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = day.toUtcMillis(), selectableDates = Between(from, to))
    val picked = state.selectedDateMillis?.utcToLocalDate()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(enabled = picked != null, onClick = { picked?.let(onPicked) }) { Text("ตกลง") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
        modifier = FIT_SCREEN,
    ) {
        DatePicker(
            state = state,
            // The last weeks of a month don't fit on a low screen, or with large text.
            modifier = Modifier.verticalScroll(rememberScrollState()),
            dateFormatter = rememberDayFormat(),
            title = { Text(title, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            showModeToggle = false,
        )
    }
}

/** Chooses the first and the last day of a range; one day alone is a range as well. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayRangeDialog(first: LocalDate, last: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate, LocalDate) -> Unit) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = first.toUtcMillis(),
        initialSelectedEndDateMillis = last.toUtcMillis(),
    )
    val start = state.selectedStartDateMillis?.utcToLocalDate()
    val end = state.selectedEndDateMillis?.utcToLocalDate() ?: start
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = start != null, onClick = { if (start != null && end != null) onPicked(start, end) }) { Text("ตกลง") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
        modifier = FIT_SCREEN,
    ) {
        DateRangePicker(
            state = state,
            dateFormatter = RANGE_FORMAT,
            title = { Text("เลือกช่วงวันที่", modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            headline = {
                DateRangePickerDefaults.DateRangePickerHeadline(
                    selectedStartDateMillis = state.selectedStartDateMillis,
                    selectedEndDateMillis = state.selectedEndDateMillis,
                    displayMode = state.displayMode,
                    dateFormatter = RANGE_FORMAT,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                )
            },
            showModeToggle = false,
        )
    }
}

/** Chooses a month with one tap, from those of a year. Material has a picker for days only, whose years are Christian ones. */
@Composable
internal fun MonthDialog(month: YearMonth, thisMonth: YearMonth, onDismiss: () -> Unit, onPicked: (YearMonth) -> Unit) {
    var year by rememberSaveable { mutableIntStateOf(month.year) }
    PageDialog(
        title = "เลือกเดือน",
        page = ThaiDate.year(LocalDate.of(year, 1, 1)),
        onTurn = { year += it },
        choices = (1..12).map { YearMonth.of(year, it) },
        chosen = month,
        now = thisMonth,
        label = ThaiDate::monthAbbr,
        description = { ThaiDate.monthYear(it.atDay(1)) },
        onDismiss = onDismiss,
        onPicked = onPicked,
    )
}

/** Chooses a year, a Christian one as everywhere in the code, but shown as the Buddhist one it is in Thailand. */
@Composable
internal fun YearDialog(year: Int, thisYear: Int, onDismiss: () -> Unit, onPicked: (Int) -> Unit) {
    // This year is the last but one on its page: the years to look at are those before it.
    var first by rememberSaveable { mutableIntStateOf(thisYear - 10 + Math.floorDiv(year - (thisYear - 10), 12) * 12) }
    val name = { y: Int -> (y + 543).toString() }
    PageDialog(
        title = "เลือกปี",
        page = "${name(first)}–${name(first + 11)}",
        onTurn = { first += it * 12 },
        choices = (first..first + 11).toList(),
        chosen = year,
        now = thisYear,
        label = name,
        description = { ThaiDate.year(LocalDate.of(it, 1, 1)) },
        onDismiss = onDismiss,
        onPicked = onPicked,
    )
}

/** Twelve [choices] on a page, which the arrows turn. The [chosen] one is filled, and that of today ([now]) has an outline. */
@Composable
private fun <T> PageDialog(
    title: String,
    page: String,
    onTurn: (Int) -> Unit,
    choices: List<T>,
    chosen: T,
    now: T,
    label: (T) -> String,
    description: (T) -> String,
    onDismiss: () -> Unit,
    onPicked: (T) -> Unit,
) {
    // A phone on its side has room for two rows only.
    val columns = if (LocalWindowInfo.current.containerDpSize.height < 480.dp) 6 else 3
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onTurn(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "ก่อนหน้า")
                    }
                    Text(
                        page,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    IconButton(onClick = { onTurn(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "ถัดไป")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    choices.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { choice ->
                                val isChosen = choice == chosen
                                TextButton(
                                    onClick = { onPicked(choice) },
                                    colors = if (isChosen) ButtonDefaults.buttonColors() else ButtonDefaults.textButtonColors(
                                        contentColor = if (choice == now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    ),
                                    border = if (choice == now && !isChosen) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .semantics {
                                            role = Role.RadioButton
                                            selected = isChosen
                                            contentDescription = description(choice)
                                        },
                                ) { Text(label(choice), maxLines = 1) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
    )
}

/** Chooses a time: on a clock, or typed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(time: LocalTime, onDismiss: () -> Unit, onPicked: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
    var typing by rememberSaveable { mutableStateOf(false) }
    val roomForClock = LocalWindowInfo.current.containerDpSize.height >= TimePickerDialogDefaults.MinHeightForTimePicker
    val mode = if (typing || !roomForClock) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker
    TimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            // Typed as 25:00, the state still holds the last time that was right.
            TextButton(enabled = state.isInputValid, onClick = { onPicked(LocalTime.of(state.hour, state.minute)) }) { Text("ตกลง") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ยกเลิก") } },
        title = { Text("เลือกเวลา", modifier = Modifier.padding(bottom = 20.dp)) },
        modeToggleButton = if (roomForClock) {
            { TimePickerDialogDefaults.DisplayModeToggle(onDisplayModeChange = { typing = !typing }, displayMode = mode) }
        } else {
            null
        },
    ) {
        if (mode == TimePickerDisplayMode.Input) TimeInput(state) else TimePicker(state)
    }
}

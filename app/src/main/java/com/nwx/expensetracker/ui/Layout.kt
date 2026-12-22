package com.nwx.expensetracker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times

/**
 * A screen with a title bar. The bar stands out from the content while that has [scrolled] under it.
 * [onBack] null: the first screen, which has nothing to go back to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppScreen(
    title: String,
    onBack: (() -> Unit)?,
    scrolled: () -> Boolean,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            val color by animateColorAsState(
                if (scrolled()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
                label = "titleBar",
            )
            TopAppBar(
                title = {
                    // With large text a long title gets smaller: the bar is one line high.
                    Text(
                        title,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize),
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = color),
            )
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        content = content,
    )
}

/** Wider than this, lines get hard to read and amounts end up far from what they are for. */
private val MAX_CONTENT_WIDTH = 640.dp

/** The margin at each side of a screen: 16 dp, and more where the window is wide (a tablet, a phone on its side). */
@Composable
internal fun sideMargin(): Dp = maxOf(16.dp, (LocalWindowInfo.current.containerDpSize.width - MAX_CONTENT_WIDTH) / 2)

/**
 * The padding for scrolling content: past the [bars] of the screen, which it may scroll under, and the
 * margins around it.
 */
@Composable
internal fun contentPadding(bars: PaddingValues, top: Dp = 8.dp, bottom: Dp = 24.dp): PaddingValues {
    val direction = LocalLayoutDirection.current
    val side = sideMargin()
    return PaddingValues(
        start = bars.calculateStartPadding(direction) + side,
        top = bars.calculateTopPadding() + top,
        end = bars.calculateEndPadding(direction) + side,
        bottom = bars.calculateBottomPadding() + bottom,
    )
}

/** What stays in reach below a form: its save button. While typing it is above the keyboard. */
@Composable
internal fun BottomBar(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = sideMargin(), vertical = 12.dp),
            content = content,
        )
    }
}

/** A card with a [title], the frame of most of the app's content. */
@Composable
internal fun SectionCard(title: String?, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(10.dp))
            }
            content()
        }
    }
}

/**
 * For shapes on a colored card whose text has [color]: darker or lighter than the card, whichever
 * makes the text easier to read, not harder.
 */
internal fun shadeUnder(color: Color, alpha: Float): Color = (if (color.luminance() > 0.5f) Color.Black else Color.White).copy(alpha = alpha)

/** For the bar on a colored card whose text has [color]: as light or as dark as the text, so it stands out from the card. */
internal fun redBeside(color: Color): Color = if (color.luminance() > 0.5f) Color(0xFFFFCDD2) else Color(0xFF93000A)

internal fun yellowBeside(color: Color): Color = if (color.luminance() > 0.5f) Color(0xFFFFE082) else Color(0xFF6B4A00)

/** A short text in a pill, on a colored card whose text has [color]. */
@Composable
internal fun Pill(text: String, color: Color, bold: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .background(shadeUnder(color, 0.18f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

private val CHOICE_PADDING = 8.dp
private val MIN_CHOICE_WIDTH = 48.dp

/**
 * A few choices side by side, of which one is [selected]. Each is as wide as its text needs. If they
 * don't all fit (large text on a small phone) their text shrinks, all by the same amount, rather than
 * break or get cut off.
 */
@Composable
internal fun <T> ChoiceButtons(
    choices: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val texts = with(LocalDensity.current) { choices.map { measurer.measure(label(it), style, maxLines = 1).size.width.toDp() } }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = maxWidth - (choices.size - 1) * ButtonGroupDefaults.ConnectedSpaceBetween
        fun widths(scale: Float) = texts.map { maxOf(MIN_CHOICE_WIDTH, it * scale + CHOICE_PADDING * 2) }
        val scale = generateSequence(1f) { it - 0.05f }.takeWhile { it > 0.5f }
            .firstOrNull { widths(it).fold(0.dp) { sum, width -> sum + width } <= room } ?: 0.5f
        val widths = widths(scale)
        Row(
            Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            choices.forEachIndexed { i, choice ->
                ToggleButton(
                    checked = choice == selected,
                    onCheckedChange = { onSelect(choice) },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = CHOICE_PADDING / 2),
                    modifier = Modifier
                        .weight(widths[i].value)
                        .semantics { role = Role.RadioButton },
                ) { Text(label(choice), style = style, fontSize = style.fontSize * scale, maxLines = 1, softWrap = false) }
            }
        }
    }
}

/**
 * A bar filled up to [fraction] (0 to 1). It fills when it is first shown and when the fraction changes.
 * For the eye only: the text beside it says the same.
 */
@Composable
internal fun Meter(
    fraction: Float,
    color: Color,
    track: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    delayMillis: Int = 0,
) {
    var filled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { filled = true }
    val shown by animateFloatAsState(
        targetValue = if (filled) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(900, delayMillis, FastOutSlowInEasing),
        label = "meter",
    )
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = round)
        // At least a dot: a little is not nothing.
        if (shown > 0f) drawRoundRect(color, size = Size((size.width * shown).coerceAtLeast(size.height), size.height), cornerRadius = round)
    }
}

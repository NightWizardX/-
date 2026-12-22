package com.nwx.expensetracker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** How the budget is doing that a [ColoredCard] is about. */
internal enum class BudgetLevel { FINE, NEARLY_USED, OVER }

/** The colors of a [ColoredCard]: from corner to corner, and of everything on it. */
internal data class CardColors(val start: Color, val end: Color, val content: Color)

/**
 * That the budget is used up shows without reading anything. In the dark all of these are dark as well:
 * so large a card would be glaring if it were bright.
 */
internal fun cardColors(cs: ColorScheme, level: BudgetLevel): CardColors {
    val dark = cs.surface.luminance() < 0.5f
    fun plain(card: Color, content: Color) = CardColors(card, card, content)
    return when (level) {
        BudgetLevel.FINE ->
            if (dark) CardColors(cs.tertiaryContainer, cs.primaryContainer, cs.onPrimaryContainer)
            else CardColors(cs.tertiary, cs.primary, cs.onPrimary)
        // Material has no color for this one.
        BudgetLevel.NEARLY_USED ->
            if (dark) plain(Color(0xFF5B4300), Color(0xFFFFDF9E)) else plain(Color(0xFFFFD97A), Color(0xFF261A00))
        BudgetLevel.OVER ->
            if (dark) plain(cs.errorContainer, cs.onErrorContainer) else plain(cs.error, cs.onError)
    }
}

/** What a [Meter] in the color of the text is filled up from. */
internal fun trackUnder(content: Color): Color = content.copy(alpha = 0.25f)

/** The card with the most important amount on the screen. [content] gets the color for everything on it. */
@Composable
internal fun ColoredCard(
    level: BudgetLevel,
    modifier: Modifier = Modifier,
    /** What tapping it does, in words for a screen reader, and doing it. */
    onClick: Pair<String, () -> Unit>? = null,
    content: @Composable ColumnScope.(Color) -> Unit,
) {
    val colors = cardColors(MaterialTheme.colorScheme, level)
    // Not at once: when an expense is what used the budget up, the card is seen to change.
    val start by animateColorAsState(colors.start, tween(600), label = "cardStart")
    val end by animateColorAsState(colors.end, tween(600), label = "cardEnd")
    val on by animateColorAsState(colors.content, tween(600), label = "cardContent")
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(start, end)))
            .then(
                // One stop for a screen reader either way.
                if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
                else Modifier.clickable(onClickLabel = onClick.first, role = Role.Button, onClick = onClick.second)
            ),
    ) { content(on) }
}

package com.nwx.expensetracker

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retainRetainedValuesStoreRegistry
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate

/** A screen of the app, with what it is opened for. */
internal sealed interface Screen {
    /** Stable string form, saved while Android has closed the app in the background. */
    val route: String

    data object Dashboard : Screen {
        override val route = "dashboard"
    }

    /** [slip]: URI of a slip image to read into the new expense. */
    data class Edit(val expenseId: Long?, val date: LocalDate, val slip: String? = null) : Screen {
        override val route: String
            get() = "edit/${expenseId ?: "new"}/$date" + (slip?.let { "/slip/" + URLEncoder.encode(it, "UTF-8") } ?: "")
    }

    data object Settings : Screen {
        override val route = "settings"
    }

    data object Categories : Screen {
        override val route = "categories"
    }

    data object Security : Screen {
        override val route = "security"
    }

    /** Sets the PIN: turns the lock on, or changes the PIN (after asking for the current one). */
    data object PinSetup : Screen {
        override val route = "pin-setup"
    }

    /** A savings plan; [planId] null = the current one. */
    data class PlanOverview(val planId: Long?) : Screen {
        override val route: String get() = "plan" + (planId?.let { "/$it" } ?: "")
    }

    /** Edits plan [planId], or with null sets up a new period starting today. */
    data class PlanEdit(val planId: Long?) : Screen {
        override val route: String get() = "plan-edit/${planId ?: "new"}"
    }

    companion object {
        fun fromRoute(route: String): Screen? = when {
            route == Dashboard.route -> Dashboard
            route == Settings.route -> Settings
            route == Categories.route -> Categories
            route == Security.route -> Security
            route == PinSetup.route -> PinSetup
            route == "plan" -> PlanOverview(null)
            route.startsWith("plan/") -> route.removePrefix("plan/").toLongOrNull()?.let { PlanOverview(it) }
            route.startsWith("plan-edit/") -> PlanEdit(route.removePrefix("plan-edit/").toLongOrNull())
            route.startsWith("edit/") -> {
                val parts = route.split('/')
                runCatching {
                    val slip = if (parts.getOrNull(3) == "slip") URLDecoder.decode(parts[4], "UTF-8") else null
                    Edit(parts[1].toLongOrNull(), LocalDate.parse(parts[2]), slip)
                }.getOrNull()
            }
            else -> null
        }
    }
}

/**
 * A [screen] that is open. No two places ever get the same [id], so each has a state of its own (what
 * was typed, how far it was scrolled), also when the same screen was open a moment ago.
 */
internal data class Place(val id: Int, val screen: Screen)

/** The open screens. The last one shows; going back uncovers the one before it, down to the dashboard. */
@Stable
internal class BackStack private constructor(places: List<Place>, private var nextId: Int) {
    constructor() : this(listOf(Place(0, Screen.Dashboard)), nextId = 1)

    var places: List<Place> by mutableStateOf(places)
        private set

    val top: Place get() = places.last()

    /**
     * Opens [screen] on top. With [from], only while that is the one on top: the second tap of a double
     * tap comes from a screen that is already leaving, and opens nothing.
     */
    fun open(screen: Screen, from: Place? = null) {
        if (from != null && from != top) return
        places = places + Place(nextId++, screen)
    }

    /**
     * Closes [place], wherever it is by now: a screen that finishes its work after another one was opened
     * over it closes itself, not the other one. Closing it twice does nothing more. The dashboard stays.
     */
    fun close(place: Place) {
        if (place != places.first()) places = places - place
    }

    companion object {
        /** The next id, then "id route" for each place. */
        val Saver: Saver<BackStack, Any> = listSaver(
            save = { stack -> listOf(stack.nextId.toString()) + stack.places.map { "${it.id} ${it.screen.route}" } },
            restore = { saved ->
                val places = saved.drop(1).mapNotNull { line ->
                    val id = line.substringBefore(' ').toIntOrNull()
                    val screen = Screen.fromRoute(line.substringAfter(' '))
                    if (id != null && screen != null) Place(id, screen) else null
                }
                val nextId = saved.first().toIntOrNull()
                if (nextId == null || places.firstOrNull()?.screen != Screen.Dashboard) BackStack() else BackStack(places, nextId)
            },
        )
    }
}

private const val TRANSITION_MILLIS = 320

/**
 * Shows the top of [stack]. Screens slide in from the right and leave to the right; with the back
 * gesture the screen follows the finger and the one behind it already shows. A covered screen comes
 * back as it was left: its saved state, and what it [retained][androidx.compose.runtime.retain.retain].
 */
@Composable
internal fun Screens(stack: BackStack, modifier: Modifier = Modifier, content: @Composable (Place) -> Unit) {
    NavDisplay(
        backStack = stack.places,
        modifier = modifier,
        onBack = { stack.close(stack.top) },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberRetainedValuesDecorator()),
        transitionSpec = {
            ContentTransform(
                slideInHorizontally(tween(TRANSITION_MILLIS)) { it } + fadeIn(tween(TRANSITION_MILLIS)),
                slideOutHorizontally(tween(TRANSITION_MILLIS)) { -it / 4 } + fadeOut(tween(TRANSITION_MILLIS)),
            )
        },
        popTransitionSpec = {
            ContentTransform(
                slideInHorizontally(tween(TRANSITION_MILLIS)) { -it / 4 } + fadeIn(tween(TRANSITION_MILLIS)),
                slideOutHorizontally(tween(TRANSITION_MILLIS)) { it } + fadeOut(tween(TRANSITION_MILLIS)),
            )
        },
        // Linear: the gesture sets how far along this is, so the screen stays under the finger.
        predictivePopTransitionSpec = { edge ->
            val toRight = edge != NavigationEvent.EDGE_RIGHT
            ContentTransform(
                slideInHorizontally(tween(TRANSITION_MILLIS, easing = LinearEasing)) { if (toRight) -it / 4 else it / 4 } +
                    fadeIn(tween(TRANSITION_MILLIS / 2, easing = LinearEasing)),
                slideOutHorizontally(tween(TRANSITION_MILLIS, easing = LinearEasing)) { if (toRight) it else -it } +
                    scaleOut(tween(TRANSITION_MILLIS, easing = LinearEasing), targetScale = 0.9f),
            )
        },
    ) { place -> NavEntry(place, contentKey = place.id) { content(it) } }
}

/** Gives every place its own store for `retain`, kept while the place is covered and dropped once it is closed. */
@Composable
private fun rememberRetainedValuesDecorator(): NavEntryDecorator<Place> {
    val stores = retainRetainedValuesStoreRegistry()
    return remember(stores) {
        NavEntryDecorator(onPop = { stores.clearChild(it) }) { entry ->
            stores.LocalRetainedValuesStoreProvider(entry.contentKey) { entry.Content() }
        }
    }
}

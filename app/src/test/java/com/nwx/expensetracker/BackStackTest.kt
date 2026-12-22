package com.nwx.expensetracker

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BackStackTest {
    private val stack = BackStack()
    private val dashboard = stack.top
    private val day = LocalDate.of(2026, 12, 22)

    private fun screens(of: BackStack = stack) = of.places.map { it.screen }

    private fun save(stack: BackStack): Any = with(BackStack.Saver) { SaverScope { true }.save(stack) }!!

    private fun restore(saved: Any): BackStack = BackStack.Saver.restore(saved)!!

    @Test
    fun startsWithTheDashboardWhichStays() {
        stack.close(dashboard)
        assertEquals(listOf(Screen.Dashboard), screens())
    }

    @Test
    fun theSecondTapOfADoubleTapOpensNothing() {
        stack.open(Screen.Settings, from = dashboard)
        stack.open(Screen.Settings, from = dashboard)
        stack.open(Screen.Edit(null, day), from = dashboard)
        assertEquals(listOf(Screen.Dashboard, Screen.Settings), screens())
    }

    @Test
    fun aScreenClosesItselfAndOnlyOnce() {
        stack.open(Screen.Settings)
        val settings = stack.top
        stack.open(Screen.Edit(null, day))
        // Settings finishes something after the expense form was opened over it.
        stack.close(settings)
        stack.close(settings)
        assertEquals(listOf(Screen.Dashboard, Screen.Edit(null, day)), screens())
    }

    @Test
    fun everyOpeningHasAnIdOfItsOwn() {
        stack.open(Screen.Edit(null, day))
        val first = stack.top
        stack.close(first)
        stack.open(Screen.Edit(null, day))
        assertNotEquals(first.id, stack.top.id)

        // Also after Android closed the app in between: the state of the first one must not come back in a new one.
        val second = stack.top
        stack.close(second)
        val restored = restore(save(stack))
        restored.open(Screen.Edit(null, day))
        assertNotEquals(second.id, restored.top.id)
    }

    @Test
    fun allScreensComeBackAfterARestart() {
        val slip = "content://media/picker/0/a b/ก?x=1&y=%2F#z"
        val all = listOf(
            Screen.Edit(null, day), Screen.Edit(42, day), Screen.Edit(null, day, slip), Screen.Settings, Screen.Categories,
            Screen.Security, Screen.PinSetup, Screen.PlanOverview(null), Screen.PlanOverview(7), Screen.PlanEdit(null), Screen.PlanEdit(7),
        )
        all.forEach { stack.open(it) }
        assertEquals(stack.places, restore(save(stack)).places)
    }

    @Test
    fun unreadableStateStartsAtTheDashboard() {
        // For example the plain list of routes that earlier versions saved.
        for (saved in listOf(listOf("dashboard", "settings"), listOf("3"), listOf("3", "1 settings"), listOf("x", "0 dashboard"))) {
            assertEquals(saved.toString(), listOf(Screen.Dashboard), screens(restore(saved)))
        }
        // One screen that can't be read leaves the others.
        assertEquals(listOf(Screen.Dashboard, Screen.Settings), screens(restore(listOf("5", "0 dashboard", "1 edit/1/never", "2 settings"))))
        assertNull(Screen.fromRoute("plan/x"))
    }
}

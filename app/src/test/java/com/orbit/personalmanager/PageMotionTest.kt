package com.orbit.personalmanager

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ADR 0016: which way a page change slides. */
class PageMotionTest {
    private val main = StackPage(0)
    private val settings = StackPage(1)
    private val reminders = StackPage(2, "reminders")

    @Test
    fun goingDeeperMovesForward() {
        assertTrue(movesForward(main, settings))
        assertTrue(movesForward(settings, reminders))
        assertTrue(movesForward(reminders, StackPage(3, 7L)))
    }

    @Test
    fun backAndLeavingSettingsMoveBack() {
        assertFalse(movesForward(reminders, settings))
        assertFalse(movesForward(StackPage(3, 7L), main))
        assertFalse(movesForward(settings, main))
    }

    @Test
    fun aRelatedItemsDetailMovesForward() {
        assertTrue(movesForward(StackPage(3, 7L), StackPage(3, 8L)))
    }
}

package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoShutterTest {
    @Test
    fun disabledByDefault() {
        val s = AutoShutter(500)
        assertFalse(s.update(0, conditionsMet = true, canCapture = true))
        assertEquals(AutoShutter.State.DISABLED, s.state)
    }

    @Test
    fun firesOnceAfterHold() {
        val s = AutoShutter(500).apply { enable() }
        assertFalse(s.update(0, true, true))
        assertFalse(s.update(499, true, true))
        assertTrue(s.update(500, true, true))
        // 一致状態が続く間は再撮影しない
        assertFalse(s.update(600, true, true))
        assertFalse(s.update(5000, true, true))
        assertEquals(AutoShutter.State.WAITING_FOR_EXIT, s.state)
    }

    @Test
    fun holdResetsWhenConditionLost() {
        val s = AutoShutter(500).apply { enable() }
        s.update(0, true, true)
        s.update(300, false, true)
        assertFalse(s.update(600, true, true))
        assertTrue(s.update(1100, true, true))
    }

    @Test
    fun rearmAfterExit() {
        val s = AutoShutter(0).apply { enable() }
        assertTrue(s.update(0, true, true))
        assertFalse(s.update(10, true, true))
        assertFalse(s.update(20, false, true)) // 離脱→再アーム
        assertTrue(s.update(30, true, true))
    }

    @Test
    fun manualRearm() {
        val s = AutoShutter(0).apply { enable(); rearmOnExit = false }
        assertTrue(s.update(0, true, true))
        s.update(10, false, true)
        assertFalse(s.update(20, true, true))
        s.rearm()
        assertTrue(s.update(30, true, true))
    }

    @Test
    fun doesNotFireWhenCannotCapture() {
        val s = AutoShutter(0).apply { enable() }
        assertFalse(s.update(0, true, false))
    }
}

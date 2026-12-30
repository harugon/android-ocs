package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class NamingTest {
    private val zone = ZoneOffset.UTC
    private val t = LocalDateTime.of(2026, 12, 5, 10, 15, 30).toInstant(zone).toEpochMilli()

    @Test
    fun captureIdFormat() {
        val id = CaptureIds.create(t, 1, zone)
        assertEquals("CAP_20261205_101530_001", id)
        assertTrue(CaptureIds.isValid(id))
        assertEquals("CAP_20261205_101530_001_crop.jpg", CaptureIds.fileName(id, "jpg", "crop"))
    }

    @Test
    fun sequencerResetsPerSecond() {
        val s = CaptureIds.Sequencer(zone)
        assertEquals("CAP_20261205_101530_001", s.next(t))
        assertEquals("CAP_20261205_101530_002", s.next(t + 500))
        assertEquals("CAP_20261205_101531_001", s.next(t + 1000))
    }

    @Test
    fun templateRender() {
        val v = FileNameTemplate.Values("My Project", "S1", "A/001", "front", t, 7, "wide", "CAP_X", zone)
        assertEquals("My_Project_A_001_front_20261205_007", FileNameTemplate.render("{project}_{task}_{preset}_{date}_{sequence}", v))
        assertEquals("0007_101530", FileNameTemplate.render("{sequence:4}_{time}", v))
        assertEquals("CAP_X", FileNameTemplate.render("{task}", v.copy(task = null)))
    }

    @Test
    fun templateValidation() {
        assertTrue(FileNameTemplate.validate("{captureId}").isEmpty())
        assertEquals(1, FileNameTemplate.validate("{foo}").size)
        assertEquals(1, FileNameTemplate.validate("{captureId").size)
    }
}

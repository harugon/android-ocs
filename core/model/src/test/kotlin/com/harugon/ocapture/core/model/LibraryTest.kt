package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class LibraryTest {
    private val zone = ZoneOffset.ofHours(9)
    private val device = DeviceInfo("m", "model", "dev", "17", 37, "fp")

    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, day, hour, 0).toInstant(zone).toEpochMilli()

    private fun record(
        id: String,
        time: Long,
        session: String? = "s1",
        review: CaptureReview = CaptureReview.NONE,
        derived: Boolean = false,
        matched: Boolean = false,
    ): CaptureRecord {
        val match = if (matched) {
            MatchReport(listOf(MatchItem(MatchItemKind.POSITION_X, MatchState.MATCHED)), setOf(MatchItemKind.POSITION_X), 1.0)
        } else null
        val meta = CaptureMetadata(
            captureId = id, capturedAtEpochMs = time, timeZone = "Asia/Tokyo", appVersion = "t", device = device,
            cameraId = "0", mode = CaptureMode.STANDARD, format = CaptureFormat.JPEG, resolution = null, match = match,
        )
        return CaptureRecord(id, time, sessionId = session, review = review, derived = derived, metadata = meta)
    }

    private val records = listOf(
        record("a", at(5, 10), review = CaptureReview.ACCEPTED, matched = true),
        record("b", at(5, 12), review = CaptureReview.NEEDS_RETAKE),
        record("c", at(6, 9), session = "s2", derived = true),
        record("d", at(6, 9), session = "s2"),
    )

    @Test
    fun filterByReviewAndFlags() {
        assertEquals(listOf("a"), GalleryQueries.apply(records, GalleryQuery(filter = GalleryFilter.ACCEPTED)).map { it.captureId })
        assertEquals(listOf("b"), GalleryQueries.apply(records, GalleryQuery(filter = GalleryFilter.NEEDS_RETAKE)).map { it.captureId })
        assertEquals(setOf("c", "d"), GalleryQueries.apply(records, GalleryQuery(filter = GalleryFilter.UNREVIEWED)).map { it.captureId }.toSet())
        assertEquals(listOf("a"), GalleryQueries.apply(records, GalleryQuery(filter = GalleryFilter.MATCHED)).map { it.captureId })
        assertEquals(listOf("c"), GalleryQueries.apply(records, GalleryQuery(filter = GalleryFilter.DERIVED)).map { it.captureId })
    }

    @Test
    fun sessionFilterCombinesWithReviewFilter() {
        val q = GalleryQuery(sessionId = "s2", filter = GalleryFilter.UNREVIEWED)
        assertEquals(setOf("c", "d"), GalleryQueries.apply(records, q).map { it.captureId }.toSet())
        assertTrue(GalleryQueries.apply(records, q.copy(filter = GalleryFilter.ACCEPTED)).isEmpty())
    }

    @Test
    fun sortIsStableForSameTimestamp() {
        assertEquals(listOf("d", "c", "b", "a"), GalleryQueries.apply(records, GalleryQuery(sort = GallerySort.NEWEST)).map { it.captureId })
        assertEquals(listOf("a", "b", "c", "d"), GalleryQueries.apply(records, GalleryQuery(sort = GallerySort.OLDEST)).map { it.captureId })
    }

    @Test
    fun countsPerFilter() {
        val counts = GalleryQueries.counts(records)
        assertEquals(4, counts[GalleryFilter.ALL])
        assertEquals(1, counts[GalleryFilter.ACCEPTED])
        assertEquals(1, counts[GalleryFilter.NEEDS_RETAKE])
        assertEquals(2, counts[GalleryFilter.UNREVIEWED])
        assertEquals(1, counts[GalleryFilter.MATCHED])
        assertEquals(1, counts[GalleryFilter.DERIVED])
    }

    @Test
    fun groupByDayKeepsOrderAndUsesZone() {
        val sorted = GalleryQueries.apply(records, GalleryQuery())
        val groups = GalleryQueries.groupByDay(sorted, zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 5)), groups.map { it.date })
        assertEquals(listOf("d", "c"), groups[0].captures.map { it.captureId })
        // 12/06 08:00 (+09:00) は UTC では 12/05 23:00。日付の区切りは端末のタイムゾーンで決まる
        val late = record("late", LocalDateTime.of(2026, 12, 6, 8, 0).toInstant(zone).toEpochMilli())
        assertEquals(LocalDate.of(2026, 12, 6), GalleryQueries.groupByDay(listOf(late), zone).single().date)
        assertEquals(LocalDate.of(2026, 12, 5), GalleryQueries.groupByDay(listOf(late), ZoneOffset.UTC).single().date)
    }

    @Test
    fun taskProgress() {
        fun task(id: String, s: TaskStatus) = CaptureTask(id, "s", id, status = s)
        val p = TaskProgress.of(
            listOf(task("1", TaskStatus.ACCEPTED), task("2", TaskStatus.SKIPPED), task("3", TaskStatus.NEEDS_RETAKE), task("4", TaskStatus.CAPTURED), task("5", TaskStatus.PENDING)),
        )
        assertEquals(5, p.total)
        assertEquals(2, p.done)
        assertEquals(1, p.needsRetake)
        assertEquals(1, p.captured)
        assertEquals(1, p.pending)
        assertFalse(p.complete)
        assertEquals(0.4f, p.fraction, 1e-6f)
        assertFalse(TaskProgress.EMPTY.complete)
        assertTrue(TaskProgress.of(listOf(task("1", TaskStatus.ACCEPTED))).complete)
    }
}

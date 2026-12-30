package com.harugon.ocapture.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** ギャラリーの絞り込み条件。 */
enum class GalleryFilter {
    ALL,
    /** 採用済み。 */
    ACCEPTED,
    /** 再撮影が必要。 */
    NEEDS_RETAKE,
    /** 未判定（採用・再撮影のどちらでもない）。 */
    UNREVIEWED,
    /** 撮影時に必須項目がすべて一致していた。 */
    MATCHED,
    /** 合成などの派生画像。 */
    DERIVED,
}

enum class GallerySort { NEWEST, OLDEST }

/** ギャラリーの表示条件。 */
data class GalleryQuery(
    val sessionId: String? = null,
    val filter: GalleryFilter = GalleryFilter.ALL,
    val sort: GallerySort = GallerySort.NEWEST,
)

/** 同じ日に撮った撮影記録のまとまり。 */
data class CaptureDayGroup(val date: LocalDate, val captures: List<CaptureRecord>)

/** ギャラリーの絞り込み・並べ替え・日付ごとのまとめ（画面に依存しない純粋な処理）。 */
object GalleryQueries {
    fun matches(record: CaptureRecord, filter: GalleryFilter): Boolean = when (filter) {
        GalleryFilter.ALL -> true
        GalleryFilter.ACCEPTED -> record.review == CaptureReview.ACCEPTED
        GalleryFilter.NEEDS_RETAKE -> record.review == CaptureReview.NEEDS_RETAKE
        GalleryFilter.UNREVIEWED -> record.review == CaptureReview.NONE
        GalleryFilter.MATCHED -> record.metadata.match?.allRequiredMatched == true
        GalleryFilter.DERIVED -> record.derived
    }

    /** [query] に従って絞り込み・並べ替える。同時刻は撮影IDで順序を決め、表示が揺れないようにする。 */
    fun apply(records: List<CaptureRecord>, query: GalleryQuery): List<CaptureRecord> {
        val filtered = records.filter { r -> (query.sessionId == null || r.sessionId == query.sessionId) && matches(r, query.filter) }
        val ascending = compareBy<CaptureRecord>({ it.capturedAtEpochMs }, { it.captureId })
        return filtered.sortedWith(if (query.sort == GallerySort.NEWEST) ascending.reversed() else ascending)
    }

    /** 絞り込み条件ごとの件数（セッションの絞り込みは適用済みの一覧を渡す）。 */
    fun counts(records: List<CaptureRecord>): Map<GalleryFilter, Int> =
        GalleryFilter.entries.associateWith { f -> records.count { matches(it, f) } }

    /** 並び順を保ったまま撮影日ごとにまとめる。 */
    fun groupByDay(records: List<CaptureRecord>, zone: ZoneId): List<CaptureDayGroup> {
        val groups = LinkedHashMap<LocalDate, MutableList<CaptureRecord>>()
        records.forEach { r ->
            val day = Instant.ofEpochMilli(r.capturedAtEpochMs).atZone(zone).toLocalDate()
            groups.getOrPut(day) { mutableListOf() }.add(r)
        }
        return groups.map { (d, list) -> CaptureDayGroup(d, list) }
    }
}

/** セッションのタスク進捗（11.4節）。採用・スキップを完了とみなす。 */
data class TaskProgress(val total: Int, val done: Int, val needsRetake: Int, val captured: Int) {
    val pending: Int get() = total - done - needsRetake - captured
    val complete: Boolean get() = total > 0 && done >= total
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total

    companion object {
        val EMPTY = TaskProgress(0, 0, 0, 0)

        fun of(tasks: List<CaptureTask>): TaskProgress = TaskProgress(
            total = tasks.size,
            done = tasks.count { it.status == TaskStatus.ACCEPTED || it.status == TaskStatus.SKIPPED },
            needsRetake = tasks.count { it.status == TaskStatus.NEEDS_RETAKE },
            captured = tasks.count { it.status == TaskStatus.CAPTURED },
        )
    }
}

package com.harugon.ocapture.feature.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureReview
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.GalleryFilter
import com.harugon.ocapture.core.model.GalleryQueries
import com.harugon.ocapture.core.model.GalleryQuery
import com.harugon.ocapture.core.model.GallerySort
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.ui.MessageChannel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class GalleryViewModel(private val c: AppContainer) : ViewModel() {
    val storage = c.storage
    private val msg = MessageChannel()
    val messages = msg.messages
    private val _query = MutableStateFlow(GalleryQuery())
    /** 表示条件（セッション・判定・並び順）。 */
    val query: StateFlow<GalleryQuery> = _query.asStateFlow()
    val selection = MutableStateFlow<Set<String>>(emptySet())
    val sessions: StateFlow<List<CaptureSession>> = c.repository.sessions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 全撮影記録の件数（絞り込み前。空の案内を出し分けるのに使う）。 */
    val totalCount: StateFlow<Int> = c.repository.captures.map { it.size }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** 表示条件を適用した撮影記録。 */
    val captures: StateFlow<List<CaptureRecord>> = combine(c.repository.captures, _query) { list, q -> GalleryQueries.apply(list, q) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 選択中のセッション内での、判定ごとの件数（絞り込みチップに表示）。 */
    val filterCounts: StateFlow<Map<GalleryFilter, Int>> = combine(c.repository.captures, _query) { list, q ->
        GalleryQueries.counts(if (q.sessionId == null) list else list.filter { it.sessionId == q.sessionId })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun setSession(id: String?) = _query.update { it.copy(sessionId = id) }
    fun setFilter(f: GalleryFilter) = _query.update { it.copy(filter = f) }
    fun toggleSort() = _query.update { it.copy(sort = if (it.sort == GallerySort.NEWEST) GallerySort.OLDEST else GallerySort.NEWEST) }
    fun clearFilters() = _query.update { it.copy(sessionId = null, filter = GalleryFilter.ALL) }

    fun toggle(id: String) = selection.value.let { selection.value = if (id in it) it - id else it + id }

    /** [ids] がすべて選択済みなら外し、そうでなければすべて選択する（日付ごとの一括選択）。 */
    fun toggleAll(ids: Collection<String>) = selection.update { if (it.containsAll(ids)) it - ids.toSet() else it + ids }
    fun clearSelection() { selection.value = emptySet() }
    fun selectAll() { selection.value = captures.value.map { it.captureId }.toSet() }

    fun delete(ids: Collection<String>) {
        // 詳細画面は削除と同時に閉じるので、画面が消えても最後まで削除する
        viewModelScope.launch(NonCancellable) {
            val records = c.repository.captures(ids.toList())
            records.forEach { r ->
                runCatching { c.storage.delete(r.metadata) }
                c.repository.deleteCaptureRecord(r.captureId)
            }
            selection.value = selection.value - ids.toSet()
            msg.send(R.string.msg_photos_deleted, records.size)
        }
    }

    suspend fun capture(id: String) = c.repository.capture(id)

    /** 撮影リストで撮った写真なら、撮ったもの（商品など）の名前。 */
    suspend fun subjectOf(record: CaptureRecord): String? = record.taskId?.let { c.repository.task(it)?.subjectName }

    /** 採用・再撮影の判定（11.4節）。タスクの状態にも反映する。 */
    fun review(record: CaptureRecord, review: CaptureReview, onDone: (CaptureRecord) -> Unit = {}) {
        viewModelScope.launch {
            c.repository.setReview(record.captureId, review)
            record.taskId?.let { t ->
                when (review) {
                    CaptureReview.ACCEPTED -> c.repository.setTaskStatus(t, TaskStatus.ACCEPTED, record.captureId)
                    CaptureReview.NEEDS_RETAKE -> c.repository.setTaskStatus(t, TaskStatus.NEEDS_RETAKE)
                    CaptureReview.NONE -> c.repository.setTaskStatus(t, TaskStatus.CAPTURED)
                }
            }
            c.repository.capture(record.captureId)?.let(onDone)
        }
    }

    fun saveNote(record: CaptureRecord, note: String, onDone: (CaptureRecord) -> Unit) {
        viewModelScope.launch {
            val updated = record.copy(metadata = record.metadata.copy(note = note))
            c.repository.saveCapture(updated)
            c.storage.saveMetadata(updated.metadata)
            onDone(updated)
        }
    }

    fun useAsReference(record: CaptureRecord, name: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(c.referenceService.createFromCapture(record, name) != null) }
    }
}

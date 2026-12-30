package com.harugon.ocapture.feature.sessions

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.Project
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.TaskImportResult
import com.harugon.ocapture.core.model.TaskImporter
import com.harugon.ocapture.core.model.TaskProgress
import com.harugon.ocapture.core.model.TaskStatus
import com.harugon.ocapture.core.storage.AppSettings
import com.harugon.ocapture.ui.MessageChannel
import com.harugon.ocapture.ui.UiMessage
import com.harugon.ocapture.ui.inDisplayOrder
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SessionsViewModel(private val c: AppContainer) : ViewModel() {
    val projects: StateFlow<List<Project>> = c.repository.projects.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions: StateFlow<List<CaptureSession>> = c.repository.sessions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val presets: StateFlow<List<CapturePreset>> = c.repository.presets.map { it.inDisplayOrder() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val references: StateFlow<List<ReferenceImage>> = c.repository.referenceImages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings: StateFlow<AppSettings> = c.preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val storage = c.storage

    /** セッションごとのタスク進捗。 */
    val progress: StateFlow<Map<String, TaskProgress>> = c.repository.tasks
        .map { all -> all.groupBy { it.sessionId }.mapValues { (_, t) -> TaskProgress.of(t) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** セッションごとの撮影枚数。 */
    val captureCounts: StateFlow<Map<String, Int>> = c.repository.captures
        .map { all -> all.mapNotNull { it.sessionId }.groupingBy { it }.eachCount() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val msg = MessageChannel()
    val messages = msg.messages

    fun tasksOf(sessionId: String): Flow<List<CaptureTask>> = c.repository.tasksOf(sessionId)
    fun capturesOf(sessionId: String): Flow<List<CaptureRecord>> = c.repository.capturesOfSession(sessionId)
    suspend fun session(id: String) = c.repository.session(id)

    private fun newId(prefix: String) = prefix + UUID.randomUUID().toString().take(12)

    fun createProject(name: String, description: String) = viewModelScope.launch {
        c.repository.saveProject(Project(newId("prj_"), name, description, createdAtEpochMs = System.currentTimeMillis()))
    }

    fun deleteProject(p: Project) = viewModelScope.launch { c.repository.deleteProject(p.id) }

    fun createSession(projectId: String?, name: String, presetId: String?, referenceId: String?, note: String, onDone: (String) -> Unit) = viewModelScope.launch {
        val id = newId("ses_")
        c.repository.saveSession(CaptureSession(id, projectId, name, presetId, referenceId, note, System.currentTimeMillis()))
        // 作ったらそのまま中を開き、撮るものを足せるようにする
        onDone(id)
    }

    fun updateSession(s: CaptureSession) = viewModelScope.launch { c.repository.saveSession(s) }

    /** 消したあと画面を閉じるので、画面が消えても最後まで行う。 */
    fun deleteSession(s: CaptureSession) = viewModelScope.launch(NonCancellable) {
        c.repository.deleteSession(s.id)
        c.preferences.update { if (it.activeSessionId == s.id) it.copy(activeSessionId = null, activeTaskId = null) else it }
    }

    fun activate(s: CaptureSession, task: CaptureTask? = null) = viewModelScope.launch(NonCancellable) {
        c.preferences.update { it.copy(activeSessionId = s.id, activeTaskId = task?.id, lastPresetId = task?.presetId ?: s.presetId ?: it.lastPresetId) }
        msg.send(UiMessage(R.string.msg_session_activated, listOf(s.name)))
    }

    fun addTask(sessionId: String, subject: String, cuts: List<String>, instructions: String, presetId: String?, order: Int) = viewModelScope.launch {
        c.repository.saveTask(CaptureTask(newId("tsk_"), sessionId, subject, instructions, cuts, presetId, orderIndex = order))
    }

    fun setStatus(t: CaptureTask, s: TaskStatus) = viewModelScope.launch { c.repository.setTaskStatus(t.id, s) }
    fun deleteTask(t: CaptureTask) = viewModelScope.launch { c.repository.deleteTask(t.id) }

    /** タスクJSONの取り込み（11.5節）。 */
    fun importTasks(context: Context, uri: Uri, fallbackName: String) = viewModelScope.launch {
        val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull() }
        if (text == null) {
            msg.send(UiMessage(R.string.msg_file_unreadable))
            return@launch
        }
        when (val r = TaskImporter.parse(text)) {
            is TaskImportResult.Failure -> msg.send(UiMessage(R.string.msg_task_import_failed, listOf(r.errors.joinToString("; "))))
            is TaskImportResult.Success -> {
                c.repository.importTasks(r.file, System.currentTimeMillis(), fallbackName)
                msg.send(UiMessage(R.string.msg_task_imported, listOf(r.file.tasks.size, r.warnings.size)))
            }
        }
    }
}

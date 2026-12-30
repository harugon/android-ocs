package com.harugon.ocapture.feature.kit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harugon.ocapture.AppContainer
import com.harugon.ocapture.R
import com.harugon.ocapture.core.model.BuiltInPresets
import com.harugon.ocapture.core.model.KitExisting
import com.harugon.ocapture.core.model.KitRemovalPlan
import com.harugon.ocapture.core.model.KitRemover
import com.harugon.ocapture.data.ErrorReporter
import com.harugon.ocapture.ui.MessageChannel
import com.harugon.ocapture.ui.UiMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** まとめ読み込みで追加したものを、読み込みごとにまとめて削除する（仕様書11.7節）。 */
class KitRemoveViewModel(private val c: AppContainer) : ViewModel() {
    private val existing = combine(
        c.repository.presets, c.repository.referenceImages, c.repository.projects, c.repository.sessions, c.repository.tasks,
    ) { presets, references, projects, sessions, tasks -> KitExisting(presets, references, projects, sessions, tasks) }

    /** 読み込みごとの削除の計画。null は読み込み中。個別に消し終えたものは出さない。 */
    val plans: StateFlow<List<KitRemovalPlan>?> = combine(c.repository.kitImports, existing) { records, now ->
        records.map { KitRemover.plan(it, records, now) }.filter { !it.isGone }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val msg = MessageChannel()
    val messages = msg.messages

    /** 確認した [plan] のとおりに削除する。データベースから消してから、画像ファイルを消す。 */
    fun remove(plan: KitRemovalPlan) {
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    c.repository.removeKit(plan)
                } catch (e: Exception) {
                    ErrorReporter.report(e, "kit.remove")
                    msg.send(UiMessage(R.string.msg_kit_remove_failed))
                    return@withContext
                }
                // 撮影画面で使っていたものを消したときは、選択も外す
                val tasks = plan.tasks.toSet()
                c.preferences.update { s ->
                    val sessionGone = plan.sessionId != null && s.activeSessionId == plan.sessionId
                    s.copy(
                        activeSessionId = s.activeSessionId.takeIf { !sessionGone },
                        activeTaskId = s.activeTaskId?.takeIf { !sessionGone && it !in tasks },
                        lastPresetId = s.lastPresetId.let { if (it in plan.presets) BuiltInPresets.FREE else it },
                    )
                }
                plan.references.forEach(c.referenceService::discard)
                msg.send(UiMessage(R.string.msg_kit_removed, listOf(plan.references.size, plan.presets.size, plan.tasks.size)))
            }
        }
    }
}

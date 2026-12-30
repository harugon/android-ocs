package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/** 1回のまとめ読み込みで追加したものの控え（仕様書11.7節）。すでにあって使い回したものは含まない。 */
@Serializable
data class KitImportRecord(
    val id: String,
    /** キットの名前。無ければ読み込んだファイルの名前。 */
    val name: String,
    val importedAtEpochMs: Long,
    val references: List<String> = emptyList(),
    val presets: List<String> = emptyList(),
    val projectId: String? = null,
    val sessionId: String? = null,
    val tasks: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = references.isEmpty() && presets.isEmpty() && projectId == null && sessionId == null && tasks.isEmpty()

    companion object {
        fun of(id: String, name: String, now: Long, plan: KitPlan) = KitImportRecord(
            id = id,
            name = name,
            importedAtEpochMs = now,
            references = plan.newReferences.map { it.id },
            presets = plan.newPresets.map { it.id },
            projectId = plan.newProject?.id,
            sessionId = plan.newSession?.id,
            tasks = plan.newTasks.map { it.id },
        )
    }
}

/** まとめて削除の計画。消す前に件数を画面へ出し、確定したらこのまま消す。 */
data class KitRemovalPlan(
    val record: KitImportRecord,
    val tasks: List<String>,
    /** 消すタスクのうち、撮影済み・採用・スキップなど進んでいるものの数。写真は消さない。 */
    val progressedTasks: Int,
    val sessionId: String?,
    val projectId: String?,
    val presets: List<String>,
    /** 読み込んだあとに変更したので残すプリセットの数。 */
    val editedPresets: Int,
    /** 消さないタスクやセッションで使っているので残すプリセットの数。 */
    val usedPresets: Int,
    val references: List<ReferenceImage>,
    val editedReferences: Int,
    val usedReferences: Int,
    /** 削除のあとに残す控え。残るものが無ければ null。 */
    val remaining: KitImportRecord?,
) {
    /** 消すものがあるか。 */
    val hasWork: Boolean get() = tasks.isNotEmpty() || sessionId != null || projectId != null || presets.isNotEmpty() || references.isNotEmpty()
    val kept: Int get() = editedPresets + usedPresets + editedReferences + usedReferences

    /** 控えにあるものが、もう1つもアプリに無い（個別に消してある）。 */
    val isGone: Boolean get() = !hasWork && remaining == null
}

/**
 * まとめ読み込みで追加したものだけを消す計画を立てる（仕様書11.7節）。
 * 読み込む前からあったもの、読み込んだあとに直したもの、ほかで使っているもの、写真は消さない。
 */
object KitRemover {
    fun plan(record: KitImportRecord, records: List<KitImportRecord>, existing: KitExisting): KitRemovalPlan {
        // 個別に消してから読み込み直したものは、新しい方の控えの持ち物とする
        val later = records.filter { it.id != record.id && it.importedAtEpochMs > record.importedAtEpochMs }
        val taken = later.flatMapTo(HashSet()) { it.references + it.presets + it.tasks + listOfNotNull(it.sessionId, it.projectId) }
        fun owned(ids: List<String>) = ids.filterTo(HashSet()) { it !in taken }

        val taskIds = owned(record.tasks)
        val (tasks, otherTasks) = existing.tasks.partition { it.id in taskIds }

        // 自分で足したタスクが残るセッション、ほかのセッションが残るプロジェクトは消さない
        val ownSession = existing.sessions.firstOrNull { it.id == record.sessionId && it.id !in taken }
        val session = ownSession?.takeIf { s -> otherTasks.none { it.sessionId == s.id } }
        val otherSessions = existing.sessions.filter { it.id != session?.id }
        val ownProject = existing.projects.firstOrNull { it.id == record.projectId && it.id !in taken }
        val project = ownProject?.takeIf { p -> otherSessions.none { it.projectId == p.id } }

        val presetIds = owned(record.presets)
        val ownPresets = existing.presets.filter { it.id in presetIds && !it.builtIn }
        val presetsInUse = (otherTasks.mapNotNull { it.presetId } + otherSessions.mapNotNull { it.presetId }).toSet()
        val (editedPresets, untouched) = ownPresets.partition { it.updatedAtEpochMs > record.importedAtEpochMs }
        val (usedPresets, presets) = untouched.partition { it.id in presetsInUse }
        val removedPresets = presets.mapTo(HashSet()) { it.id }

        val referenceIds = owned(record.references)
        val ownReferences = existing.references.filter { it.id in referenceIds }
        val referencesInUse = (otherTasks.mapNotNull { it.referenceImageId } + otherSessions.mapNotNull { it.referenceImageId } +
            existing.presets.filter { it.id !in removedPresets }.mapNotNull { it.referenceImageId }).toSet()
        val (editedReferences, plain) = ownReferences.partition { it.isEdited() }
        val (usedReferences, references) = plain.partition { it.id in referencesInUse }

        val remaining = record.copy(
            references = (editedReferences + usedReferences).map { it.id },
            presets = (editedPresets + usedPresets).map { it.id },
            projectId = ownProject?.id?.takeIf { project == null },
            sessionId = ownSession?.id?.takeIf { session == null },
            tasks = emptyList(),
        ).takeIf { !it.isEmpty }
        return KitRemovalPlan(
            record = record,
            tasks = tasks.map { it.id },
            progressedTasks = tasks.count { it.status != TaskStatus.PENDING },
            sessionId = session?.id,
            projectId = project?.id,
            presets = presets.map { it.id },
            editedPresets = editedPresets.size,
            usedPresets = usedPresets.size,
            references = references,
            editedReferences = editedReferences.size,
            usedReferences = usedReferences.size,
            remaining = remaining,
        )
    }

    /** 読み込んだ画像には、点・範囲・基準姿勢が付いていない。付いていれば自分で手を入れたもの。 */
    private fun ReferenceImage.isEdited() =
        anchors.anchors.isNotEmpty() || roi != null || exclusions.isNotEmpty() || referencePose != null || markerBoardId != null
}

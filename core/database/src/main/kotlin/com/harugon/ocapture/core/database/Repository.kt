package com.harugon.ocapture.core.database

import androidx.room.withTransaction
import com.harugon.ocapture.core.model.BuiltInPresets
import com.harugon.ocapture.core.model.CalibrationProfile
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.CapturePreset
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.CaptureReview
import com.harugon.ocapture.core.model.CaptureSession
import com.harugon.ocapture.core.model.CaptureTask
import com.harugon.ocapture.core.model.KitExisting
import com.harugon.ocapture.core.model.KitImportRecord
import com.harugon.ocapture.core.model.KitPlan
import com.harugon.ocapture.core.model.KitRemovalPlan
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.OCaptureJson
import com.harugon.ocapture.core.model.Project
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.TaskImportFile
import com.harugon.ocapture.core.model.TaskStatus
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** アプリ内部データのリポジトリ（Room）。 */
class OCaptureRepository(private val db: OCaptureDatabase) {
    private val json = OCaptureJson.default
    private val stringList = ListSerializer(String.serializer())

    private fun <T> encode(s: KSerializer<T>, v: T) = json.encodeToString(s, v)
    private fun <T> decode(s: KSerializer<T>, v: String): T? = runCatching { json.decodeFromString(s, v) }.getOrNull()

    // ---- プリセット ----
    val presets: Flow<List<CapturePreset>> = db.presets().observeAll().map { list -> list.mapNotNull { decode(CapturePreset.serializer(), it.json) } }

    suspend fun preset(id: String): CapturePreset? = db.presets().get(id)?.let { decode(CapturePreset.serializer(), it.json) }

    suspend fun savePreset(p: CapturePreset) = db.presets().upsert(p.toEntity())

    suspend fun deletePreset(id: String) = db.presets().delete(id)

    /** 初回起動時に標準プリセットを登録する（10.3節）。編集済みのものは上書きしない。 */
    suspend fun seedBuiltInPresets(now: Long) {
        BuiltInPresets.all(now).forEach { p -> if (db.presets().get(p.id) == null) savePreset(p) }
    }

    // ---- 基準画像 ----
    val referenceImages: Flow<List<ReferenceImage>> = db.referenceImages().observeAll().map { l -> l.mapNotNull { decode(ReferenceImage.serializer(), it.json) } }

    suspend fun referenceImage(id: String): ReferenceImage? = db.referenceImages().get(id)?.let { decode(ReferenceImage.serializer(), it.json) }

    suspend fun saveReferenceImage(r: ReferenceImage) = db.referenceImages().upsert(r.toEntity())

    suspend fun deleteReferenceImage(id: String) = db.referenceImages().delete(id)

    // ---- 校正 ----
    val calibrations: Flow<List<CalibrationProfile>> = db.calibrations().observeAll().map { l -> l.mapNotNull { decode(CalibrationProfile.serializer(), it.json) } }

    suspend fun calibration(id: String) = db.calibrations().get(id)?.let { decode(CalibrationProfile.serializer(), it.json) }

    suspend fun calibrationsFor(model: String, lensKey: String) =
        db.calibrations().forLens(model, lensKey).mapNotNull { decode(CalibrationProfile.serializer(), it.json) }

    suspend fun saveCalibration(c: CalibrationProfile) =
        db.calibrations().upsert(CalibrationEntity(c.id, c.deviceModel, c.lensKey, c.createdAtEpochMs, encode(CalibrationProfile.serializer(), c)))

    suspend fun deleteCalibration(id: String) = db.calibrations().delete(id)

    // ---- マーカーボード ----
    val markerBoards: Flow<List<MarkerBoard>> = db.markerBoards().observeAll().map { l -> l.mapNotNull { decode(MarkerBoard.serializer(), it.json) } }

    suspend fun saveMarkerBoard(b: MarkerBoard) = db.markerBoards().upsert(MarkerBoardEntity(b.id, b.name, encode(MarkerBoard.serializer(), b)))

    suspend fun deleteMarkerBoard(id: String) = db.markerBoards().delete(id)

    // ---- 端末診断 ----
    suspend fun capabilityReport(fingerprint: String): CameraCapabilityReport? =
        db.deviceProfiles().get(fingerprint)?.let { decode(CameraCapabilityReport.serializer(), it.json) }

    val latestCapabilityReport: Flow<CameraCapabilityReport?> =
        db.deviceProfiles().observeLatest().map { e -> e?.let { decode(CameraCapabilityReport.serializer(), it.json) } }

    suspend fun saveCapabilityReport(r: CameraCapabilityReport) =
        db.deviceProfiles().upsert(DeviceProfileEntity(r.device.fingerprint, r.probedAtEpochMs, encode(CameraCapabilityReport.serializer(), r)))

    // ---- プロジェクト・セッション・タスク ----
    val projects: Flow<List<Project>> = db.projects().observeAll().map { l -> l.map { it.toModel() } }
    val sessions: Flow<List<CaptureSession>> = db.sessions().observeAll().map { l -> l.map { it.toModel() } }

    fun sessionsOf(projectId: String): Flow<List<CaptureSession>> = db.sessions().observeByProject(projectId).map { l -> l.map { it.toModel() } }
    /** 全セッションのタスク（一覧で進捗をまとめて出すため）。 */
    val tasks: Flow<List<CaptureTask>> = db.tasks().observeAll().map { l -> l.map { it.toModel() } }
    fun tasksOf(sessionId: String): Flow<List<CaptureTask>> = db.tasks().observeBySession(sessionId).map { l -> l.map { it.toModel() } }

    suspend fun project(id: String) = db.projects().get(id)?.toModel()
    suspend fun session(id: String) = db.sessions().get(id)?.toModel()
    suspend fun task(id: String) = db.tasks().get(id)?.toModel()

    suspend fun saveProject(p: Project) = db.projects().upsert(p.toEntity())
    suspend fun deleteProject(id: String) = db.projects().delete(id)

    suspend fun saveSession(s: CaptureSession) = db.sessions().upsert(s.toEntity())

    suspend fun deleteSession(id: String) = db.withTransaction {
        db.tasks().deleteBySession(id)
        db.sessions().delete(id)
    }

    suspend fun saveTask(t: CaptureTask) = db.tasks().upsert(t.toEntity())
    suspend fun deleteTask(id: String) = db.tasks().delete(id)

    suspend fun setTaskStatus(id: String, status: TaskStatus, acceptedCaptureId: String? = null) {
        val t = db.tasks().get(id) ?: return
        db.tasks().upsert(t.copy(status = status.name, acceptedCaptureId = acceptedCaptureId ?: t.acceptedCaptureId))
    }

    /** 汎用タスクJSONを取り込み、作成したセッションIDを返す（11.5節）。 */
    suspend fun importTasks(file: TaskImportFile, now: Long, fallbackSessionName: String): String = db.withTransaction {
        val projectId = file.project?.let { p ->
            val id = UUID.randomUUID().toString()
            saveProject(Project(id, p.name, p.description, p.tags, now))
            id
        }
        val sessionId = UUID.randomUUID().toString()
        saveSession(CaptureSession(sessionId, projectId, file.session?.name ?: fallbackSessionName, file.session?.presetId,
            null, file.session?.environmentNote.orEmpty(), now))
        db.tasks().upsertAll(file.tasks.mapIndexed { i, t ->
            CaptureTask(
                id = "$sessionId:${t.id ?: (i + 1).toString()}",
                sessionId = sessionId,
                subjectName = t.subject,
                instructions = t.instructions,
                requiredCuts = t.cuts,
                presetId = t.presetId,
                note = t.note,
                orderIndex = i,
            ).toEntity()
        })
        sessionId
    }

    /** 撮影キットの重複判定に使う、いま入っているデータの一覧（11.6節）。 */
    suspend fun kitExisting(): KitExisting =
        KitExisting(presets.first(), referenceImages.first(), projects.first(), sessions.first(), tasks.first())

    /**
     * 撮影キットの取り込み（11.6節）。追加だけを1つのトランザクションで行い、途中で失敗したら何も残さない。
     * 同じ ID の行があれば例外にして取り消すので、既存のデータを上書きすることはない。
     */
    suspend fun importKit(references: List<ReferenceImage>, plan: KitPlan, record: KitImportRecord) = db.withTransaction {
        db.referenceImages().insertAll(references.map { it.toEntity() })
        db.presets().insertAll(plan.newPresets.map { it.toEntity() })
        plan.newProject?.let { db.projects().insert(it.toEntity()) }
        plan.newSession?.let { db.sessions().insert(it.toEntity()) }
        if (plan.newTasks.isNotEmpty()) {
            val sessionId = plan.newTasks.first().sessionId
            checkNotNull(db.sessions().get(sessionId)) { "session $sessionId not found" }
            db.tasks().insertAll(plan.newTasks.map { it.toEntity() })
        }
        saveKitImport(record)
    }

    /** まとめ読み込みの控え（11.7節）。新しい順。 */
    val kitImports: Flow<List<KitImportRecord>> = db.kitImports().observeAll().map { l -> l.mapNotNull { decode(KitImportRecord.serializer(), it.json) } }

    private suspend fun saveKitImport(r: KitImportRecord) =
        db.kitImports().upsert(KitImportEntity(r.id, r.name, r.importedAtEpochMs, encode(KitImportRecord.serializer(), r)))

    /** まとめ読み込みで追加したものを、1つのトランザクションで消す（11.7節）。撮影記録には触れない。 */
    suspend fun removeKit(plan: KitRemovalPlan) = db.withTransaction {
        plan.tasks.forEach { db.tasks().delete(it) }
        plan.sessionId?.let { db.sessions().delete(it) }
        plan.projectId?.let { db.projects().delete(it) }
        plan.presets.forEach { db.presets().delete(it) }
        plan.references.forEach { db.referenceImages().delete(it.id) }
        val rest = plan.remaining
        if (rest != null) saveKitImport(rest) else db.kitImports().delete(plan.record.id)
    }

    // ---- 撮影記録 ----
    val captures: Flow<List<CaptureRecord>> = db.captures().observeAll().map { l -> l.mapNotNull { it.toModel() } }
    val latestCapture: Flow<CaptureRecord?> = db.captures().observeLatest().map { it?.toModel() }

    fun capturesOfSession(sessionId: String) = db.captures().observeBySession(sessionId).map { l -> l.mapNotNull { it.toModel() } }
    fun capturesOfTask(taskId: String) = db.captures().observeByTask(taskId).map { l -> l.mapNotNull { it.toModel() } }

    suspend fun capture(id: String): CaptureRecord? = db.captures().get(id)?.toModel()
    suspend fun captures(ids: List<String>): List<CaptureRecord> = db.captures().getAll(ids).mapNotNull { it.toModel() }

    suspend fun saveCapture(r: CaptureRecord) = db.captures().upsert(
        CaptureEntity(r.captureId, r.capturedAtEpochMs, r.sessionId, r.taskId, r.presetId, r.review.name, r.derived,
            encode(com.harugon.ocapture.core.model.CaptureMetadata.serializer(), r.metadata)),
    )

    suspend fun setReview(id: String, review: CaptureReview) = db.captures().setReview(id, review.name)

    suspend fun deleteCaptureRecord(id: String) = db.captures().delete(id)

    // ---- 変換 ----
    private fun CapturePreset.toEntity() = PresetEntity(id, name, builtIn, updatedAtEpochMs, encode(CapturePreset.serializer(), this))
    private fun ReferenceImage.toEntity() = ReferenceImageEntity(id, name, createdAtEpochMs, encode(ReferenceImage.serializer(), this))
    private fun Project.toEntity() = ProjectEntity(id, name, description, encode(stringList, tags), createdAtEpochMs)
    private fun CaptureSession.toEntity() = SessionEntity(id, projectId, name, presetId, referenceImageId, environmentNote, createdAtEpochMs)
    private fun ProjectEntity.toModel() = Project(id, name, description, decode(stringList, tagsJson) ?: emptyList(), createdAt)
    private fun SessionEntity.toModel() = CaptureSession(id, projectId, name, presetId, referenceImageId, environmentNote, createdAt)
    private fun TaskEntity.toModel() = CaptureTask(
        id, sessionId, subjectName, instructions, decode(stringList, requiredCutsJson) ?: emptyList(), presetId,
        runCatching { TaskStatus.valueOf(status) }.getOrDefault(TaskStatus.PENDING), acceptedCaptureId, note, orderIndex, referenceImageId,
    )
    private fun CaptureTask.toEntity() = TaskEntity(id, sessionId, subjectName, instructions, encode(stringList, requiredCuts), presetId,
        status.name, acceptedCaptureId, note, orderIndex, referenceImageId)
    private fun CaptureEntity.toModel(): CaptureRecord? {
        val meta = decode(com.harugon.ocapture.core.model.CaptureMetadata.serializer(), metadataJson) ?: return null
        return CaptureRecord(captureId, capturedAt, sessionId, taskId, presetId,
            runCatching { CaptureReview.valueOf(review) }.getOrDefault(CaptureReview.NONE), derived, meta)
    }
}

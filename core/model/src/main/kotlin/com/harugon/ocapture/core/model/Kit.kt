package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * 撮影キット（仕様書11.6節）：参考画像・プリセット・タスクをまとめた1つのZIPの目次。
 * ファイル名は目次のあるフォルダからの相対パス。参考画像には、使うタスクとプリセットの ID を書ける。
 *
 * ```json
 * {
 *   "schema": "com.harugon.ocapture.kit",
 *   "schemaVersion": 1,
 *   "name": "2026-12 新製品",
 *   "presets": ["presets/front.json"],
 *   "references": [ { "file": "references/front.jpg", "name": "正面のお手本", "tasks": ["A-001"] } ],
 *   "tasks": "tasks.json"
 * }
 * ```
 */
@Serializable
data class KitIndex(
    val schema: String = SchemaIds.KIT,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val name: String = "",
    val presets: List<String> = emptyList(),
    val references: List<KitReferenceEntry> = emptyList(),
    val tasks: String? = null,
)

@Serializable
data class KitReferenceEntry(
    val file: String,
    val name: String = "",
    /** この画像をお手本にするタスクの ID（タスクJSONの `id`）。 */
    val tasks: List<String> = emptyList(),
    /** この画像をお手本にするプリセットの ID。 */
    val presets: List<String> = emptyList(),
)

/** 撮影キットの参考画像。ID は画像の中身から決めるので、同じ画像は何度読み込んでも1つにまとまる。 */
class KitReference(val name: String, val bytes: ByteArray) {
    val id: String = "ref_" + sha256Hex(bytes).take(12)
}

/** 読み込んだ撮影キット。中身の検証は済んでいる。 */
data class ShootingKit(
    val name: String = "",
    val presets: List<CapturePreset> = emptyList(),
    val references: List<KitReference> = emptyList(),
    val tasks: TaskImportFile? = null,
    /** タスクの ID → 参考画像の ID。 */
    val taskReferences: Map<String, String> = emptyMap(),
    /** プリセットの ID → 参考画像の ID。 */
    val presetReferences: Map<String, String> = emptyMap(),
)

enum class KitProblemKind {
    /** 読み取れない・大きすぎる・途中で切れている。 */
    READ_ERROR, TOO_LARGE, BROKEN_ZIP,
    /** 端末への保存に失敗した。 */
    WRITE_ERROR,
    /** 読み込めるものが1つも入っていない。 */
    EMPTY, UNSUPPORTED_VERSION, INVALID_INDEX, MISSING_FILE, INVALID_PRESET, INVALID_TASKS, INVALID_IMAGE,
    MULTIPLE_TASK_FILES, DUPLICATE_PRESET_ID, UNKNOWN_LINK,
}

/** 読み込めない理由。[target] はファイル名や ID、[detail] は補足。 */
data class KitProblem(val kind: KitProblemKind, val target: String = "", val detail: String = "")

/** 重複の判定に使う、アプリにいま入っているデータ。 */
data class KitExisting(
    val presets: List<CapturePreset> = emptyList(),
    val references: List<ReferenceImage> = emptyList(),
    val projects: List<Project> = emptyList(),
    val sessions: List<CaptureSession> = emptyList(),
    val tasks: List<CaptureTask> = emptyList(),
)

/** 同じ ID で中身の違うプリセットがあるときの扱い。どちらでも、いまあるプリセットは変えない。 */
enum class KitPresetPolicy {
    /** キットの方を別のプリセットとして足し、キットのタスクで使う。 */
    ADD_COPY,
    /** キットの方は足さず、いまあるプリセットをキットのタスクで使う。 */
    USE_EXISTING,
}

/** 同じセッションがすでにあるときのタスクの入れ先。どちらでも、いまあるタスクは変えない。 */
enum class KitTaskTarget {
    /** いまあるセッションに、足りないタスクだけを足す。 */
    ADD_MISSING,
    /** 新しいセッションを作って全部入れる。 */
    NEW_SESSION,
}

/** すでにあるセッションと、キットのタスクとの比較。 */
data class KitSessionMatch(
    val session: CaptureSession,
    /** 中身も同じタスクの数。 */
    val same: Int,
    /** 同じ ID で中身の違うタスクの数。 */
    val changed: Int,
    /** セッションに無いタスクの数。 */
    val missing: Int,
    /** 撮影済み・採用・スキップなど、進んでいるタスクの数。 */
    val progressed: Int,
)

/** 取り込みの計画。読み込む前に画面へ出し、確定したらこのまま書き込む。含むのは追加するものだけ。 */
data class KitPlan(
    val newReferences: List<KitReference>,
    val reusedReferences: Int,
    val newPresets: List<CapturePreset>,
    /** 中身が同じなので足さないプリセットの数。 */
    val reusedPresets: Int,
    /** 同じ ID で中身の違うプリセットの名前。前に別のプリセットとして足したものは含まない。 */
    val conflictingPresets: List<String>,
    val newProject: Project?,
    val newSession: CaptureSession?,
    val newTasks: List<CaptureTask>,
    /** キットに入っているタスクの数。 */
    val totalTasks: Int,
    /** すでにある同じセッション。無ければ null。 */
    val sessionMatch: KitSessionMatch?,
    val taskTarget: KitTaskTarget,
    /** 参考画像を結び付けたタスクの数。 */
    val linkedTasks: Int,
    /** キットにもアプリにも無いプリセットを指しているタスクの数。 */
    val tasksWithoutPreset: Int,
) {
    val isEmpty: Boolean get() = newReferences.isEmpty() && newPresets.isEmpty() && newSession == null && newTasks.isEmpty()

    /** 取り込んだタスクが入るセッション。 */
    val sessionId: String? get() = newSession?.id ?: sessionMatch?.session?.id
    val sessionName: String? get() = newSession?.name ?: sessionMatch?.session?.name
}

/**
 * 撮影キットを、いま入っているデータと突き合わせて追加の計画を立てる（仕様書11.6節）。
 * 既存のデータを変える計画は作らない。
 */
object KitPlanner {
    fun plan(
        kit: ShootingKit,
        existing: KitExisting,
        now: Long,
        fallbackSessionName: String,
        presetPolicy: KitPresetPolicy = KitPresetPolicy.ADD_COPY,
        /** null なら [defaultTarget] で決める。 */
        taskTarget: KitTaskTarget? = null,
        newId: () -> String,
    ): KitPlan {
        // --- 参考画像 ---
        val references = kit.references.distinctBy { it.id }
        val existingReferences = existing.references.mapTo(HashSet()) { it.id }
        val newReferences = references.filter { it.id !in existingReferences }

        // --- プリセット ---
        val byId = existing.presets.associateBy { it.id }
        val names = existing.presets.mapTo(HashSet()) { it.name }
        val presetIds = HashMap<String, String>()
        val newPresets = mutableListOf<CapturePreset>()
        val conflicts = mutableListOf<String>()
        var reused = 0
        fun add(p: CapturePreset) {
            newPresets += p.copy(createdAtEpochMs = if (p.createdAtEpochMs > 0) p.createdAtEpochMs else now, updatedAtEpochMs = now)
            names += p.name
        }
        kit.presets.forEach { source ->
            // 書き出した端末の基準画像の ID は、この端末では意味を持たない。結び付けは目次だけで決める
            val p = source.copy(builtIn = false, referenceImageId = kit.presetReferences[source.id], featureSetId = null)
            val current = byId[p.id]
            when {
                current == null -> { presetIds[p.id] = p.id; add(p) }
                sameContent(p, current) -> { presetIds[p.id] = p.id; reused++ }
                else -> {
                    // 中身から決まる ID にして、同じキットをもう一度読み込んでも増えないようにする
                    val base = p.id + "~" + contentHash(p)
                    val id = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }
                        .first { c -> byId[c].let { it == null || sameContent(p, it) } }
                    when {
                        // 前に別のプリセットとして足してあるので、もう聞かずにそれを使う
                        byId[id] != null -> { presetIds[p.id] = id; reused++ }
                        presetPolicy == KitPresetPolicy.USE_EXISTING -> { presetIds[p.id] = p.id; conflicts += p.name }
                        else -> { presetIds[p.id] = id; conflicts += p.name; add(p.copy(id = id, name = uniqueName(p.name, names))) }
                    }
                }
            }
        }

        // --- タスク ---
        val file = kit.tasks
        if (file == null) {
            return KitPlan(newReferences, references.size - newReferences.size, newPresets, reused, conflicts,
                null, null, emptyList(), 0, null, KitTaskTarget.NEW_SESSION, 0, 0)
        }
        fun tasksFor(sessionId: String): List<CaptureTask> = file.tasks.mapIndexed { i, t ->
            CaptureTask(
                id = "$sessionId:${t.id ?: (i + 1).toString()}",
                sessionId = sessionId,
                subjectName = t.subject,
                instructions = t.instructions,
                requiredCuts = t.cuts,
                presetId = t.presetId?.let { presetIds[it] ?: it },
                note = t.note,
                orderIndex = i,
                referenceImageId = t.id?.let { kit.taskReferences[it] },
            )
        }
        val sessionName = file.session?.name?.ifBlank { null } ?: kit.name.ifBlank { fallbackSessionName }
        val project = file.project?.let { p -> existing.projects.filter { it.name == p.name }.maxByOrNull { it.createdAtEpochMs } }
        val tasksBySession = existing.tasks.groupBy { it.sessionId }
        val match = candidateSessions(file, sessionName, existing)
            .map { s -> compare(s, tasksFor(s.id), tasksBySession[s.id].orEmpty()) }
            .minWithOrNull(compareBy<KitSessionMatch>({ it.missing + it.changed }, { -it.session.createdAtEpochMs }))
        val target = if (match == null) KitTaskTarget.NEW_SESSION else taskTarget ?: defaultTarget(match)

        var newProject: Project? = null
        var newSession: CaptureSession? = null
        val newTasks = if (target == KitTaskTarget.ADD_MISSING && match != null) {
            val present = tasksBySession[match.session.id].orEmpty().mapTo(HashSet()) { it.id }
            tasksFor(match.session.id).filter { it.id !in present }
        } else {
            newProject = file.project?.takeIf { project == null }?.let { Project(newId(), it.name, it.description, it.tags, now) }
            val projectId = (project ?: newProject)?.id
            val taken = existing.sessions.filter { it.projectId == projectId }.mapTo(HashSet()) { it.name }
            val session = CaptureSession(
                id = newId(),
                projectId = projectId,
                name = uniqueName(sessionName, taken),
                presetId = file.session?.presetId?.let { presetIds[it] ?: it },
                environmentNote = file.session?.environmentNote.orEmpty(),
                createdAtEpochMs = now,
            )
            newSession = session
            tasksFor(session.id)
        }
        val known = byId.keys + newPresets.map { it.id }
        return KitPlan(
            newReferences = newReferences,
            reusedReferences = references.size - newReferences.size,
            newPresets = newPresets,
            reusedPresets = reused,
            conflictingPresets = conflicts,
            newProject = newProject,
            newSession = newSession,
            newTasks = newTasks,
            totalTasks = file.tasks.size,
            sessionMatch = match,
            taskTarget = target,
            linkedTasks = newTasks.count { it.referenceImageId != null },
            tasksWithoutPreset = newTasks.count { it.presetId != null && it.presetId !in known },
        )
    }

    /** 中身の変わったタスクがあれば新しいセッション、無ければ足りない分だけを足す。 */
    fun defaultTarget(match: KitSessionMatch): KitTaskTarget = if (match.changed > 0) KitTaskTarget.NEW_SESSION else KitTaskTarget.ADD_MISSING

    /**
     * 読み込むプリセットといまあるプリセットの中身が同じか。
     * 名前と日時は比べない。基準姿勢・レンズ・校正など端末で後から入る値は、キット側が空なら違いとみなさない。
     */
    fun sameContent(incoming: CapturePreset, current: CapturePreset): Boolean = incoming.copy(
        id = current.id,
        name = current.name,
        builtIn = current.builtIn,
        deviceModel = incoming.deviceModel ?: current.deviceModel,
        lens = incoming.lens ?: current.lens,
        capture = incoming.capture.copy(lensKey = incoming.capture.lensKey ?: current.capture.lensKey),
        referenceImageId = incoming.referenceImageId ?: current.referenceImageId,
        featureSetId = current.featureSetId,
        markerBoard = incoming.markerBoard ?: current.markerBoard,
        referencePose = incoming.referencePose ?: current.referencePose,
        calibrationProfileId = incoming.calibrationProfileId ?: current.calibrationProfileId,
        createdAtEpochMs = current.createdAtEpochMs,
        updatedAtEpochMs = current.updatedAtEpochMs,
    ) == current

    private fun candidateSessions(file: TaskImportFile, name: String, existing: KitExisting): List<CaptureSession> {
        val projectIds = file.project?.let { p -> existing.projects.filter { it.name == p.name }.mapTo(HashSet()) { it.id } }
        // 前に「別のセッション」として入れたもの（名前の後ろに番号が付く）も同じキットの候補にする
        val numbered = Regex(Regex.escape(name) + """ \(\d+\)""")
        return existing.sessions.filter { s ->
            (if (projectIds == null) s.projectId == null else s.projectId in projectIds) && (s.name == name || numbered.matches(s.name))
        }
    }

    private fun compare(session: CaptureSession, incoming: List<CaptureTask>, current: List<CaptureTask>): KitSessionMatch {
        val byId = current.associateBy { it.id }
        var same = 0
        var changed = 0
        incoming.forEach { t ->
            val c = byId[t.id] ?: return@forEach
            if (t.copy(status = c.status, acceptedCaptureId = c.acceptedCaptureId, orderIndex = c.orderIndex) == c) same++ else changed++
        }
        return KitSessionMatch(session, same, changed, incoming.size - same - changed, current.count { it.status != TaskStatus.PENDING })
    }

    private fun uniqueName(name: String, taken: Set<String>): String =
        if (name !in taken) name else generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { it !in taken }

    private fun contentHash(p: CapturePreset): String =
        sha256Hex(OCaptureJson.default.encodeToString(CapturePreset.serializer(), p.copy(createdAtEpochMs = 0, updatedAtEpochMs = 0)).toByteArray()).take(8)
}

private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

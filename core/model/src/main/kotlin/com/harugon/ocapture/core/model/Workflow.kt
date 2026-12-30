package com.harugon.ocapture.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** プロジェクト（仕様書11.2節）。 */
@Serializable
data class Project(
    val id: String,
    val name: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val createdAtEpochMs: Long,
)

/** 撮影セッション（仕様書11.3節）。 */
@Serializable
data class CaptureSession(
    val id: String,
    val projectId: String?,
    val name: String,
    val presetId: String? = null,
    val referenceImageId: String? = null,
    val environmentNote: String = "",
    val createdAtEpochMs: Long,
)

@Serializable
enum class TaskStatus {
    @SerialName("Pending") PENDING,
    @SerialName("Captured") CAPTURED,
    @SerialName("Needs Retake") NEEDS_RETAKE,
    @SerialName("Accepted") ACCEPTED,
    @SerialName("Skipped") SKIPPED,
}

/** 撮影タスク（仕様書11.4節）。 */
@Serializable
data class CaptureTask(
    val id: String,
    val sessionId: String,
    val subjectName: String,
    val instructions: String = "",
    val requiredCuts: List<String> = emptyList(),
    val presetId: String? = null,
    val status: TaskStatus = TaskStatus.PENDING,
    val acceptedCaptureId: String? = null,
    val note: String = "",
    val orderIndex: Int = 0,
    /** お手本にする基準画像。撮影画面でこのタスクを選ぶと切り替わる。 */
    val referenceImageId: String? = null,
)

/**
 * 汎用タスク読み込みJSON（仕様書11.5節）。特定サイトのデータ構造には依存しない。
 *
 * ```json
 * {
 *   "schema": "com.harugon.ocapture.tasks",
 *   "schemaVersion": 1,
 *   "session": { "name": "2026-12 新製品", "presetId": "builtin.front" },
 *   "tasks": [ { "id": "A-001", "subject": "Item A", "cuts": ["front","back"], "instructions": "..." } ]
 * }
 * ```
 */
@Serializable
data class TaskImportFile(
    val schema: String = SchemaIds.TASKS,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val project: TaskImportProject? = null,
    val session: TaskImportSession? = null,
    val tasks: List<TaskImportItem>,
)

@Serializable
data class TaskImportProject(val name: String, val description: String = "", val tags: List<String> = emptyList())

@Serializable
data class TaskImportSession(val name: String, val presetId: String? = null, val environmentNote: String = "")

@Serializable
data class TaskImportItem(
    val id: String? = null,
    val subject: String,
    val instructions: String = "",
    val cuts: List<String> = emptyList(),
    val presetId: String? = null,
    val note: String = "",
)

sealed interface TaskImportResult {
    data class Success(val file: TaskImportFile, val warnings: List<String>) : TaskImportResult
    data class Failure(val errors: List<String>) : TaskImportResult
}

object TaskImporter {
    fun parse(json: String): TaskImportResult {
        val file = try {
            OCaptureJson.default.decodeFromString(TaskImportFile.serializer(), json)
        } catch (e: SerializationException) {
            return TaskImportResult.Failure(listOf("invalid JSON: ${e.message}"))
        } catch (e: IllegalArgumentException) {
            return TaskImportResult.Failure(listOf("invalid JSON: ${e.message}"))
        }
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (file.schema != SchemaIds.TASKS) errors += "schema must be ${SchemaIds.TASKS}"
        if (file.schemaVersion > SchemaIds.CURRENT_VERSION) errors += "unsupported schemaVersion ${file.schemaVersion}"
        if (file.tasks.isEmpty()) errors += "tasks is empty"
        file.tasks.forEachIndexed { i, t -> if (t.subject.isBlank()) errors += "tasks[$i].subject is empty" }
        val ids = file.tasks.mapNotNull { it.id }
        if (ids.size != ids.toSet().size) errors += "duplicate task ids"
        if (file.tasks.size > 5000) warnings += "large task list (${file.tasks.size})"
        return if (errors.isEmpty()) TaskImportResult.Success(file, warnings) else TaskImportResult.Failure(errors)
    }
}

@Serializable
enum class CaptureReview { NONE, ACCEPTED, NEEDS_RETAKE }

/** 撮影記録（CaptureRecord）。詳細は [metadata] に保持する。 */
@Serializable
data class CaptureRecord(
    val captureId: String,
    val capturedAtEpochMs: Long,
    val sessionId: String? = null,
    val taskId: String? = null,
    val presetId: String? = null,
    val review: CaptureReview = CaptureReview.NONE,
    /** 合成・派生画像（原本ではない）か。 */
    val derived: Boolean = false,
    val metadata: CaptureMetadata,
) {
    val primaryFile: FileRecord?
        get() = metadata.files.firstOrNull { it.role == FileRole.ORIGINAL_JPEG }
            ?: metadata.files.firstOrNull { it.role == FileRole.DERIVED_COMPOSITE }
            ?: metadata.files.firstOrNull { it.role == FileRole.ORIGINAL_RAW }
    val hasRaw: Boolean get() = metadata.files.any { it.role == FileRole.ORIGINAL_RAW }
    val hasJpeg: Boolean get() = metadata.files.any { it.role == FileRole.ORIGINAL_JPEG }
}

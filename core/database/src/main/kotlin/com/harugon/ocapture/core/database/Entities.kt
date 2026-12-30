package com.harugon.ocapture.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * 複合的な値は JSON 列に保存し、検索・並べ替えに使う項目だけを列として持つ。
 * JSON はスキーマバージョン付きで、未知のキーは読み込み時に無視する。
 */

@Entity(tableName = "presets")
data class PresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val builtIn: Boolean,
    val updatedAt: Long,
    val json: String,
)

@Entity(tableName = "reference_images")
data class ReferenceImageEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val json: String,
)

@Entity(tableName = "calibration_profiles", indices = [Index("lensKey")])
data class CalibrationEntity(
    @PrimaryKey val id: String,
    val deviceModel: String,
    val lensKey: String,
    val createdAt: Long,
    val json: String,
)

@Entity(tableName = "marker_boards")
data class MarkerBoardEntity(
    @PrimaryKey val id: String,
    val name: String,
    val json: String,
)

@Entity(tableName = "device_profiles")
data class DeviceProfileEntity(
    @PrimaryKey val fingerprint: String,
    val probedAt: Long,
    val json: String,
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val tagsJson: String,
    val createdAt: Long,
)

@Entity(tableName = "sessions", indices = [Index("projectId")])
data class SessionEntity(
    @PrimaryKey val id: String,
    val projectId: String?,
    val name: String,
    val presetId: String?,
    val referenceImageId: String?,
    val environmentNote: String,
    val createdAt: Long,
)

@Entity(tableName = "tasks", indices = [Index("sessionId")])
data class TaskEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val subjectName: String,
    val instructions: String,
    val requiredCutsJson: String,
    val presetId: String?,
    val status: String,
    val acceptedCaptureId: String?,
    val note: String,
    val orderIndex: Int,
    val referenceImageId: String? = null,
)

/** まとめ読み込みで追加したものの控え。 */
@Entity(tableName = "kit_imports")
data class KitImportEntity(
    @PrimaryKey val id: String,
    val name: String,
    val importedAt: Long,
    val json: String,
)

@Entity(tableName = "captures", indices = [Index("sessionId"), Index("taskId"), Index("capturedAt")])
data class CaptureEntity(
    @PrimaryKey val captureId: String,
    val capturedAt: Long,
    val sessionId: String?,
    val taskId: String?,
    val presetId: String?,
    val review: String,
    val derived: Boolean,
    val metadataJson: String,
)

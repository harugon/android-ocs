package com.harugon.ocapture.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PresetDao {
    @Query("SELECT * FROM presets ORDER BY builtIn DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<PresetEntity>>

    @Query("SELECT * FROM presets WHERE id = :id")
    suspend fun get(id: String): PresetEntity?

    @Query("SELECT COUNT(*) FROM presets WHERE builtIn = 1")
    suspend fun builtInCount(): Int

    @Upsert
    suspend fun upsert(entity: PresetEntity)

    /** 追加だけを行う。同じ ID の行があれば例外になり、上書きしない。 */
    @Insert
    suspend fun insertAll(entities: List<PresetEntity>)

    @Query("DELETE FROM presets WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ReferenceImageDao {
    @Query("SELECT * FROM reference_images ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ReferenceImageEntity>>

    @Query("SELECT * FROM reference_images WHERE id = :id")
    suspend fun get(id: String): ReferenceImageEntity?

    @Upsert
    suspend fun upsert(entity: ReferenceImageEntity)

    /** 追加だけを行う。同じ ID の行があれば例外になり、上書きしない。 */
    @Insert
    suspend fun insertAll(entities: List<ReferenceImageEntity>)

    @Query("DELETE FROM reference_images WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CalibrationDao {
    @Query("SELECT * FROM calibration_profiles ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CalibrationEntity>>

    @Query("SELECT * FROM calibration_profiles WHERE id = :id")
    suspend fun get(id: String): CalibrationEntity?

    @Query("SELECT * FROM calibration_profiles WHERE deviceModel = :model AND lensKey = :lensKey ORDER BY createdAt DESC")
    suspend fun forLens(model: String, lensKey: String): List<CalibrationEntity>

    @Upsert
    suspend fun upsert(entity: CalibrationEntity)

    @Query("DELETE FROM calibration_profiles WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MarkerBoardDao {
    @Query("SELECT * FROM marker_boards ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<MarkerBoardEntity>>

    @Query("SELECT * FROM marker_boards WHERE id = :id")
    suspend fun get(id: String): MarkerBoardEntity?

    @Upsert
    suspend fun upsert(entity: MarkerBoardEntity)

    @Query("DELETE FROM marker_boards WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface DeviceProfileDao {
    @Query("SELECT * FROM device_profiles WHERE fingerprint = :fingerprint")
    suspend fun get(fingerprint: String): DeviceProfileEntity?

    @Query("SELECT * FROM device_profiles ORDER BY probedAt DESC LIMIT 1")
    fun observeLatest(): Flow<DeviceProfileEntity?>

    @Upsert
    suspend fun upsert(entity: DeviceProfileEntity)
}

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: String): ProjectEntity?

    @Upsert
    suspend fun upsert(entity: ProjectEntity)

    @Insert
    suspend fun insert(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun observeByProject(projectId: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SessionEntity?

    @Upsert
    suspend fun upsert(entity: SessionEntity)

    @Insert
    suspend fun insert(entity: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY sessionId, orderIndex, subjectName")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE sessionId = :sessionId ORDER BY orderIndex, subjectName")
    fun observeBySession(sessionId: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: String): TaskEntity?

    @Upsert
    suspend fun upsert(entity: TaskEntity)

    @Upsert
    suspend fun upsertAll(entities: List<TaskEntity>)

    @Insert
    suspend fun insertAll(entities: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM tasks WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Dao
interface KitImportDao {
    @Query("SELECT * FROM kit_imports ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<KitImportEntity>>

    @Upsert
    suspend fun upsert(entity: KitImportEntity)

    @Query("DELETE FROM kit_imports WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CaptureDao {
    @Query("SELECT * FROM captures ORDER BY capturedAt DESC")
    fun observeAll(): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE sessionId = :sessionId ORDER BY capturedAt DESC")
    fun observeBySession(sessionId: String): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE taskId = :taskId ORDER BY capturedAt DESC")
    fun observeByTask(taskId: String): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE captureId = :id")
    suspend fun get(id: String): CaptureEntity?

    @Query("SELECT * FROM captures WHERE captureId IN (:ids)")
    suspend fun getAll(ids: List<String>): List<CaptureEntity>

    @Query("SELECT * FROM captures ORDER BY capturedAt DESC LIMIT 1")
    fun observeLatest(): Flow<CaptureEntity?>

    @Upsert
    suspend fun upsert(entity: CaptureEntity)

    @Query("UPDATE captures SET review = :review WHERE captureId = :id")
    suspend fun setReview(id: String, review: String)

    @Query("DELETE FROM captures WHERE captureId = :id")
    suspend fun delete(id: String)
}

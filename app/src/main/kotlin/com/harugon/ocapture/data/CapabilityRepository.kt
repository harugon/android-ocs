package com.harugon.ocapture.data

import android.os.Build
import com.harugon.ocapture.core.camera.CapabilityProbe
import com.harugon.ocapture.core.database.OCaptureRepository
import com.harugon.ocapture.core.model.CameraCapabilityReport
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.StreamProbeResult
import com.harugon.ocapture.core.storage.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 端末診断結果の管理（CAM-004）。初回起動時・OS/ファームウェア更新後（fingerprint変化）に再診断する。
 */
class CapabilityRepository(
    private val probe: CapabilityProbe,
    private val repository: OCaptureRepository,
    private val preferences: AppPreferences,
    private val appVersion: String,
) {
    private val _report = MutableStateFlow<CameraCapabilityReport?>(null)
    val report: StateFlow<CameraCapabilityReport?> = _report.asStateFlow()
    private val mutex = Mutex()

    suspend fun load(force: Boolean = false): CameraCapabilityReport = mutex.withLock {
        withContext(Dispatchers.IO) {
            val fp = Build.FINGERPRINT
            val cached = if (force) null else repository.capabilityReport(fp)
            val r = cached ?: probe.probe(appVersion).also { fresh ->
                // 以前の実測値は同じ端末構成なら引き継ぐ
                val old = repository.capabilityReport(fp)
                val merged = if (old != null) mergeMeasured(fresh, old) else fresh
                repository.saveCapabilityReport(merged)
                preferences.update { it.copy(lastProbeFingerprint = fp) }
            }
            val final = repository.capabilityReport(fp) ?: r
            _report.value = final
            final
        }
    }

    suspend fun updateMeasured(lensKey: String, results: List<StreamProbeResult>) = mutex.withLock {
        val current = _report.value ?: return@withLock
        val updated = current.copy(lenses = current.lenses.map { l ->
            if (l.lens.key != lensKey) l else l.copy(streams = mergeStreams(l.streams, results))
        })
        repository.saveCapabilityReport(updated)
        _report.value = updated
    }

    private fun mergeMeasured(fresh: CameraCapabilityReport, old: CameraCapabilityReport) = fresh.copy(
        lenses = fresh.lenses.map { l ->
            val prev = old.lens(l.lens.key)
            if (prev == null) l else l.copy(streams = mergeStreams(l.streams, prev.streams.filter { it.measured }))
        },
    )

    private fun mergeStreams(base: List<StreamProbeResult>, measured: List<StreamProbeResult>): List<StreamProbeResult> {
        val m = measured.associateBy { it.combination }
        val merged = base.map { b -> m[b.combination]?.let { it.copy(queried = b.queried ?: it.queried) } ?: b }
        return merged + measured.filter { r -> base.none { it.combination == r.combination } }
    }

    fun lens(key: String?): LensCapability? = key?.let { _report.value?.lens(it) }
}

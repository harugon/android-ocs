package com.harugon.ocapture.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.harugon.ocapture.core.database.OCaptureRepository
import com.harugon.ocapture.core.model.CaptureRecord
import com.harugon.ocapture.core.model.FeatureParams
import com.harugon.ocapture.core.model.KitReference
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.ReferenceImage
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.storage.CaptureStorage
import com.harugon.ocapture.core.storage.ReferenceStore
import com.harugon.ocapture.core.vision.FeatureEngine
import com.harugon.ocapture.core.vision.ImageAnalysis
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.core.vision.ReferenceFeatures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.util.UUID

/**
 * 基準画像の作成・特徴点登録（仕様書6.3節、7.2節）。
 * 基準画像は表示向き（EXIF適用済み）で保存し、特徴点は長辺 [FEATURE_LONG_EDGE] の縮小画像から計算する。
 */
class ReferenceService(
    private val context: Context,
    private val storage: CaptureStorage,
    private val store: ReferenceStore,
    private val repository: OCaptureRepository,
) {
    /** 撮影済み画像から基準画像を作る。 */
    suspend fun createFromCapture(record: CaptureRecord, name: String, params: FeatureParams = FeatureParams()): ReferenceImage? {
        val file = record.primaryFile ?: return null
        if (file.mimeType != "image/jpeg") return null
        return create(name, record.captureId, params) { storage.openInput(file.uri) }
    }

    /** 端末内の画像（Photo Picker / SAF）から基準画像を作る。 */
    suspend fun createFromUri(uri: Uri, name: String, params: FeatureParams = FeatureParams()): ReferenceImage? =
        create(name, null, params) { context.contentResolver.openInputStream(uri) }

    /**
     * 撮影キットの画像から基準画像のファイルを作る。データベースにはまだ登録しない。
     * 途中で取りやめるときは [discard] でファイルを消す。
     */
    suspend fun prepare(image: KitReference): ReferenceImage? = withContext(Dispatchers.IO) {
        val (fileName, size) = store.importReference(image.id, { image.bytes.inputStream() }) ?: return@withContext null
        val ref = ReferenceImage(id = image.id, name = image.name, fileName = fileName, size = size, createdAtEpochMs = System.currentTimeMillis())
        try {
            computeFeatures(ref, FeatureParams())
        } catch (e: Exception) {
            discard(ref)
            throw e
        }
    }

    /** [prepare] で作ったファイルを消す。 */
    fun discard(ref: ReferenceImage) = store.delete(ref.fileName, ref.featureSetId)

    private suspend fun create(name: String, sourceCaptureId: String?, params: FeatureParams, open: () -> java.io.InputStream?): ReferenceImage? =
        withContext(Dispatchers.IO) {
            val id = "ref_" + UUID.randomUUID().toString().take(12)
            val (fileName, size) = store.importReference(id, open) ?: return@withContext null
            val now = System.currentTimeMillis()
            var ref = ReferenceImage(id = id, name = name, fileName = fileName, size = size, sourceCaptureId = sourceCaptureId, createdAtEpochMs = now)
            ref = computeFeatures(ref, params)
            repository.saveReferenceImage(ref)
            ref
        }

    /** ROI・除外領域を更新し、特徴点を再計算する。 */
    suspend fun updateRegions(ref: ReferenceImage, roi: NormalizedRect?, exclusions: List<NormalizedRect>, params: FeatureParams = FeatureParams()): ReferenceImage =
        withContext(Dispatchers.IO) {
            val updated = computeFeatures(ref.copy(roi = roi, exclusions = exclusions), params)
            repository.saveReferenceImage(updated)
            updated
        }

    suspend fun save(ref: ReferenceImage) = repository.saveReferenceImage(ref)

    private fun computeFeatures(ref: ReferenceImage, params: FeatureParams): ReferenceImage {
        if (!OpenCv.ensureInitialized()) return ref
        val gray = analysisGray(ref) ?: return ref
        return try {
            val stats = ImageAnalysis.stats(gray)
            val engine = FeatureEngine(params)
            val features = engine.register(gray, ref.roi, ref.exclusions)
            val featureName = "${ref.id}_${params.algorithm.name.lowercase()}.feat"
            store.featureFile(ref.featureSetId ?: "").takeIf { ref.featureSetId != null && ref.featureSetId != featureName }?.delete()
            features.writeTo(store.featureFile(featureName))
            features.release()
            engine.release()
            ref.copy(featureSetId = featureName, meanLuminance = stats.meanLuminance)
        } finally {
            gray.release()
        }
    }

    /** 解析解像度（長辺1280）のグレー画像。 */
    fun analysisGray(ref: ReferenceImage): Mat? {
        val bmp = OpenCv.decodeSampled(store.referenceFile(ref.fileName), FEATURE_LONG_EDGE) ?: return null
        val scaled = scaleToLongEdge(bmp, FEATURE_LONG_EDGE)
        val gray = OpenCv.grayOf(scaled)
        if (scaled !== bmp) scaled.recycle()
        bmp.recycle()
        return gray
    }

    fun loadFeatures(ref: ReferenceImage): ReferenceFeatures? {
        val name = ref.featureSetId ?: return null
        val f = store.featureFile(name)
        if (!f.exists() || !OpenCv.ensureInitialized()) return null
        return runCatching { ReferenceFeatures.readFrom(f) }.getOrNull()
    }

    fun loadBitmap(ref: ReferenceImage, maxLongEdge: Int = 2048): Bitmap? =
        OpenCv.decodeSampled(store.referenceFile(ref.fileName), maxLongEdge)?.let { scaleToLongEdge(it, maxLongEdge) }

    fun referenceFile(ref: ReferenceImage) = store.referenceFile(ref.fileName)

    suspend fun delete(ref: ReferenceImage) = withContext(Dispatchers.IO) {
        store.delete(ref.fileName, ref.featureSetId)
        repository.deleteReferenceImage(ref.id)
    }

    companion object {
        const val FEATURE_LONG_EDGE = 1280

        fun featureSize(ref: Size2): Size2 {
            val s = FEATURE_LONG_EDGE.toDouble() / ref.longEdge
            return if (s >= 1.0) ref else Size2((ref.width * s).toInt().coerceAtLeast(1), (ref.height * s).toInt().coerceAtLeast(1))
        }

        private fun scaleToLongEdge(bmp: Bitmap, longEdge: Int): Bitmap {
            val l = maxOf(bmp.width, bmp.height)
            if (l <= longEdge) return bmp
            val s = longEdge.toDouble() / l
            return Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        }
    }
}

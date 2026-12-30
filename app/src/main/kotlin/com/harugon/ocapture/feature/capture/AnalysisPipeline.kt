package com.harugon.ocapture.feature.capture

import android.graphics.Bitmap
import android.os.SystemClock
import com.harugon.ocapture.core.camera.FrameAnalyzer
import com.harugon.ocapture.core.camera.LumaFrame
import com.harugon.ocapture.core.model.Anchor
import com.harugon.ocapture.core.model.AnchorObservation
import com.harugon.ocapture.core.model.CameraIntrinsics
import com.harugon.ocapture.core.model.CameraPose
import com.harugon.ocapture.core.model.CoordinateMapper
import com.harugon.ocapture.core.model.FeatureMetrics
import com.harugon.ocapture.core.model.FeatureParams
import com.harugon.ocapture.core.model.ImageStats
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.NormalizedPoint
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.PointD
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.WbGains
import com.harugon.ocapture.core.vision.AnchorTracker
import com.harugon.ocapture.core.vision.FeatureEngine
import com.harugon.ocapture.core.vision.ImageAnalysis
import com.harugon.ocapture.core.vision.MarkerEngine
import com.harugon.ocapture.core.vision.OpenCv
import com.harugon.ocapture.core.vision.ReferenceFeatures
import com.harugon.ocapture.core.vision.oriented
import org.opencv.core.Mat
import kotlin.math.abs

/** 解析パイプラインの設定。撮影画面の状態から組み立てる。 */
data class AnalysisConfig(
    val enabled: Boolean = true,
    val maxFps: Int = 15,
    /** バッファ → 表示向きの回転（度）。 */
    val rotationDeg: Int = 0,
    val featureEnabled: Boolean = false,
    val featureParams: FeatureParams = FeatureParams(),
    val markerEnabled: Boolean = false,
    val markerBoard: MarkerBoard? = null,
    /** 解析バッファ（センサー向き）に合わせた内部パラメータ。 */
    val intrinsics: CameraIntrinsics? = null,
    val anchorsEnabled: Boolean = false,
    val anchors: List<Anchor> = emptyList(),
    val histogram: Boolean = false,
    val rgbHistogram: Boolean = false,
    val zebra: Boolean = false,
    val zebraThreshold: Float = 0.95f,
    val peaking: Boolean = false,
    val difference: Boolean = false,
    val showFeatures: Boolean = false,
    val roi: NormalizedRect? = null,
)

data class MarkerOverlay(val id: Int, val corners: List<NormalizedPoint>, val known: Boolean)

/** 1フレームの解析結果（表示向きの正規化座標）。 */
data class AnalysisResult(
    val timestampNs: Long,
    val orientedSize: Size2,
    val stats: ImageStats,
    val feature: FeatureMetrics?,
    val featureAspectMismatch: Boolean,
    val markers: List<MarkerOverlay>,
    val pose: CameraPose?,
    val anchors: List<AnchorObservation>,
    val lumaHistogram: IntArray?,
    val rgbHistogram: Triple<IntArray, IntArray, IntArray>?,
    val zebra: Bitmap?,
    val peaking: Bitmap?,
    val difference: Bitmap?,
    val processingMs: Long,
)

/**
 * プレビュー解析（仕様書6章・9章）。カメラエンジンの解析スレッドで実行される。
 * 解析画像は保存しない（5.2節）。処理が間に合わないフレームはエンジン側で破棄される。
 */
class AnalysisPipeline(private val onResult: (AnalysisResult) -> Unit) : FrameAnalyzer {
    @Volatile
    var config: AnalysisConfig = AnalysisConfig()

    @Volatile
    private var reference: ReferenceFeatures? = null

    @Volatile
    private var referenceGray: Mat? = null
    private var anchorTracker: AnchorTracker? = null
    private var featureEngine: FeatureEngine? = null
    private var featureEngineParams: FeatureParams? = null
    private var markerEngine: MarkerEngine? = null
    private var markerDictionary: Any? = null
    private var lastRunMs = 0L
    private var zebraPhase = 0

    @Volatile
    private var grayCardRequest: Pair<NormalizedRect, WbGains>? = null

    @Volatile
    var onGrayCard: ((WbGains?) -> Unit)? = null

    private val lock = Any()

    /** 基準画像の特徴点とグレー画像（表示向き・特徴点解像度）を設定する。所有権を移す。 */
    fun setReference(features: ReferenceFeatures?, gray: Mat?) = synchronized(lock) {
        reference?.release()
        referenceGray?.release()
        anchorTracker = null
        reference = features
        referenceGray = gray
        if (gray != null) anchorTracker = AnchorTracker(gray)
    }

    fun requestGrayCard(roi: NormalizedRect, current: WbGains) {
        grayCardRequest = roi to current
    }

    fun release() = synchronized(lock) {
        setReference(null, null)
        featureEngine?.release()
        featureEngine = null
    }

    override fun analyze(frame: LumaFrame) {
        val cfg = config
        val now = SystemClock.elapsedRealtime()
        val gcr = grayCardRequest
        if (gcr != null) {
            grayCardRequest = null
            onGrayCard?.invoke(runCatching { ImageAnalysis.grayCardGains(frame, gcr.first, gcr.second) }.getOrNull())
        }
        if (!cfg.enabled) return
        if (now - lastRunMs < 1000L / cfg.maxFps.coerceIn(1, 60)) return
        lastRunMs = now
        if (!OpenCv.ensureInitialized()) return
        synchronized(lock) { runAnalysis(frame, cfg, now) }
    }

    private fun runAnalysis(frame: LumaFrame, cfg: AnalysisConfig, startMs: Long) {
        val sensorGray = OpenCv.grayOf(frame)
        val gray = sensorGray.oriented(cfg.rotationDeg)
        val orientedSize = Size2(gray.cols(), gray.rows())
        val mapper = CoordinateMapper(frame.size, cfg.rotationDeg, 1.0, 1.0)
        try {
            val stats = ImageAnalysis.stats(gray)

            // --- 特徴点（ALN-012）---
            var feature: FeatureMetrics? = null
            var mismatch = false
            val ref = reference
            var resized: Mat? = null
            if (ref != null && (cfg.featureEnabled || cfg.anchorsEnabled || cfg.difference)) {
                mismatch = abs(orientedSize.aspect - ref.imageSize.aspect) / ref.imageSize.aspect > 0.02
                resized = OpenCv.resizeTo(gray, ref.imageSize)
            }
            if (cfg.featureEnabled && ref != null && resized != null) {
                val engine = featureEngine.takeIf { featureEngineParams == cfg.featureParams }
                    ?: FeatureEngine(cfg.featureParams).also { featureEngine?.release(); featureEngine = it; featureEngineParams = cfg.featureParams }
                feature = runCatching { engine.match(ref, resized) }.getOrNull()
            }

            // --- マーカー（ALN-020/021）---
            var markers = emptyList<MarkerOverlay>()
            var pose: CameraPose? = null
            val board = cfg.markerBoard
            if (cfg.markerEnabled && board != null) {
                val engine = markerEngine.takeIf { markerDictionary == board.dictionary }
                    ?: MarkerEngine(board.dictionary).also { markerEngine = it; markerDictionary = board.dictionary }
                val det = runCatching { engine.detectWithPose(sensorGray, board, cfg.intrinsics, cfg.rotationDeg) }.getOrNull()
                if (det != null) {
                    pose = det.pose
                    markers = det.markers.map { m ->
                        MarkerOverlay(m.id, m.corners.map { mapper.bufferToNormalized(PointD(it.x, it.y)) }, board.markers.any { it.id == m.id })
                    }
                }
            }

            // --- アンカー（ALN-032）---
            val anchors = if (cfg.anchorsEnabled && resized != null && cfg.anchors.isNotEmpty()) {
                runCatching { anchorTracker?.observe(cfg.anchors, resized) }.getOrNull().orEmpty()
            } else emptyList()

            // --- 表示補助（9.2節）。表示用に縮小して負荷を抑える ---
            val needsSmall = cfg.zebra || cfg.peaking || cfg.difference
            val small = if (needsSmall) OpenCv.resizeTo(gray, scaledSize(orientedSize, 640)) else null
            val zebra = if (cfg.zebra && small != null) ImageAnalysis.zebra(small, cfg.zebraThreshold, zebraPhase++) else null
            val peaking = if (cfg.peaking && small != null) ImageAnalysis.focusPeaking(small) else null
            val difference = if (cfg.difference && small != null && referenceGray != null) {
                val refSmall = OpenCv.resizeTo(referenceGray!!, Size2(small.cols(), small.rows()))
                ImageAnalysis.difference(refSmall, small).also { refSmall.release() }
            } else null
            small?.release()
            resized?.release()

            val luma = if (cfg.histogram) ImageAnalysis.lumaHistogram(frame) else null
            val rgb = if (cfg.rgbHistogram) ImageAnalysis.rgbHistogram(frame) else null

            onResult(
                AnalysisResult(
                    frame.timestampNs, orientedSize, stats, feature, mismatch, markers, pose, anchors,
                    luma, rgb, zebra, peaking, difference, SystemClock.elapsedRealtime() - startMs,
                ),
            )
        } finally {
            if (gray !== sensorGray) gray.release()
            sensorGray.release()
        }
    }

    private fun scaledSize(s: Size2, longEdge: Int): Size2 {
        if (s.longEdge <= longEdge) return s
        val k = longEdge.toDouble() / s.longEdge
        return Size2((s.width * k).toInt().coerceAtLeast(1), (s.height * k).toInt().coerceAtLeast(1))
    }
}

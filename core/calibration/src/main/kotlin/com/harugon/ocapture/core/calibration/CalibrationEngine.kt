package com.harugon.ocapture.core.calibration

import com.harugon.ocapture.core.model.CalibrationProfile
import com.harugon.ocapture.core.model.CalibrationSource
import com.harugon.ocapture.core.model.CalibrationTarget
import com.harugon.ocapture.core.model.CameraIntrinsics
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.vision.MarkerEngine
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.objdetect.CharucoBoard
import org.opencv.objdetect.CharucoDetector
import org.opencv.objdetect.Objdetect
import java.util.UUID

/** 1枚分の検出結果。 */
data class CalibrationSample(val imagePoints: List<Point>, val objectPoints: List<Point3>, val center: Point, val spread: Double)

data class CalibrationResult(val intrinsics: CameraIntrinsics, val rmsErrorPx: Double, val sampleCount: Int)

/**
 * カメラ校正（仕様書7.1〜7.2節）。チェッカーボードまたは ChArUco で内部パラメータを推定する。
 * 校正は解析画像（センサー向き）の解像度で行い、[CameraIntrinsics.scaledTo] で同じ視野の他解像度へ換算する。
 */
class CalibrationEngine(private val target: CalibrationTarget) {
    private val samples = mutableListOf<CalibrationSample>()
    private var imageSize: Size2? = null

    private val charuco: CharucoDetector? = if (target.type == CalibrationSource.CHARUCO) {
        val dict = Objdetect.getPredefinedDictionary(MarkerEngine.dictionaryId(target.dictionary))
        val board = CharucoBoard(Size(target.columns.toDouble(), target.rows.toDouble()),
            target.squareSizeMm.toFloat(), target.markerSizeMm.toFloat(), dict)
        CharucoDetector(board)
    } else null

    val sampleCount: Int get() = samples.size

    /** 被写体ボードの写り方の多様性（画面9分割の被覆率）。 */
    val coverage: Double
        get() {
            val size = imageSize ?: return 0.0
            val cells = samples.map { s ->
                val gx = (s.center.x / size.width * 3).toInt().coerceIn(0, 2)
                val gy = (s.center.y / size.height * 3).toInt().coerceIn(0, 2)
                gy * 3 + gx
            }.toSet()
            return cells.size / 9.0
        }

    fun clear() {
        samples.clear()
        imageSize = null
    }

    /** ボードを検出する（追加はしない）。 */
    fun detect(gray: Mat): CalibrationSample? = when (target.type) {
        CalibrationSource.CHARUCO -> detectCharuco(gray)
        else -> detectChessboard(gray)
    }

    /**
     * 検出できれば標本として追加する。直前の標本とほぼ同じ位置・大きさなら重複として追加しない。
     */
    fun addIfDetected(gray: Mat): CalibrationSample? {
        val s = detect(gray) ?: return null
        val size = Size2(gray.cols(), gray.rows())
        if (imageSize != null && imageSize != size) clear()
        imageSize = size
        val dup = samples.any { p ->
            kotlin.math.hypot(p.center.x - s.center.x, p.center.y - s.center.y) < size.width * 0.05 &&
                kotlin.math.abs(p.spread - s.spread) / p.spread < 0.1
        }
        if (dup) return null
        samples += s
        return s
    }

    private fun detectChessboard(gray: Mat): CalibrationSample? {
        val pattern = Size(target.columns.toDouble(), target.rows.toDouble())
        val corners = Mat()
        val found = Calib3d.findChessboardCornersSB(gray, pattern, corners, Calib3d.CALIB_CB_NORMALIZE_IMAGE + Calib3d.CALIB_CB_ACCURACY)
        if (!found || corners.empty()) {
            corners.release()
            return null
        }
        val pts = MatOfPoint2f(corners).toList()
        corners.release()
        val obj = buildList {
            for (r in 0 until target.rows) for (c in 0 until target.columns) add(Point3(c * target.squareSizeMm, r * target.squareSizeMm, 0.0))
        }
        return sample(pts, obj)
    }

    private fun detectCharuco(gray: Mat): CalibrationSample? {
        val det = charuco ?: return null
        val corners = Mat()
        val ids = Mat()
        det.detectBoard(gray, corners, ids)
        try {
            if (ids.empty() || ids.rows() < 6) return null
            val obj = Mat()
            val img = Mat()
            det.board.matchImagePoints(listOf(corners), ids, obj, img)
            val o = MatOfPoint3f(obj).toList()
            val i = MatOfPoint2f(img).toList()
            obj.release(); img.release()
            if (o.size < 6) return null
            return sample(i, o)
        } finally {
            corners.release(); ids.release()
        }
    }

    private fun sample(img: List<Point>, obj: List<Point3>): CalibrationSample {
        val cx = img.sumOf { it.x } / img.size
        val cy = img.sumOf { it.y } / img.size
        val spread = img.maxOf { kotlin.math.hypot(it.x - cx, it.y - cy) }
        return CalibrationSample(img, obj, Point(cx, cy), spread)
    }

    /** 標本から内部パラメータを推定する。 */
    fun calibrate(): CalibrationResult? {
        val size = imageSize ?: return null
        if (samples.size < MIN_SAMPLES) return null
        val objPts = samples.map { s -> MatOfPoint3f(*s.objectPoints.toTypedArray()) as Mat }
        val imgPts = samples.map { s -> MatOfPoint2f(*s.imagePoints.toTypedArray()) as Mat }
        val k = Mat.eye(3, 3, CvType.CV_64F)
        val dist = Mat.zeros(5, 1, CvType.CV_64F)
        val rvecs = mutableListOf<Mat>()
        val tvecs = mutableListOf<Mat>()
        return try {
            val rms = Calib3d.calibrateCamera(objPts, imgPts, Size(size.width.toDouble(), size.height.toDouble()), k, dist, rvecs, tvecs,
                0, TermCriteria(TermCriteria.COUNT + TermCriteria.EPS, 100, 1e-6))
            val kk = DoubleArray(9).also { k.get(0, 0, it) }
            val dd = DoubleArray(5).also { dist.get(0, 0, it) }
            CalibrationResult(CameraIntrinsics(kk[0], kk[4], kk[2], kk[5], kk[1], dd.toList(), size), rms, samples.size)
        } catch (_: Exception) {
            null
        } finally {
            objPts.forEach { it.release() }; imgPts.forEach { it.release() }
            k.release(); dist.release(); rvecs.forEach { it.release() }; tvecs.forEach { it.release() }
        }
    }

    fun toProfile(
        result: CalibrationResult, name: String, deviceModel: String, lensKey: String,
        mode: SensorPixelMode, focusDiopter: Float?, now: Long,
    ) = CalibrationProfile(
        id = UUID.randomUUID().toString(),
        name = name,
        deviceModel = deviceModel,
        lensKey = lensKey,
        sensorPixelMode = mode,
        intrinsics = result.intrinsics,
        source = target.type,
        rmsErrorPx = result.rmsErrorPx,
        sampleCount = result.sampleCount,
        focusDistanceDiopter = focusDiopter,
        createdAtEpochMs = now,
    )

    companion object {
        const val MIN_SAMPLES = 12

        /**
         * 印刷用のボード画像（8bitグレー）。[pxPerMm] は印刷解像度（300dpi なら 300/25.4）。
         * 余白は1マス分。等倍印刷した後、実寸を定規で確認してから使う。
         */
        fun boardImage(target: CalibrationTarget, pxPerMm: Double): Mat {
            val sq = (target.squareSizeMm * pxPerMm).toInt().coerceAtLeast(4)
            return if (target.type == CalibrationSource.CHARUCO) {
                val dict = Objdetect.getPredefinedDictionary(MarkerEngine.dictionaryId(target.dictionary))
                val board = CharucoBoard(Size(target.columns.toDouble(), target.rows.toDouble()),
                    target.squareSizeMm.toFloat(), target.markerSizeMm.toFloat(), dict)
                val out = Mat()
                board.generateImage(Size((target.columns + 2.0) * sq, (target.rows + 2.0) * sq), out, sq, 1)
                out
            } else {
                // 内側コーナー数 columns×rows → マス数 (columns+1)×(rows+1)
                val cols = target.columns + 1
                val rows = target.rows + 1
                val out = Mat((rows + 2) * sq, (cols + 2) * sq, CvType.CV_8UC1, org.opencv.core.Scalar(255.0))
                for (y in 0 until rows) for (x in 0 until cols) {
                    if ((x + y) % 2 == 0) {
                        out.submat((y + 1) * sq, (y + 2) * sq, (x + 1) * sq, (x + 2) * sq).setTo(org.opencv.core.Scalar(0.0))
                    }
                }
                out
            }
        }
    }
}

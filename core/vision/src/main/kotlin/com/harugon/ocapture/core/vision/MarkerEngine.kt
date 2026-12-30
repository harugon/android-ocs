package com.harugon.ocapture.core.vision

import android.graphics.Bitmap
import com.harugon.ocapture.core.model.CameraIntrinsics
import com.harugon.ocapture.core.model.CameraPose
import com.harugon.ocapture.core.model.MarkerBoard
import com.harugon.ocapture.core.model.MarkerDictionary
import com.harugon.ocapture.core.model.PlaneScale
import com.harugon.ocapture.core.model.PoseMath
import com.harugon.ocapture.core.model.Size2
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Dictionary
import org.opencv.objdetect.Objdetect
import kotlin.math.hypot
import kotlin.math.min

/** 検出したマーカー（画像座標、4隅は左上・右上・右下・左下）。 */
data class DetectedMarker(val id: Int, val corners: List<Point>) {
    val sidePx: Double
        get() = (0 until 4).map { i -> val a = corners[i]; val b = corners[(i + 1) % 4]; hypot(a.x - b.x, a.y - b.y) }.average()
}

data class MarkerDetection(
    val markers: List<DetectedMarker>,
    val imageSize: Size2,
    val pose: CameraPose?,
)

/**
 * マーカー検出とカメラ姿勢推定（仕様書6.4節）。ArUco / AprilTag は OpenCV の ArUco モジュールで扱う。
 */
class MarkerEngine(dictionary: MarkerDictionary) {
    private val dict: Dictionary = Objdetect.getPredefinedDictionary(dictionaryId(dictionary))
    private val detector = ArucoDetector(dict, DetectorParameters().apply {
        set_cornerRefinementMethod(Objdetect.CORNER_REFINE_SUBPIX)
    })

    fun detect(gray: Mat): List<DetectedMarker> {
        val corners = mutableListOf<Mat>()
        val ids = Mat()
        detector.detectMarkers(gray, corners, ids)
        val result = mutableListOf<DetectedMarker>()
        for (i in 0 until ids.rows()) {
            val id = ids.get(i, 0)[0].toInt()
            val c = FloatArray(8)
            corners[i].get(0, 0, c)
            result += DetectedMarker(id, (0 until 4).map { Point(c[it * 2].toDouble(), c[it * 2 + 1].toDouble()) })
        }
        corners.forEach { it.release() }
        ids.release()
        return result
    }

    /**
     * 姿勢推定（ALN-021）。[intrinsics] は [gray] と同じ解像度・向き（センサー向き）であること。
     * 結果は表示の向き（[displayRotationDeg]）のカメラ座標系へ変換して返す。
     */
    fun detectWithPose(gray: Mat, board: MarkerBoard, intrinsics: CameraIntrinsics?, displayRotationDeg: Int): MarkerDetection {
        val size = Size2(gray.cols(), gray.rows())
        val markers = detect(gray)
        val pose = if (intrinsics != null) estimatePose(markers, board, intrinsics.scaledTo(size), displayRotationDeg) else null
        return MarkerDetection(markers, size, pose)
    }

    fun estimatePose(markers: List<DetectedMarker>, board: MarkerBoard, k: CameraIntrinsics, displayRotationDeg: Int): CameraPose? {
        val obj = mutableListOf<Point3>()
        val img = mutableListOf<Point>()
        var used = 0
        for (m in markers) {
            val placement = board.markers.firstOrNull { it.id == m.id } ?: continue
            board.cornersOf(placement).forEach { (x, y, z) -> obj += Point3(x, y, z) }
            img += m.corners
            used++
        }
        if (used == 0 || obj.size < 4) return null

        val objMat = MatOfPoint3f(*obj.toTypedArray())
        val imgMat = MatOfPoint2f(*img.toTypedArray())
        val cam = Mat(3, 3, CvType.CV_64F).apply { put(0, 0, *k.matrix().toDoubleArray()) }
        val dist = MatOfDouble(*k.distortion.toDoubleArray())
        val rvecs = mutableListOf<Mat>()
        val tvecs = mutableListOf<Mat>()
        val errs = Mat()
        try {
            val n = Calib3d.solvePnPGeneric(objMat, imgMat, cam, dist, rvecs, tvecs, false, Calib3d.SOLVEPNP_IPPE, Mat(), Mat(), errs)
            if (n <= 0) return null
            val errors = DoubleArray(n) { errs.get(it, 0)?.get(0) ?: Double.MAX_VALUE }
            val best = errors.indices.minBy { errors[it] }
            val ambiguity = if (n >= 2) {
                val sorted = errors.sorted()
                if (sorted[1] > 1e-9) sorted[0] / sorted[1] else 1.0
            } else null

            val rv = DoubleArray(3).also { rvecs[best].get(0, 0, it) }
            val tv = DoubleArray(3).also { tvecs[best].get(0, 0, it) }
            val rSensor = PoseMath.rotationMatrix(com.harugon.ocapture.core.model.Vec3(rv[0], rv[1], rv[2]))
            // 表示の向きのカメラ座標へ：画像を時計回りθ回すことは、カメラ座標をZ軸まわりに回すことに等しい
            val rz = PoseMath.rotationMatrix(com.harugon.ocapture.core.model.Vec3(0.0, 0.0, Math.toRadians(displayRotationDeg.toDouble())))
            val r = PoseMath.mul(rz, rSensor)
            val t = PoseMath.apply(rz, com.harugon.ocapture.core.model.Vec3(tv[0], tv[1], tv[2]))

            val reproj = errors[best]
            val meanSide = markers.filter { m -> board.markers.any { it.id == m.id } }.map { it.sidePx }.average()
            val confidence = confidence(reproj, ambiguity, used, meanSide)
            return CameraPose(r, listOf(t.x, t.y, t.z), reproj, confidence, used, obj.size, ambiguity)
        } catch (_: Exception) {
            return null
        } finally {
            objMat.release(); imgMat.release(); cam.release(); dist.release(); errs.release()
            rvecs.forEach { it.release() }; tvecs.forEach { it.release() }
        }
    }

    /**
     * 推定信頼度。再投影誤差・平面姿勢の曖昧性・マーカー数・見かけの大きさから算出する。
     * 単一マーカーで2解の誤差が近い場合は曖昧性が高いため信頼度を下げる（6.4節）。
     */
    private fun confidence(reproj: Double, ambiguity: Double?, markers: Int, sidePx: Double): Double {
        val errScore = (1.0 - reproj / 4.0).coerceIn(0.0, 1.0)
        val ambScore = when {
            ambiguity == null -> 1.0
            markers >= 2 -> 1.0 - (ambiguity - 0.6).coerceAtLeast(0.0)
            else -> (1.0 - ambiguity).coerceIn(0.0, 1.0) * 1.5
        }.coerceIn(0.0, 1.0)
        val sizeScore = min(1.0, sidePx / 60.0)
        val countScore = min(1.0, 0.6 + 0.2 * markers)
        return (errScore * ambScore * sizeScore * countScore).coerceIn(0.0, 1.0)
    }

    /** マーカーの実寸から対象平面上のスケールを求める（7.4節）。 */
    fun planeScale(markers: List<DetectedMarker>, board: MarkerBoard, size: Size2): PlaneScale? {
        val pairs = markers.mapNotNull { m -> board.markers.firstOrNull { it.id == m.id }?.let { m to it } }
        if (pairs.isEmpty()) return null
        val mmPerPx = pairs.map { (m, p) -> p.sizeMm / m.sidePx }.average()
        return PlaneScale(mmPerPx, "markers:" + pairs.joinToString(",") { it.first.id.toString() }, "marker-board:${board.id}", size)
    }

    /** 印刷用のマーカー画像を生成する。 */
    fun markerImage(id: Int, sidePixels: Int): Bitmap {
        val mat = Mat()
        Objdetect.generateImageMarker(dict, id, sidePixels, mat, 1)
        val withBorder = Mat()
        org.opencv.core.Core.copyMakeBorder(mat, withBorder, sidePixels / 8, sidePixels / 8, sidePixels / 8, sidePixels / 8,
            org.opencv.core.Core.BORDER_CONSTANT, org.opencv.core.Scalar(255.0))
        mat.release()
        return OpenCv.toBitmap(withBorder).also { withBorder.release() }
    }

    companion object {
        fun dictionaryId(d: MarkerDictionary): Int = when (d) {
            MarkerDictionary.ARUCO_4X4_50 -> Objdetect.DICT_4X4_50
            MarkerDictionary.ARUCO_4X4_100 -> Objdetect.DICT_4X4_100
            MarkerDictionary.ARUCO_5X5_100 -> Objdetect.DICT_5X5_100
            MarkerDictionary.ARUCO_6X6_250 -> Objdetect.DICT_6X6_250
            MarkerDictionary.ARUCO_ORIGINAL -> Objdetect.DICT_ARUCO_ORIGINAL
            MarkerDictionary.APRILTAG_16H5 -> Objdetect.DICT_APRILTAG_16h5
            MarkerDictionary.APRILTAG_25H9 -> Objdetect.DICT_APRILTAG_25h9
            MarkerDictionary.APRILTAG_36H10 -> Objdetect.DICT_APRILTAG_36h10
            MarkerDictionary.APRILTAG_36H11 -> Objdetect.DICT_APRILTAG_36h11
        }
    }
}

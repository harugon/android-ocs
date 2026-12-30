package com.harugon.ocapture.core.vision

import com.harugon.ocapture.core.model.FeatureAlgorithm
import com.harugon.ocapture.core.model.FeatureMetrics
import com.harugon.ocapture.core.model.FeatureParams
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.TransformModel
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.DMatch
import org.opencv.core.KeyPoint
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.features2d.AKAZE
import org.opencv.features2d.DescriptorMatcher
import org.opencv.features2d.Feature2D
import org.opencv.features2d.ORB
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** 基準画像の特徴点（解析座標系）。 */
class ReferenceFeatures(
    val algorithm: FeatureAlgorithm,
    val imageSize: Size2,
    val keypoints: List<KeyPoint>,
    val descriptors: Mat,
) {
    val points: List<Point> get() = keypoints.map { it.pt }

    fun release() = descriptors.release()

    /** 特徴点と記述子をバイナリで保存する（ALN-010）。 */
    fun writeTo(file: File) {
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(1)
            out.writeUTF(algorithm.name)
            out.writeInt(imageSize.width)
            out.writeInt(imageSize.height)
            out.writeInt(keypoints.size)
            keypoints.forEach { k ->
                out.writeFloat(k.pt.x.toFloat()); out.writeFloat(k.pt.y.toFloat())
                out.writeFloat(k.size); out.writeFloat(k.angle); out.writeFloat(k.response)
                out.writeInt(k.octave); out.writeInt(k.class_id)
            }
            val rows = descriptors.rows()
            val cols = descriptors.cols()
            val type = descriptors.type()
            out.writeInt(rows); out.writeInt(cols); out.writeInt(type)
            if (rows > 0 && cols > 0) {
                val bytes = ByteArray(rows * cols * descriptors.elemSize1().toInt() * descriptors.channels())
                descriptors.get(0, 0, bytes)
                out.writeInt(bytes.size)
                out.write(bytes)
            } else out.writeInt(0)
        }
    }

    companion object {
        private const val MAGIC = 0x4F434654 // "OCFT"

        fun readFrom(file: File): ReferenceFeatures {
            DataInputStream(file.inputStream().buffered()).use { inp ->
                require(inp.readInt() == MAGIC) { "not a feature file" }
                inp.readInt()
                val algo = FeatureAlgorithm.valueOf(inp.readUTF())
                val size = Size2(inp.readInt(), inp.readInt())
                val n = inp.readInt()
                val kps = List(n) {
                    val x = inp.readFloat(); val y = inp.readFloat()
                    KeyPoint(x, y, inp.readFloat(), inp.readFloat(), inp.readFloat(), inp.readInt(), inp.readInt())
                }
                val rows = inp.readInt(); val cols = inp.readInt(); val type = inp.readInt()
                val len = inp.readInt()
                val desc = if (rows > 0 && cols > 0) Mat(rows, cols, type).also { m ->
                    val bytes = ByteArray(len); inp.readFully(bytes); m.put(0, 0, bytes)
                } else Mat()
                return ReferenceFeatures(algo, size, kps, desc)
            }
        }
    }
}

/**
 * 特徴点マッチング（仕様書6.3節）。ORBを標準とし、AKAZEへ切り替え可能。
 * 変換は「基準画像 → 現在フレーム」で推定する。
 */
class FeatureEngine(private val params: FeatureParams = FeatureParams()) {
    private val detector: Feature2D = when (params.algorithm) {
        FeatureAlgorithm.ORB -> ORB.create(params.maxFeatures)
        FeatureAlgorithm.AKAZE -> AKAZE.create()
    }
    private val matcher: DescriptorMatcher = DescriptorMatcher.create(DescriptorMatcher.BRUTEFORCE_HAMMING)

    /** 基準画像（グレー、解析解像度へ揃えたもの）から特徴点を登録する。 */
    fun register(gray: Mat, roi: NormalizedRect?, exclusions: List<NormalizedRect>): ReferenceFeatures {
        val size = Size2(gray.cols(), gray.rows())
        val mask = OpenCv.maskOf(size, roi, exclusions) ?: Mat()
        val kps = MatOfKeyPoint()
        val desc = Mat()
        detector.detectAndCompute(gray, mask, kps, desc)
        mask.release()
        val list = kps.toList()
        kps.release()
        return ReferenceFeatures(params.algorithm, size, limit(list, desc), desc)
    }

    private fun limit(kps: List<KeyPoint>, desc: Mat): List<KeyPoint> = kps // ORB は maxFeatures で上限済み

    /**
     * 現在フレーム（基準と同じ解像度・向き）と照合する。
     * 十分な対応点が得られない場合は null（位置合わせ成功と判定しない：ALN-012）。
     */
    fun match(reference: ReferenceFeatures, gray: Mat): FeatureMetrics? {
        if (reference.descriptors.empty() || reference.keypoints.size < 8) return null
        val size = Size2(gray.cols(), gray.rows())
        val kps = MatOfKeyPoint()
        val desc = Mat()
        detector.detectAndCompute(gray, Mat(), kps, desc)
        val curKps = kps.toList()
        kps.release()
        try {
            if (desc.empty() || curKps.size < 8) return emptyMetrics(size, curKps.size)
            val good = goodMatches(reference.descriptors, desc)
            if (good.size < 6) return emptyMetrics(size, good.size)

            val src = MatOfPoint2f(*good.map { reference.keypoints[it.queryIdx].pt }.toTypedArray())
            val dst = MatOfPoint2f(*good.map { curKps[it.trainIdx].pt }.toTypedArray())
            val inlierMask = Mat()
            val model = when (params.transformModel) {
                TransformModel.SIMILARITY -> Calib3d.estimateAffinePartial2D(src, dst, inlierMask, Calib3d.RANSAC, params.ransacThresholdPx)
                TransformModel.AFFINE -> Calib3d.estimateAffine2D(src, dst, inlierMask, Calib3d.RANSAC, params.ransacThresholdPx)
                TransformModel.HOMOGRAPHY -> Calib3d.findHomography(src, dst, Calib3d.RANSAC, params.ransacThresholdPx, inlierMask)
            }
            if (model.empty()) {
                src.release(); dst.release(); inlierMask.release()
                return emptyMetrics(size, good.size)
            }
            val h = toHomography(model)
            model.release()
            val maskBytes = ByteArray(inlierMask.rows() * inlierMask.cols()).also { if (it.isNotEmpty()) inlierMask.get(0, 0, it) }
            inlierMask.release()
            val srcPts = src.toArray()
            val dstPts = dst.toArray()
            src.release(); dst.release()
            val inlierIdx = maskBytes.indices.filter { maskBytes[it].toInt() != 0 }
            val inliers = inlierIdx.size

            // 再投影誤差（インライアの平均距離）
            var errSum = 0.0
            inlierIdx.forEach { i ->
                val p = apply(h, srcPts[i])
                errSum += hypot(p.x - dstPts[i].x, p.y - dstPts[i].y)
            }
            val reproj = if (inliers > 0) errSum / inliers else Double.MAX_VALUE

            // 画面中心の移動量・回転・倍率
            val cx = size.width / 2.0
            val cy = size.height / 2.0
            val center = apply(h, Point(cx, cy))
            val right = apply(h, Point(cx + 100.0, cy))
            val rotation = Math.toDegrees(atan2(right.y - center.y, right.x - center.x))
            val scale = when (params.transformModel) {
                TransformModel.SIMILARITY -> hypot(h[0], h[3])
                else -> sqrt(kotlin.math.abs(h[0] * h[4] - h[1] * h[3]))
            }

            // 特徴点の空間的分布（4x4グリッドの被覆率）
            val cells = HashSet<Int>()
            inlierIdx.forEach { i ->
                val gx = (dstPts[i].x / size.width * 4).toInt().coerceIn(0, 3)
                val gy = (dstPts[i].y / size.height * 4).toInt().coerceIn(0, 3)
                cells += gy * 4 + gx
            }
            val coverage = cells.size / 16.0
            val ratio = inliers.toDouble() / good.size
            val confidence = (ratio * min(1.0, inliers / 40.0) * (0.5 + 0.5 * coverage) * if (reproj <= 3.0) 1.0 else 3.0 / reproj).coerceIn(0.0, 1.0)

            return FeatureMetrics(
                dxPx = center.x - cx,
                dyPx = center.y - cy,
                rotationDeg = rotation,
                scale = scale,
                inliers = inliers,
                matches = good.size,
                inlierRatio = ratio,
                reprojectionErrorPx = reproj,
                coverage = coverage,
                confidence = confidence,
                analysisSize = size,
                model = params.transformModel,
                transform = h.toList(),
            )
        } finally {
            desc.release()
        }
    }

    /** Ratio Test と Cross Check による対応点の選別（ALN-011）。 */
    private fun goodMatches(refDesc: Mat, curDesc: Mat): List<DMatch> {
        val knn = mutableListOf<MatOfDMatch>()
        matcher.knnMatch(refDesc, curDesc, knn, 2)
        val forward = knn.mapNotNull { m ->
            val arr = m.toArray()
            m.release()
            if (arr.size >= 2 && arr[0].distance < params.ratioTest * arr[1].distance) arr[0]
            else if (arr.size == 1) arr[0] else null
        }
        if (!params.crossCheck) return forward
        val reverse = MatOfDMatch()
        matcher.match(curDesc, refDesc, reverse)
        val back = reverse.toArray().associate { it.queryIdx to it.trainIdx }
        reverse.release()
        return forward.filter { back[it.trainIdx] == it.queryIdx }
    }

    private fun emptyMetrics(size: Size2, matches: Int) = FeatureMetrics(
        0.0, 0.0, 0.0, 1.0, 0, matches, 0.0, Double.MAX_VALUE, 0.0, 0.0, size, params.transformModel,
    )

    private fun toHomography(m: Mat): DoubleArray {
        val h = DoubleArray(9)
        if (m.rows() == 2) {
            val a = DoubleArray(6)
            m.convertTo(m, CvType.CV_64F)
            m.get(0, 0, a)
            h[0] = a[0]; h[1] = a[1]; h[2] = a[2]; h[3] = a[3]; h[4] = a[4]; h[5] = a[5]; h[8] = 1.0
        } else {
            m.convertTo(m, CvType.CV_64F)
            m.get(0, 0, h)
        }
        return h
    }

    private fun apply(h: DoubleArray, p: Point): Point {
        val w = h[6] * p.x + h[7] * p.y + h[8]
        val ww = if (kotlin.math.abs(w) < 1e-12) 1e-12 else w
        return Point((h[0] * p.x + h[1] * p.y + h[2]) / ww, (h[3] * p.x + h[4] * p.y + h[5]) / ww)
    }

    fun release() {
        // Feature2D / DescriptorMatcher はGCでネイティブ解放される
    }
}

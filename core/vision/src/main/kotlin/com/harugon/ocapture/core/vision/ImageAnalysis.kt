package com.harugon.ocapture.core.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.harugon.ocapture.core.camera.LumaFrame
import com.harugon.ocapture.core.model.Anchor
import com.harugon.ocapture.core.model.AnchorObservation
import com.harugon.ocapture.core.model.ImageStats
import com.harugon.ocapture.core.model.NormalizedPoint
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.WbGains
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot
import kotlin.math.sqrt

/** 画像統計と撮影補助表示（仕様書9章）。 */
object ImageAnalysis {

    /** グレー画像から統計を算出する。 */
    fun stats(gray: Mat, highlight: Int = 250, shadow: Int = 5): ImageStats {
        val total = (gray.rows() * gray.cols()).coerceAtLeast(1)
        val hist = IntArray(256)
        val bytes = ByteArray(total)
        gray.get(0, 0, bytes)
        var sum = 0L
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            hist[v]++
            sum += v
        }
        val hi = (highlight..255).sumOf { hist[it] }
        val lo = (0..shadow).sumOf { hist[it] }

        val lap = Mat()
        Imgproc.Laplacian(gray, lap, CvType.CV_64F)
        val mean = MatOfDouble()
        val std = MatOfDouble()
        Core.meanStdDev(lap, mean, std)
        val sharpness = std.toArray().firstOrNull()?.let { it * it } ?: 0.0
        lap.release(); mean.release(); std.release()

        // 鏡面反射：飽和画素のうちオープニング後も残る塊
        val sat = Mat()
        Imgproc.threshold(gray, sat, 252.0, 255.0, Imgproc.THRESH_BINARY)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        Imgproc.morphologyEx(sat, sat, Imgproc.MORPH_OPEN, kernel)
        val specular = Core.countNonZero(sat)
        sat.release(); kernel.release()

        return ImageStats(
            width = gray.cols(), height = gray.rows(),
            meanLuminance = sum.toDouble() / total / 255.0,
            highlightClipPercent = hi * 100.0 / total,
            shadowClipPercent = lo * 100.0 / total,
            sharpness = sharpness,
            specularPercent = specular * 100.0 / total,
            lumaHistogram = compress(hist, 64),
        )
    }

    /** ROI内の鮮鋭度（ピント確認用）。 */
    fun sharpness(gray: Mat, roi: NormalizedRect? = null): Double {
        val sub = roi?.let { gray.submat(rectOf(it, gray)) } ?: gray
        val lap = Mat()
        Imgproc.Laplacian(sub, lap, CvType.CV_64F)
        val mean = MatOfDouble(); val std = MatOfDouble()
        Core.meanStdDev(lap, mean, std)
        val s = std.toArray().firstOrNull()?.let { it * it } ?: 0.0
        lap.release(); mean.release(); std.release()
        if (sub !== gray) sub.release()
        return s
    }

    /** RGBヒストグラム（各64ビン）。解析フレームから間引いて算出する。 */
    fun rgbHistogram(frame: LumaFrame, step: Int = 4): Triple<IntArray, IntArray, IntArray> {
        val r = IntArray(64); val g = IntArray(64); val b = IntArray(64)
        val w = frame.width; val h = frame.height; val cw = w / 2
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val yy = (frame.y[y * w + x].toInt() and 0xFF).toDouble()
                val ci = (y / 2) * cw + (x / 2)
                val u = (frame.u[ci].toInt() and 0xFF) - 128.0
                val v = (frame.v[ci].toInt() and 0xFF) - 128.0
                val rr = (yy + 1.402 * v).toInt().coerceIn(0, 255)
                val gg = (yy - 0.344136 * u - 0.714136 * v).toInt().coerceIn(0, 255)
                val bb = (yy + 1.772 * u).toInt().coerceIn(0, 255)
                r[rr shr 2]++; g[gg shr 2]++; b[bb shr 2]++
                x += step
            }
            y += step
        }
        return Triple(r, g, b)
    }

    fun lumaHistogram(frame: LumaFrame, step: Int = 2): IntArray {
        val hist = IntArray(64)
        val w = frame.width
        var y = 0
        while (y < frame.height) {
            var x = 0
            while (x < w) {
                hist[(frame.y[y * w + x].toInt() and 0xFF) shr 2]++
                x += step
            }
            y += step
        }
        return hist
    }

    /**
     * グレーカードによるWB基準（9.3節）。ROI内の平均RGBから、R・Bを緑に合わせるゲイン補正を求める。
     * 戻り値は現在のゲインに掛け合わせた新しいゲイン。
     */
    fun grayCardGains(frame: LumaFrame, roi: NormalizedRect, current: WbGains): WbGains? {
        val w = frame.width; val h = frame.height; val cw = w / 2
        val r0 = roi.normalized()
        val x0 = (r0.left * w).toInt(); val x1 = (r0.right * w).toInt()
        val y0 = (r0.top * h).toInt(); val y1 = (r0.bottom * h).toInt()
        var sr = 0.0; var sg = 0.0; var sb = 0.0; var n = 0
        for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) {
            val yy = (frame.y[y * w + x].toInt() and 0xFF).toDouble()
            if (yy < 20 || yy > 235) continue // 黒つぶれ・白飛びを除外
            val ci = (y / 2) * cw + (x / 2)
            val u = (frame.u[ci].toInt() and 0xFF) - 128.0
            val v = (frame.v[ci].toInt() and 0xFF) - 128.0
            sr += yy + 1.402 * v; sg += yy - 0.344136 * u - 0.714136 * v; sb += yy + 1.772 * u; n++
        }
        if (n < 50 || sr <= 0 || sb <= 0) return null
        // 表示画像はガンマ後の値なので、線形へ近似換算してから比を取る
        fun lin(v: Double) = Math.pow((v / n / 255.0).coerceIn(1e-4, 1.0), 2.2)
        val kr = lin(sg) / lin(sr)
        val kb = lin(sg) / lin(sb)
        return WbGains((current.r * kr).toFloat(), current.gEven, current.gOdd, (current.b * kb).toFloat())
    }

    /** ゼブラ表示：しきい値以上の画素に斜線パターン（ARGB、表示の向き）。 */
    fun zebra(gray: Mat, threshold: Float, phase: Int): Bitmap {
        val w = gray.cols(); val h = gray.rows()
        val bytes = ByteArray(w * h)
        gray.get(0, 0, bytes)
        val t = (threshold * 255).toInt()
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if ((bytes[i].toInt() and 0xFF) >= t && ((x + y + phase) / 4) % 2 == 0) px[i] = ZEBRA
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** フォーカスピーキング：エッジ強度の高い画素を着色（ARGB、表示の向き）。 */
    fun focusPeaking(gray: Mat, sensitivity: Double = 0.25, color: Int = PEAKING): Bitmap {
        val blur = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(3.0, 3.0), 0.0)
        val lap = Mat()
        Imgproc.Laplacian(blur, lap, CvType.CV_16S, 3)
        val abs = Mat()
        Core.convertScaleAbs(lap, abs)
        val mm = Core.minMaxLoc(abs)
        val thr = (mm.maxVal * (1.0 - sensitivity)).coerceAtLeast(20.0)
        val mask = Mat()
        Imgproc.threshold(abs, mask, thr, 255.0, Imgproc.THRESH_BINARY)
        val w = mask.cols(); val h = mask.rows()
        val bytes = ByteArray(w * h)
        mask.get(0, 0, bytes)
        val px = IntArray(w * h) { if (bytes[it].toInt() != 0) color else 0 }
        blur.release(); lap.release(); abs.release(); mask.release()
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** 基準画像の表示スタイル（ALN-001）。 */
    fun edges(gray: Mat): Mat {
        val out = Mat()
        Imgproc.Canny(gray, out, 50.0, 150.0)
        return out
    }

    fun edgesBitmap(gray: Mat, color: Int = Color.CYAN): Bitmap {
        val e = edges(gray)
        val w = e.cols(); val h = e.rows()
        val bytes = ByteArray(w * h)
        e.get(0, 0, bytes)
        e.release()
        val px = IntArray(w * h) { if (bytes[it].toInt() != 0) color else 0 }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** 差分表示：基準と現在のグレー画像の絶対差（同サイズ・同じ向き）。 */
    fun difference(reference: Mat, current: Mat): Bitmap {
        val ref = if (reference.size() != current.size()) Mat().also { Imgproc.resize(reference, it, current.size()) } else reference
        val diff = Mat()
        Core.absdiff(ref, current, diff)
        val color = Mat()
        Imgproc.applyColorMap(diff, color, Imgproc.COLORMAP_INFERNO)
        val rgba = Mat()
        Imgproc.cvtColor(color, rgba, Imgproc.COLOR_BGR2RGBA)
        val bmp = OpenCv.toBitmap(rgba)
        if (ref !== reference) ref.release()
        diff.release(); color.release(); rgba.release()
        return bmp
    }

    private fun compress(hist: IntArray, bins: Int): List<Int> {
        val per = hist.size / bins
        return (0 until bins).map { b -> (0 until per).sumOf { hist[b * per + it] } }
    }

    fun rectOf(r: NormalizedRect, m: Mat): Rect {
        val n = r.normalized()
        val x = (n.left * m.cols()).toInt().coerceIn(0, m.cols() - 1)
        val y = (n.top * m.rows()).toInt().coerceIn(0, m.rows() - 1)
        val w = ((n.right - n.left) * m.cols()).toInt().coerceIn(1, m.cols() - x)
        val h = ((n.bottom - n.top) * m.rows()).toInt().coerceIn(1, m.rows() - y)
        return Rect(x, y, w, h)
    }

    private const val ZEBRA = 0xB0FF00FF.toInt()
    const val PEAKING = 0xFFFF3B30.toInt()
}

/**
 * アンカー追跡（ALN-032）。テンプレートマッチングで基準画像上の点を現在フレームから探す。
 * 初期実装の手動指定に加え、自動追跡の基盤として用いる。
 */
class AnchorTracker(private val reference: Mat) {
    private val patchFraction = 0.06
    private val searchFraction = 0.2

    fun observe(anchors: List<Anchor>, current: Mat): List<AnchorObservation> = anchors.mapNotNull { a ->
        if (!a.isComplete) return@mapNotNull null
        val pts = a.points.take(a.requiredPointCount)
        val observed = pts.map { track(it, current) ?: return@mapNotNull AnchorObservation(a.id, emptyList(), 1.0, 0.0) }
        val errors = pts.zip(observed).map { (ref, obs) -> hypot((obs.first.x - ref.x).toDouble(), (obs.first.y - ref.y).toDouble()) / sqrt(2.0) }
        AnchorObservation(a.id, observed.map { it.first }, errors.max(), observed.minOf { it.second })
    }

    private fun track(p: NormalizedPoint, current: Mat): Pair<NormalizedPoint, Double>? {
        val w = reference.cols(); val h = reference.rows()
        val side = (minOf(w, h) * patchFraction).toInt().coerceAtLeast(12)
        val cx = (p.x * w).toInt(); val cy = (p.y * h).toInt()
        val tpl = Rect(cx - side / 2, cy - side / 2, side, side)
        if (tpl.x < 0 || tpl.y < 0 || tpl.x + tpl.width > w || tpl.y + tpl.height > h) return null
        val sx = (current.cols().toDouble() / w)
        val sy = (current.rows().toDouble() / h)
        val search = (minOf(current.cols(), current.rows()) * searchFraction).toInt()
        val ccx = (cx * sx).toInt(); val ccy = (cy * sy).toInt()
        val sr = Rect(
            (ccx - search).coerceAtLeast(0), (ccy - search).coerceAtLeast(0), 0, 0,
        ).also {
            it.width = (minOf(current.cols(), ccx + search) - it.x)
            it.height = (minOf(current.rows(), ccy + search) - it.y)
        }
        if (sr.width <= side || sr.height <= side) return null
        val patch = reference.submat(tpl)
        val region = current.submat(sr)
        val res = Mat()
        Imgproc.matchTemplate(region, patch, res, Imgproc.TM_CCOEFF_NORMED)
        val mm = Core.minMaxLoc(res)
        res.release(); patch.release(); region.release()
        val loc = Point(sr.x + mm.maxLoc.x + side / 2.0, sr.y + mm.maxLoc.y + side / 2.0)
        return NormalizedPoint((loc.x / current.cols()).toFloat(), (loc.y / current.rows()).toFloat()) to mm.maxVal.coerceIn(0.0, 1.0)
    }

    fun release() = reference.release()
}


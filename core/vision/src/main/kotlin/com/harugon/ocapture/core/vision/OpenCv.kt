package com.harugon.ocapture.core.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.harugon.ocapture.core.camera.LumaFrame
import com.harugon.ocapture.core.model.NormalizedRect
import com.harugon.ocapture.core.model.Size2
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File

/** OpenCV の初期化と Mat 変換。 */
object OpenCv {
    @Volatile private var initialized = false

    @Synchronized
    fun ensureInitialized(): Boolean {
        if (initialized) return true
        initialized = runCatching { OpenCVLoader.initLocal() }.onFailure { Log.e("OpenCv", "init failed", it) }.getOrDefault(false)
        return initialized
    }

    /** Y平面を共有せずにコピーした8bitグレー Mat。 */
    fun grayOf(frame: LumaFrame): Mat = Mat(frame.height, frame.width, CvType.CV_8UC1).also { it.put(0, 0, frame.y) }

    /** YUV（I420相当）→ RGB Mat。 */
    fun rgbOf(frame: LumaFrame): Mat {
        val w = frame.width
        val h = frame.height
        val i420 = Mat(h + h / 2, w, CvType.CV_8UC1)
        i420.put(0, 0, frame.y)
        val uv = ByteArray(frame.u.size + frame.v.size)
        System.arraycopy(frame.u, 0, uv, 0, frame.u.size)
        System.arraycopy(frame.v, 0, uv, frame.u.size, frame.v.size)
        i420.put(h, 0, uv)
        val rgb = Mat()
        Imgproc.cvtColor(i420, rgb, Imgproc.COLOR_YUV2RGB_I420)
        i420.release()
        return rgb
    }

    fun grayOf(bitmap: Bitmap): Mat {
        val rgba = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        return gray
    }

    fun toBitmap(mat: Mat): Bitmap {
        val bmp = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(mat, bmp)
        return bmp
    }

    /** ファイルを長辺 [maxLongEdge] 以下で読み込む（解析用。原本は変更しない）。 */
    fun decodeSampled(file: File, maxLongEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxLongEdge) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val long = maxOf(bmp.width, bmp.height)
        if (long <= maxLongEdge) return bmp
        val s = maxLongEdge.toFloat() / long
        return Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true).also { if (it !== bmp) bmp.recycle() }
    }

    /** グレー画像を目標サイズへ（アスペクトが異なる場合は中央を合わせて拡縮）。 */
    fun resizeTo(src: Mat, size: Size2): Mat {
        val out = Mat()
        Imgproc.resize(src, out, Size(size.width.toDouble(), size.height.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        return out
    }

    /** ROI と除外領域から検出マスクを作る（255=対象）。 */
    fun maskOf(size: Size2, roi: NormalizedRect?, exclusions: List<NormalizedRect>): Mat? {
        if (roi == null && exclusions.isEmpty()) return null
        val mask = Mat(size.height, size.width, CvType.CV_8UC1, Scalar(if (roi == null) 255.0 else 0.0))
        fun rect(r: NormalizedRect, value: Double) {
            val n = r.normalized()
            Imgproc.rectangle(mask,
                Point(n.left * size.width.toDouble(), n.top * size.height.toDouble()),
                Point(n.right * size.width.toDouble(), n.bottom * size.height.toDouble()),
                Scalar(value), -1)
        }
        roi?.let { rect(it, 255.0) }
        exclusions.forEach { rect(it, 0.0) }
        return mask
    }
}

/** バッファ（センサー向き）の画像を表示の向きへ回転する。 */
fun Mat.oriented(rotationDeg: Int): Mat {
    val r = ((rotationDeg % 360) + 360) % 360
    if (r == 0) return this
    val out = Mat()
    org.opencv.core.Core.rotate(this, out, when (r) {
        90 -> org.opencv.core.Core.ROTATE_90_CLOCKWISE
        180 -> org.opencv.core.Core.ROTATE_180
        else -> org.opencv.core.Core.ROTATE_90_COUNTERCLOCKWISE
    })
    return out
}

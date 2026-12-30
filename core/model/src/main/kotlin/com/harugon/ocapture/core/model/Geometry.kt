package com.harugon.ocapture.core.model

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 2Dの点。 */
data class PointD(val x: Double, val y: Double)

/**
 * 2Dアフィン変換（3x3同次行列の上2行）。
 * [a b c; d e f; 0 0 1] で p' = (a x + b y + c, d x + e y + f)。
 */
data class Affine2D(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double) {
    fun map(p: PointD) = PointD(a * p.x + b * p.y + c, d * p.x + e * p.y + f)

    /** this ∘ other（other を先に適用）。 */
    operator fun times(o: Affine2D) = Affine2D(
        a * o.a + b * o.d, a * o.b + b * o.e, a * o.c + b * o.f + c,
        d * o.a + e * o.d, d * o.b + e * o.e, d * o.c + e * o.f + f,
    )

    fun inverse(): Affine2D {
        val det = a * e - b * d
        require(kotlin.math.abs(det) > 1e-12) { "singular transform" }
        val ia = e / det
        val ib = -b / det
        val id = -d / det
        val ie = a / det
        return Affine2D(ia, ib, -(ia * c + ib * f), id, ie, -(id * c + ie * f))
    }

    companion object {
        val IDENTITY = Affine2D(1.0, 0.0, 0.0, 0.0, 1.0, 0.0)
        fun translate(tx: Double, ty: Double) = Affine2D(1.0, 0.0, tx, 0.0, 1.0, ty)
        fun scale(sx: Double, sy: Double) = Affine2D(sx, 0.0, 0.0, 0.0, sy, 0.0)
        fun rotateDeg(deg: Double): Affine2D {
            val r = Math.toRadians(deg)
            return Affine2D(cos(r), -sin(r), 0.0, sin(r), cos(r), 0.0)
        }
    }
}

/**
 * 座標系の変換（仕様書5.4節）。
 *
 * - センサー座標：アクティブ配列（センサーの向き、回転前）
 * - バッファ座標：解析/JPEG/RAW画像（センサーの向きのまま、[bufferSize]）
 * - 表示座標：端末の向きに合わせて [rotationDeg] 回転したバッファを、ビューに fit/fill 配置した座標
 * - 正規化座標：表示の向きにおける 0〜1
 *
 * [rotationDeg] は「バッファを時計回りに何度回すと表示の向きになるか」（0/90/180/270）。
 */
class CoordinateMapper(
    val bufferSize: Size2,
    val rotationDeg: Int,
    val viewWidth: Double,
    val viewHeight: Double,
    val fill: Boolean = false,
    /** バッファがセンサーのどの領域から作られたか（センサー座標）。null はアクティブ配列全体。 */
    val sensorCrop: RectI? = null,
    val activeArray: RectI? = null,
) {
    init {
        require(rotationDeg % 90 == 0)
    }

    private val rot = ((rotationDeg % 360) + 360) % 360

    /** 回転後（表示の向き）のバッファサイズ。 */
    val orientedSize: Size2 = if (rot == 90 || rot == 270) Size2(bufferSize.height, bufferSize.width) else bufferSize

    /** バッファ座標 → 表示の向きのバッファ座標。 */
    val bufferToOriented: Affine2D = when (rot) {
        0 -> Affine2D.IDENTITY
        90 -> Affine2D(0.0, -1.0, bufferSize.height.toDouble(), 1.0, 0.0, 0.0)
        180 -> Affine2D(-1.0, 0.0, bufferSize.width.toDouble(), 0.0, -1.0, bufferSize.height.toDouble())
        else -> Affine2D(0.0, 1.0, 0.0, -1.0, 0.0, bufferSize.width.toDouble())
    }

    /** 表示の向きのバッファ → ビュー座標（fit または fill、中央寄せ）。 */
    val orientedToView: Affine2D = run {
        val sx = viewWidth / orientedSize.width
        val sy = viewHeight / orientedSize.height
        val s = if (fill) maxOf(sx, sy) else minOf(sx, sy)
        val tx = (viewWidth - orientedSize.width * s) / 2.0
        val ty = (viewHeight - orientedSize.height * s) / 2.0
        Affine2D(s, 0.0, tx, 0.0, s, ty)
    }

    val bufferToView: Affine2D = orientedToView * bufferToOriented
    val viewToBuffer: Affine2D by lazy { bufferToView.inverse() }

    /** ビュー内でプレビューが表示される矩形（fit 時は余白を除く）。 */
    val contentRectInView: Pair<PointD, PointD>
        get() {
            val p0 = orientedToView.map(PointD(0.0, 0.0))
            val p1 = orientedToView.map(PointD(orientedSize.width.toDouble(), orientedSize.height.toDouble()))
            return p0 to p1
        }

    fun bufferToView(p: PointD) = bufferToView.map(p)
    fun viewToBuffer(p: PointD) = viewToBuffer.map(p)

    /** 表示の向きの正規化座標 → バッファ座標。 */
    fun normalizedToBuffer(p: NormalizedPoint): PointD =
        bufferToOriented.inverse().map(PointD(p.x.toDouble() * orientedSize.width, p.y.toDouble() * orientedSize.height))

    fun bufferToNormalized(p: PointD): NormalizedPoint {
        val o = bufferToOriented.map(p)
        return NormalizedPoint((o.x / orientedSize.width).toFloat(), (o.y / orientedSize.height).toFloat())
    }

    fun normalizedToView(p: NormalizedPoint): PointD =
        orientedToView.map(PointD(p.x.toDouble() * orientedSize.width, p.y.toDouble() * orientedSize.height))

    fun viewToNormalized(p: PointD): NormalizedPoint {
        val o = orientedToView.inverse().map(p)
        return NormalizedPoint((o.x / orientedSize.width).toFloat(), (o.y / orientedSize.height).toFloat())
    }

    /** バッファ座標 → センサー（アクティブ配列）座標。 */
    fun bufferToSensor(p: PointD): PointD {
        val crop = sensorCrop ?: activeArray ?: return p
        return PointD(
            crop.left + p.x * crop.width / bufferSize.width,
            crop.top + p.y * crop.height / bufferSize.height,
        )
    }

    /** タッチ位置（ビュー座標）→ センサー座標の矩形（AF/AE領域）。 */
    fun viewToSensorRegion(p: PointD, sizeFraction: Double = 0.1): RectI? {
        val array = activeArray ?: return null
        val b = viewToBuffer(p)
        if (b.x < 0 || b.y < 0 || b.x > bufferSize.width || b.y > bufferSize.height) return null
        val s = bufferToSensor(b)
        val half = (minOf(array.width, array.height) * sizeFraction / 2.0)
        val l = (s.x - half).roundToInt().coerceIn(array.left, array.right - 1)
        val t = (s.y - half).roundToInt().coerceIn(array.top, array.bottom - 1)
        val r = (s.x + half).roundToInt().coerceIn(l + 1, array.right)
        val bt = (s.y + half).roundToInt().coerceIn(t + 1, array.bottom)
        return RectI(l, t, r, bt)
    }

    companion object {
        /**
         * センサーの向きと端末の回転からバッファの表示回転を求める（背面カメラ）。
         * @param sensorOrientation SENSOR_ORIENTATION（0/90/180/270）
         * @param deviceRotationDeg 端末の自然な向きからの回転（Surface.ROTATION_* を度に換算）
         */
        fun displayRotation(sensorOrientation: Int, deviceRotationDeg: Int, frontFacing: Boolean = false): Int =
            if (frontFacing) (sensorOrientation + deviceRotationDeg) % 360
            else ((sensorOrientation - deviceRotationDeg) % 360 + 360) % 360

        /** JPEG_ORIENTATION に設定する値。 */
        fun jpegOrientation(sensorOrientation: Int, deviceOrientationDeg: Int, frontFacing: Boolean = false): Int {
            val o = (deviceOrientationDeg + 45) / 90 * 90
            return if (frontFacing) (sensorOrientation - o + 360) % 360 else (sensorOrientation + o) % 360
        }
    }
}

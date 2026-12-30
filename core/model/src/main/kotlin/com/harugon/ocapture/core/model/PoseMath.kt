package com.harugon.ocapture.core.model

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sin

/** 3x3行列（行優先 List<Double>）と姿勢計算。OpenCVに依存しない純粋な実装。 */
object PoseMath {
    fun mul(a: List<Double>, b: List<Double>): List<Double> = List(9) { i ->
        val r = i / 3
        val c = i % 3
        a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c]
    }

    fun transpose(a: List<Double>): List<Double> = listOf(a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8])

    fun apply(a: List<Double>, v: Vec3): Vec3 = Vec3(
        a[0] * v.x + a[1] * v.y + a[2] * v.z,
        a[3] * v.x + a[4] * v.y + a[5] * v.z,
        a[6] * v.x + a[7] * v.y + a[8] * v.z,
    )

    /** C = -Rᵀ t */
    fun cameraCenter(rotation: List<Double>, translation: List<Double>): Vec3 =
        apply(transpose(rotation), Vec3(translation[0], translation[1], translation[2])) * -1.0

    /** 回転行列 → 回転ベクトル（ラジアン、Rodrigues の逆変換）。 */
    fun rotationVector(r: List<Double>): Vec3 {
        val trace = r[0] + r[4] + r[8]
        val cosTheta = ((trace - 1.0) / 2.0).coerceIn(-1.0, 1.0)
        val theta = acos(cosTheta)
        if (theta < 1e-9) return Vec3(0.0, 0.0, 0.0)
        val s = sin(theta)
        if (abs(s) < 1e-6) {
            // θ≈π：対角成分から軸を求める
            val x = kotlin.math.sqrt(((r[0] + 1.0) / 2.0).coerceAtLeast(0.0))
            val y = kotlin.math.sqrt(((r[4] + 1.0) / 2.0).coerceAtLeast(0.0)).let { if (r[1] < 0) -it else it }
            val z = kotlin.math.sqrt(((r[8] + 1.0) / 2.0).coerceAtLeast(0.0)).let { if (r[2] < 0) -it else it }
            return Vec3(x, y, z) * theta
        }
        val k = theta / (2.0 * s)
        return Vec3((r[7] - r[5]) * k, (r[2] - r[6]) * k, (r[3] - r[1]) * k)
    }

    /** 回転ベクトル → 回転行列。 */
    fun rotationMatrix(v: Vec3): List<Double> {
        val theta = v.norm()
        if (theta < 1e-12) return identity()
        val kx = v.x / theta
        val ky = v.y / theta
        val kz = v.z / theta
        val c = kotlin.math.cos(theta)
        val s = sin(theta)
        val t = 1 - c
        return listOf(
            t * kx * kx + c, t * kx * ky - s * kz, t * kx * kz + s * ky,
            t * kx * ky + s * kz, t * ky * ky + c, t * ky * kz - s * kx,
            t * kx * kz - s * ky, t * ky * kz + s * kx, t * kz * kz + c,
        )
    }

    fun identity(): List<Double> = listOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)

    /** 表示用：R（ワールド→カメラ）を X-Y-Z 順のオイラー角（度）に分解する。 */
    fun eulerXYZDeg(r: List<Double>): Vec3 {
        val pitch = atan2(r[7], r[8])
        val yaw = asin((-r[6]).coerceIn(-1.0, 1.0))
        val roll = atan2(r[3], r[0])
        return Vec3(Math.toDegrees(pitch), Math.toDegrees(yaw), Math.toDegrees(roll))
    }

    /**
     * 現在姿勢から基準姿勢へ移動するための差分を、現在のカメラ座標系で求める。
     *
     * - 並進：d = R_cur (C_target − C_cur)
     * - 回転：カメラ局所回転 Δ = R_cur · R_targetᵀ の回転ベクトル ω
     *   ω.x>0 上を向く、ω.y>0 右を向く、ω.z>0 時計回り（OpenCVカメラ座標で Y 下、Z 前方）。
     */
    fun delta(target: CameraPose, current: CameraPose): PoseDelta {
        val d = apply(current.rotation, target.position - current.position)
        val local = mul(current.rotation, transpose(target.rotation))
        val omega = rotationVector(local)
        return PoseDelta(
            rightMm = d.x,
            downMm = d.y,
            forwardMm = d.z,
            tiltUpDeg = Math.toDegrees(omega.x),
            panRightDeg = Math.toDegrees(omega.y),
            rollClockwiseDeg = Math.toDegrees(omega.z),
        )
    }
}

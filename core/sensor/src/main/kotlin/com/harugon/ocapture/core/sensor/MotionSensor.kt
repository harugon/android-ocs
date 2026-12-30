package com.harugon.ocapture.core.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.harugon.ocapture.core.model.Vec3
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * 端末の姿勢と静止状態（仕様書7.3節）。水平器・傾き検出・静止判定・姿勢推定の補助に使う。
 * IMU単独の積分による絶対位置推定は行わない。
 */
data class MotionState(
    /** 端末を縦に構えたときの前後の傾き（度）。0で画面が鉛直。 */
    val pitchDeg: Double,
    /** 左右の傾き（度）。0で水平。 */
    val rollDeg: Double,
    /** 画面が上（真上撮影）を向いているときの傾き量（度）。0で画面が水平（俯瞰撮影で真下向き）。 */
    val flatTiltDeg: Double,
    val angularSpeedRadPerSec: Double,
    val stillSinceMs: Long?,
    val attitudeDeg: Vec3?,
    val timestampMs: Long,
) {
    fun stillForMs(now: Long = SystemClock.elapsedRealtime()): Long = stillSinceMs?.let { now - it } ?: 0L
    val isFlat: Boolean get() = flatTiltDeg < 45.0
}

class MotionSensor(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val gravitySensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val rotation = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val _state = MutableStateFlow<MotionState?>(null)
    val state: StateFlow<MotionState?> = _state.asStateFlow()

    private val gravity = FloatArray(3)
    private var hasGravity = false
    private var angular = 0.0
    private var stillSince: Long? = null
    private var attitude: Vec3? = null
    private var running = false

    /** 静止とみなす角速度（rad/s）。 */
    var stillThreshold = 0.03

    val available: Boolean get() = gravitySensor != null

    fun start() {
        if (running) return
        running = true
        gravitySensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyro?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        rotation?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        if (!running) return
        running = false
        manager.unregisterListener(this)
        stillSince = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    // ローパスで重力成分を取り出す
                    val a = 0.8f
                    for (i in 0..2) gravity[i] = if (hasGravity) a * gravity[i] + (1 - a) * event.values[i] else event.values[i]
                } else {
                    event.values.copyInto(gravity, 0, 0, 3)
                }
                hasGravity = true
            }
            Sensor.TYPE_GYROSCOPE -> {
                val (x, y, z) = Triple(event.values[0], event.values[1], event.values[2])
                angular = sqrt((x * x + y * y + z * z).toDouble())
                if (angular < stillThreshold) {
                    if (stillSince == null) stillSince = now
                } else stillSince = null
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val r = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(r, event.values)
                val o = FloatArray(3)
                SensorManager.getOrientation(r, o)
                attitude = Vec3(Math.toDegrees(o[1].toDouble()), Math.toDegrees(o[2].toDouble()), Math.toDegrees(o[0].toDouble()))
            }
        }
        if (!hasGravity) return
        val gx = gravity[0].toDouble(); val gy = gravity[1].toDouble(); val gz = gravity[2].toDouble()
        val norm = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(1e-6)
        val roll = Math.toDegrees(atan2(gx, gy))
        val pitch = Math.toDegrees(atan2(gz, sqrt(gx * gx + gy * gy)))
        val flatTilt = Math.toDegrees(kotlin.math.acos((gz / norm).coerceIn(-1.0, 1.0)))
        // ジャイロが無い端末では加速度の変化で静止を近似する
        if (gyro == null) {
            val prev = _state.value
            val moving = prev != null && (kotlin.math.abs(prev.rollDeg - roll) > 0.3 || kotlin.math.abs(prev.pitchDeg - pitch) > 0.3)
            if (!moving) { if (stillSince == null) stillSince = now } else stillSince = null
        }
        _state.value = MotionState(pitch, roll, flatTilt, angular, stillSince, attitude, now)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

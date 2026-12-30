package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PoseMathTest {
    private fun pose(rotation: List<Double>, cameraCenter: Vec3): CameraPose {
        // t = -R C
        val rc = PoseMath.apply(rotation, cameraCenter)
        return CameraPose(rotation, listOf(-rc.x, -rc.y, -rc.z), 0.5, 1.0, 1, 4)
    }

    @Test
    fun cameraCenterRoundTrip() {
        val r = PoseMath.rotationMatrix(Vec3(0.1, -0.2, 0.3))
        val p = pose(r, Vec3(10.0, 20.0, -300.0))
        val c = p.position
        assertEquals(10.0, c.x, 1e-9)
        assertEquals(20.0, c.y, 1e-9)
        assertEquals(-300.0, c.z, 1e-9)
    }

    @Test
    fun rotationVectorRoundTrip() {
        val v = Vec3(0.3, -0.5, 0.2)
        val back = PoseMath.rotationVector(PoseMath.rotationMatrix(v))
        assertEquals(v.x, back.x, 1e-9)
        assertEquals(v.y, back.y, 1e-9)
        assertEquals(v.z, back.z, 1e-9)
    }

    @Test
    fun translationDeltaIsInCurrentCameraFrame() {
        val id = PoseMath.identity()
        val target = pose(id, Vec3(8.0, -12.0, -500.0))
        val current = pose(id, Vec3(0.0, 0.0, -515.0))
        val d = PoseMath.delta(target, current)
        assertEquals(8.0, d.rightMm, 1e-9)    // 右へ8mm
        assertEquals(-12.0, d.downMm, 1e-9)   // 上へ12mm
        assertEquals(15.0, d.forwardMm, 1e-9) // 手前（被写体側）へ15mm
        assertEquals(0.0, d.tiltUpDeg, 1e-9)
    }

    @Test
    fun panRightWhenTargetLooksRight() {
        val current = pose(PoseMath.identity(), Vec3(0.0, 0.0, -500.0))
        // 目標カメラは Y 軸まわりに +2°（右を向く）。カメラ→ワールド回転 Q=Ry(2°)、R = Qᵀ
        val q = PoseMath.rotationMatrix(Vec3(0.0, Math.toRadians(2.0), 0.0))
        val target = pose(PoseMath.transpose(q), Vec3(0.0, 0.0, -500.0))
        val d = PoseMath.delta(target, current)
        assertEquals(2.0, d.panRightDeg, 1e-6)
        assertEquals(0.0, d.tiltUpDeg, 1e-6)
        assertEquals(0.0, d.rollClockwiseDeg, 1e-6)
    }

    @Test
    fun tiltUpAndRollSigns() {
        val current = pose(PoseMath.identity(), Vec3(0.0, 0.0, -500.0))
        val qTilt = PoseMath.rotationMatrix(Vec3(Math.toRadians(1.2), 0.0, 0.0))
        val dTilt = PoseMath.delta(pose(PoseMath.transpose(qTilt), Vec3(0.0, 0.0, -500.0)), current)
        assertEquals(1.2, dTilt.tiltUpDeg, 1e-6)
        val qRoll = PoseMath.rotationMatrix(Vec3(0.0, 0.0, Math.toRadians(-2.0)))
        val dRoll = PoseMath.delta(pose(PoseMath.transpose(qRoll), Vec3(0.0, 0.0, -500.0)), current)
        assertEquals(-2.0, dRoll.rollClockwiseDeg, 1e-6)
    }

    @Test
    fun guidanceFromPose() {
        val d = PoseDelta(8.0, -12.0, 15.0, -1.2, 0.1, -2.0)
        val g = Guidance.fromPose(d, Tolerance())
        val actions = g.map { it.action }.toSet()
        assertEquals(setOf(GuidanceAction.MOVE_RIGHT, GuidanceAction.MOVE_UP, GuidanceAction.MOVE_CLOSER,
            GuidanceAction.TILT_DOWN, GuidanceAction.ROLL_COUNTERCLOCKWISE), actions)
        // 許容誤差に対する比が最大の項目が先頭
        assertEquals(GuidanceAction.ROLL_COUNTERCLOCKWISE, g.first().action)
    }
}

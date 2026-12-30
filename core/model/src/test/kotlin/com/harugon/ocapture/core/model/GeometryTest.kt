package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GeometryTest {
    @Test
    fun rotation90MapsCorners() {
        // バッファ 400x300 を時計回り90°で 300x400 表示、ビュー 300x400 に fit
        val m = CoordinateMapper(Size2(400, 300), 90, 300.0, 400.0)
        val topLeft = m.bufferToView(PointD(0.0, 0.0))
        assertEquals(300.0, topLeft.x, 1e-9)
        assertEquals(0.0, topLeft.y, 1e-9)
        val back = m.viewToBuffer(topLeft)
        assertEquals(0.0, back.x, 1e-9)
        assertEquals(0.0, back.y, 1e-9)
    }

    @Test
    fun fitLetterbox() {
        val m = CoordinateMapper(Size2(400, 300), 0, 800.0, 800.0)
        val (p0, p1) = m.contentRectInView
        assertEquals(0.0, p0.x, 1e-9)
        assertEquals(100.0, p0.y, 1e-9)
        assertEquals(800.0, p1.x, 1e-9)
        assertEquals(700.0, p1.y, 1e-9)
    }

    @Test
    fun normalizedRoundTripAllRotations() {
        for (r in listOf(0, 90, 180, 270)) {
            val m = CoordinateMapper(Size2(640, 480), r, 1080.0, 1920.0, fill = true)
            val n = NormalizedPoint(0.25f, 0.75f)
            val b = m.normalizedToBuffer(n)
            val n2 = m.bufferToNormalized(b)
            assertEquals(n.x, n2.x, 1e-5f)
            assertEquals(n.y, n2.y, 1e-5f)
        }
    }

    @Test
    fun sensorRegionFromTouch() {
        val array = RectI(0, 0, 4000, 3000)
        val m = CoordinateMapper(Size2(400, 300), 0, 400.0, 300.0, activeArray = array)
        val r = m.viewToSensorRegion(PointD(200.0, 150.0), 0.1)!!
        assertEquals(2000, (r.left + r.right) / 2)
        assertEquals(1500, (r.top + r.bottom) / 2)
        assertEquals(300, r.width)
    }

    @Test
    fun displayRotation() {
        assertEquals(90, CoordinateMapper.displayRotation(90, 0))
        assertEquals(0, CoordinateMapper.displayRotation(90, 90))
        assertEquals(90, CoordinateMapper.jpegOrientation(90, 0))
        assertEquals(180, CoordinateMapper.jpegOrientation(90, 90))
    }

    @Test
    fun cropMath() {
        val r = CropMath.centerCrop(Size2(4000, 3000), AspectRatioOption.SQUARE)
        assertEquals(RectI(500, 0, 3500, 3000), r)
        val r2 = CropMath.centerCrop(Size2(4000, 3000), AspectRatioOption.R16_9)
        assertEquals(4000, r2.width)
        assertEquals(2250, r2.height)
        val portrait = CropMath.centerCrop(Size2(3000, 4000), AspectRatioOption.R16_9)
        assertEquals(2250, portrait.width)
        assertEquals(Size2(2048, 1536), CropMath.resized(Size2(4000, 3000), ResizeOption.LongEdge(2048)))
        assertEquals(Size2(800, 600), CropMath.resized(Size2(800, 600), ResizeOption.LongEdge(2048)))
    }

    @Test
    fun intrinsicsScaling() {
        val k = CameraIntrinsics(3000.0, 3000.0, 2000.0, 1500.0, imageSize = Size2(4000, 3000))
        val s = k.scaledTo(Size2(1000, 750))
        assertEquals(750.0, s.fx, 1e-9)
        assertEquals(500.0, s.cx, 1e-9)
        val c = k.scaledTo(Size2(1000, 1000), RectI(500, 0, 3500, 3000))
        assertEquals(500.0, c.cx, 1e-9)
        assertEquals(1000.0, c.fx, 1e-9)
    }
}

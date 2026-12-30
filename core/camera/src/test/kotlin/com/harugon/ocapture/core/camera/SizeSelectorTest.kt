package com.harugon.ocapture.core.camera

import com.harugon.ocapture.core.model.CameraLens
import com.harugon.ocapture.core.model.CaptureConfig
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class SizeSelectorTest {
    private val cap = LensCapability(
        lens = CameraLens("0"),
        jpegSizes = listOf(Size2(8160, 6120), Size2(4080, 3060), Size2(4000, 2252)),
        rawSizes = listOf(Size2(4080, 3060)),
        yuvSizes = listOf(Size2(4080, 3060), Size2(1920, 1080), Size2(1440, 1080), Size2(1280, 960), Size2(640, 480)),
        previewSizes = listOf(Size2(1920, 1080), Size2(1440, 1080), Size2(1280, 960)),
        maxResolutionJpegSizes = listOf(Size2(16320, 12240)),
        rawSupported = true,
        ultraHighResolutionSensor = true,
    )

    @Test
    fun defaultUsesLargestJpegAndMatchingAspect() {
        val spec = SizeSelector.specFor(cap, CaptureConfig(), analysis = true)
        assertEquals(Size2(8160, 6120), spec.jpegSize)
        assertNull(spec.rawSize)
        assertEquals(Size2(1440, 1080), spec.previewSize)
        assertEquals(Size2(1280, 960), spec.analysisSize)
    }

    @Test
    fun rawJpeg() {
        val spec = SizeSelector.specFor(cap, CaptureConfig(format = CaptureFormat.RAW_JPEG, resolution = Size2(4080, 3060)), analysis = false)
        assertEquals(Size2(4080, 3060), spec.jpegSize)
        assertEquals(Size2(4080, 3060), spec.rawSize)
        assertNull(spec.analysisSize)
    }

    @Test
    fun maxResolution() {
        val spec = SizeSelector.specFor(cap, CaptureConfig(mode = CaptureMode.MAXIMUM_RESOLUTION), analysis = true)
        assertEquals(SensorPixelMode.MAXIMUM_RESOLUTION, spec.sensorPixelMode)
        assertEquals(Size2(16320, 12240), spec.jpegSize)
    }

    @Test
    fun unavailableResolutionIsNotSilentlyReduced() {
        try {
            SizeSelector.specFor(cap, CaptureConfig(resolution = Size2(9999, 9999)), analysis = true)
            fail("expected exception")
        } catch (e: SessionUnsupportedException) {
            assertEquals(true, e.suggestions.isNotEmpty())
        }
    }

    @Test
    fun rawUnsupportedThrows() {
        try {
            SizeSelector.specFor(cap.copy(rawSupported = false), CaptureConfig(format = CaptureFormat.RAW), analysis = true)
            fail("expected exception")
        } catch (e: SessionUnsupportedException) {
            assertEquals(listOf("format:JPEG"), e.suggestions)
        }
    }
}

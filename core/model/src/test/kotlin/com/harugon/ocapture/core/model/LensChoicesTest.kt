package com.harugon.ocapture.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LensChoicesTest {
    /** 35mm判換算の焦点距離 [eq] になるレンズ（センサーの対角を10mmとする）。 */
    private fun lens(id: String, physical: String? = null, eq: Double?, pixels: Int = 12) = LensCapability(
        CameraLens(
            cameraId = id, physicalId = physical,
            focalLengthsMm = eq?.let { listOf((it * 10 / CameraLens.FULL_FRAME_DIAGONAL_MM).toFloat()) }.orEmpty(),
            sensorSizeMm = SizeF2(8f, 6f),
        ),
        jpegSizes = listOf(Size2(pixels * 1000, 1000)),
    )

    private fun texts(l: List<LensCapability>) = LensChoices.of(l).map { it.zoomText }

    @Test
    fun mergesTheSameLensExposedSeveralTimes() {
        // 論理カメラ0の中に4つの物理カメラがあり、超広角と望遠は単体のカメラとしても公開されている端末
        val all = listOf(
            lens("0", eq = 23.0), lens("0", "10", 13.0), lens("0", "11", 23.0), lens("0", "12", 67.0), lens("0", "13", 111.0),
            lens("2", eq = 13.0), lens("3", eq = 67.0),
        )
        val choices = LensChoices.of(all)
        assertEquals(listOf("0.6", "1", "3", "5"), choices.map { it.zoomText })
        assertEquals(listOf("2", "0", "3", "0/13"), choices.map { it.lens.lens.key })
        assertEquals(all.size, choices.sumOf { it.members.size })
        // プリセットが物理カメラを指していても、同じ倍率のボタンが選択中になる
        assertTrue(choices[1].contains("0/11"))
        assertFalse(choices[2].contains("0/11"))
    }

    @Test
    fun mainLensIsAlwaysOne() {
        assertEquals(listOf("1"), texts(listOf(lens("0", eq = 36.0))))
        assertEquals(listOf("1", "2"), texts(listOf(lens("0", eq = 26.0), lens("1", eq = 52.0))))
    }

    @Test
    fun keepsDifferentZoomsApart() {
        assertEquals(listOf("1", "1.3"), texts(listOf(lens("0", eq = 24.0), lens("1", eq = 31.2))))
    }

    @Test
    fun usesTheLargestSensorAmongPhysicalLenses() {
        val c = LensChoices.of(listOf(lens("0", eq = 24.0), lens("0", "5", 72.0, pixels = 10), lens("0", "6", 74.0, pixels = 50)))
        assertEquals("0/6", c.last().lens.lens.key)
    }

    @Test
    fun lensesWithoutFieldOfViewAreNotDropped() {
        val c = LensChoices.of(listOf(lens("0", eq = 24.0), lens("1", eq = null)))
        assertEquals(2, c.size)
        assertNull(c.last().zoomText)
        assertEquals(emptyList<LensChoice>(), LensChoices.of(emptyList()))
    }
}

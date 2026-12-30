package com.harugon.ocapture.core.model

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame

class AnchorDisplayTest {
    private fun anchor(id: String, color: Long? = null) =
        Anchor(id, id, AnchorType.HORIZONTAL_LINE, points = listOf(NormalizedPoint(0.1f, 0.5f), NormalizedPoint(0.9f, 0.5f)), color = color)

    @Test
    fun presetAnchorsAreShownWithoutReference() {
        val preset = AnchorSet(listOf(anchor("p")))
        assertSame(preset, AnchorSet.forDisplay(null, preset))
    }

    @Test
    fun presetAnchorsAreShownWhenReferenceHasNone() {
        val preset = AnchorSet(listOf(anchor("p")))
        assertSame(preset, AnchorSet.forDisplay(AnchorSet(), preset))
    }

    @Test
    fun referenceAnchorsWin() {
        val ref = AnchorSet(listOf(anchor("r")))
        assertSame(ref, AnchorSet.forDisplay(ref, AnchorSet(listOf(anchor("p")))))
    }

    @Test
    fun nothingWhenBothMissing() {
        assertEquals(emptyList<Anchor>(), AnchorSet.forDisplay(null, null).anchors)
    }

    @Test
    fun rgbColorWithoutAlphaBecomesOpaque() {
        assertEquals(0xFFFFFF00L, anchor("a", 16776960L).displayColor) // 0xFFFF00（黄）
        assertEquals(0x80FF0000L, anchor("b", 0x80FF0000L).displayColor)
        assertNull(anchor("c").displayColor)
    }

    @Test
    fun presetJsonAnchorsDecode() {
        val json = """{"schema":"com.harugon.ocapture.preset","schemaVersion":1,"id":"x","name":"x",
            "anchors":{"anchors":[{"id":"a","name":"a","type":"HORIZONTAL_LINE","points":[{"x":0.15,"y":0.28},{"x":0.85,"y":0.28}],"color":16776960}]}}"""
        val p = OCaptureJson.default.decodeFromString(CapturePreset.serializer(), json)
        val shown = AnchorSet.forDisplay(null, p.anchors).anchors
        assertEquals(1, shown.size)
        assertEquals(0xFFFFFF00L, shown[0].displayColor)
    }
}

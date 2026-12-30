package com.harugon.ocapture.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 撮影画面に出すレンズの選択肢1つ分。
 *
 * 端末は同じレンズを「論理カメラ」「その中の物理カメラ」「単体のカメラ」として何度も公開することがある。
 * そのまま並べると同じ倍率のボタンがいくつも出るため、倍率がほぼ同じものを [members] にまとめる。
 */
data class LensChoice(
    /** メインのレンズを1.0とした倍率。画角が分からないレンズは null。 */
    val zoom: Double?,
    /** 押したときに使うレンズ。 */
    val lens: LensCapability,
    val members: List<LensCapability>,
) {
    fun contains(lensKey: String?): Boolean = members.any { it.lens.key == lensKey }

    /** 「0.5」「1」「3」のような短い表示。整数に近い倍率は整数にする。 */
    val zoomText: String?
        get() {
            val z = zoom ?: return null
            val whole = z.roundToInt()
            return if (whole >= 1 && abs(z - whole) <= WHOLE_TOLERANCE * whole) whole.toString() else "%.1f".format(java.util.Locale.ROOT, z)
        }

    companion object {
        /** 2.9倍を「3」、4.8倍を「5」と見せるための幅（倍率に対する比）。 */
        private const val WHOLE_TOLERANCE = 0.08
    }
}

object LensChoices {
    /** 同じレンズとみなす倍率の差（比）。 */
    private const val SAME_ZOOM_RATIO = 1.1

    /** 背面レンズを倍率ごとにまとめ、広角から望遠の順に並べる。 */
    fun of(lenses: List<LensCapability>): List<LensChoice> {
        val main = main(lenses) ?: return emptyList()
        val base = main.lens.equivalentFocalLengthMm
        fun zoomOf(l: LensCapability): Double? = l.lens.equivalentFocalLengthMm?.let { eq -> if (base != null && base > 0) eq / base else null }

        val groups = mutableListOf<MutableList<LensCapability>>()
        lenses.filter { zoomOf(it) != null }.sortedBy { zoomOf(it) }.forEach { l ->
            val group = groups.lastOrNull()?.takeIf { zoomOf(l)!! / zoomOf(it.first())!! <= SAME_ZOOM_RATIO }
            if (group != null) group += l else groups += mutableListOf(l)
        }
        val known = groups.map { g ->
            val lens = if (main in g) main else preferred(g)
            LensChoice(zoomOf(lens), lens, g)
        }
        val unknown = lenses.filter { zoomOf(it) == null }.map { LensChoice(if (it == main) 1.0 else null, it, listOf(it)) }
        return known + unknown
    }

    /** 既定のレンズ。論理カメラ（物理IDなし）を優先する。 */
    fun main(lenses: List<LensCapability>): LensCapability? = lenses.firstOrNull { it.lens.physicalId == null } ?: lenses.firstOrNull()

    /** まとめた中で使うレンズ。単体で開けるものを優先し、同じなら画素数の多いものにする。 */
    private fun preferred(group: List<LensCapability>): LensCapability =
        group.sortedWith(compareBy<LensCapability> { it.lens.physicalId != null }.thenByDescending { l -> maxPixels(l) }).first()

    private fun maxPixels(l: LensCapability): Long =
        max(l.jpegSizes.maxOfOrNull { it.pixels } ?: 0L, l.rawSizes.maxOfOrNull { it.pixels } ?: 0L)
}

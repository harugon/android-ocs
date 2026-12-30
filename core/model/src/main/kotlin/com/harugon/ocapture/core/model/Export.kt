package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** アスペクト比（仕様書14.2節）。 */
@Serializable
data class AspectRatioOption(val width: Int, val height: Int) {
    val ratio: Double get() = width.toDouble() / height.toDouble()
    val label: String get() = "$width:$height"

    companion object {
        val SQUARE = AspectRatioOption(1, 1)
        val R4_3 = AspectRatioOption(4, 3)
        val R3_2 = AspectRatioOption(3, 2)
        val R16_9 = AspectRatioOption(16, 9)
        val PRESETS = listOf(SQUARE, R4_3, R3_2, R16_9)
    }
}

@Serializable
sealed interface ResizeOption {
    @Serializable
    data object Original : ResizeOption

    @Serializable
    data class LongEdge(val pixels: Int) : ResizeOption

    companion object {
        val PRESETS: List<ResizeOption> = listOf(Original, LongEdge(1024), LongEdge(1600), LongEdge(2048), LongEdge(4096))
    }
}

@Serializable
enum class ExportContent { ORIGINAL, JPEG, RAW, METADATA, COMPARISON }

/** 書き出し設定（仕様書14章）。 */
@Serializable
data class ExportOptions(
    val contents: Set<ExportContent> = setOf(ExportContent.ORIGINAL, ExportContent.METADATA),
    /** null はセンサーネイティブ（クロップしない）。 */
    val aspect: AspectRatioOption? = null,
    val resize: ResizeOption = ResizeOption.Original,
    val fileNameTemplate: String = FileNameTemplate.DEFAULT,
    val zip: Boolean = false,
    val jpegQuality: Int = 95,
) {
    /** 原本をそのままコピーできるか（再圧縮しない：仕様書5.2節）。 */
    val requiresDerived: Boolean get() = aspect != null || resize != ResizeOption.Original
}

object CropMath {
    /** 画像中央から指定アスペクトの最大矩形を切り出す。 */
    fun centerCrop(size: Size2, aspect: AspectRatioOption?): RectI {
        if (aspect == null) return RectI(0, 0, size.width, size.height)
        // 画像の向きに合わせる（縦長画像には縦長の比を適用）
        val target = if (size.height > size.width && aspect.width > aspect.height) aspect.height.toDouble() / aspect.width else aspect.ratio
        val current = size.aspect
        return if (current > target) {
            val w = (size.height * target).roundToInt().coerceAtMost(size.width)
            val l = (size.width - w) / 2
            RectI(l, 0, l + w, size.height)
        } else {
            val h = (size.width / target).roundToInt().coerceAtMost(size.height)
            val t = (size.height - h) / 2
            RectI(0, t, size.width, t + h)
        }
    }

    /** 長辺指定のリサイズ後サイズ。拡大はしない。 */
    fun resized(size: Size2, option: ResizeOption): Size2 = when (option) {
        ResizeOption.Original -> size
        is ResizeOption.LongEdge -> {
            val long = size.longEdge
            if (long <= option.pixels) size
            else {
                val s = option.pixels.toDouble() / long
                Size2((size.width * s).roundToInt().coerceAtLeast(1), (size.height * s).roundToInt().coerceAtLeast(1))
            }
        }
    }
}

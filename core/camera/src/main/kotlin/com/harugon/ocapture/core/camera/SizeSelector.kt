package com.harugon.ocapture.core.camera

import com.harugon.ocapture.core.model.CaptureConfig
import com.harugon.ocapture.core.model.CaptureFormat
import com.harugon.ocapture.core.model.CaptureMode
import com.harugon.ocapture.core.model.LensCapability
import com.harugon.ocapture.core.model.SensorPixelMode
import com.harugon.ocapture.core.model.Size2
import com.harugon.ocapture.core.model.StreamCombination
import kotlin.math.abs

/**
 * ストリームサイズの選択（仕様書5.1節）。
 * 撮影解像度・形式は要求通りとし、満たせない場合は例外で通知する（無断で解像度を下げない）。
 */
object SizeSelector {
    const val PREVIEW_MAX_LONG = 1920
    const val PREVIEW_MAX_SHORT = 1440
    const val ANALYSIS_MAX_LONG = 1280
    const val ANALYSIS_MIN_LONG = 640

    fun specFor(cap: LensCapability, config: CaptureConfig, analysis: Boolean): SessionSpec {
        val maxRes = config.mode == CaptureMode.MAXIMUM_RESOLUTION || config.sensorPixelMode == SensorPixelMode.MAXIMUM_RESOLUTION
        if (maxRes && !cap.ultraHighResolutionSensor) {
            throw SessionUnsupportedException("maximum resolution sensor mode is not supported by ${cap.lens.key}", null,
                listOf("mode:STANDARD"))
        }
        if (config.format.needsRaw && !cap.rawSupported) {
            throw SessionUnsupportedException("RAW is not supported by ${cap.lens.key}", null, listOf("format:JPEG"))
        }
        val jpegSizes = if (maxRes) cap.maxResolutionJpegSizes.ifEmpty { cap.jpegSizes } else cap.jpegSizes
        val rawSizes = if (maxRes) cap.maxResolutionRawSizes.ifEmpty { cap.rawSizes } else cap.rawSizes

        val jpeg = if (config.format.needsJpeg) {
            val requested = config.resolution
            when {
                requested == null -> jpegSizes.maxByOrNull { it.pixels }
                requested in jpegSizes -> requested
                else -> throw SessionUnsupportedException("JPEG size $requested is not available on ${cap.lens.key}", null,
                    jpegSizes.take(3).map { "resolution:$it" })
            } ?: throw SessionUnsupportedException("no JPEG sizes", null)
        } else null
        val raw = if (config.format.needsRaw) {
            val requested = if (config.format == CaptureFormat.RAW) config.resolution else null
            when {
                requested == null -> rawSizes.maxByOrNull { it.pixels }
                requested in rawSizes -> requested
                else -> throw SessionUnsupportedException("RAW size $requested is not available", null, rawSizes.take(3).map { "resolution:$it" })
            } ?: throw SessionUnsupportedException("no RAW sizes", null)
        } else null
        val aspect = (jpeg ?: raw)!!.aspect
        return SessionSpec(
            lens = cap,
            format = config.format,
            jpegSize = jpeg,
            rawSize = raw,
            sensorPixelMode = if (maxRes) SensorPixelMode.MAXIMUM_RESOLUTION else SensorPixelMode.DEFAULT,
            previewSize = previewSize(cap, aspect),
            analysisSize = if (analysis) analysisSize(cap, aspect) else null,
        )
    }

    /** 診断用：組み合わせごとの代表サイズ。 */
    fun specFor(cap: LensCapability, combo: StreamCombination): SessionSpec? {
        val jpegSizes = if (combo.maxResolution) cap.maxResolutionJpegSizes else cap.jpegSizes
        val rawSizes = if (combo.maxResolution) cap.maxResolutionRawSizes else cap.rawSizes
        val jpeg = if (combo.hasJpeg) jpegSizes.maxByOrNull { it.pixels } ?: return null else null
        val raw = if (combo.hasRaw) rawSizes.maxByOrNull { it.pixels } ?: return null else null
        val aspect = (jpeg ?: raw)?.aspect ?: return null
        return SessionSpec(
            lens = cap,
            format = when {
                combo.hasJpeg && combo.hasRaw -> CaptureFormat.RAW_JPEG
                combo.hasRaw -> CaptureFormat.RAW
                else -> CaptureFormat.JPEG
            },
            jpegSize = jpeg,
            rawSize = raw,
            sensorPixelMode = if (combo.maxResolution) SensorPixelMode.MAXIMUM_RESOLUTION else SensorPixelMode.DEFAULT,
            previewSize = previewSize(cap, aspect),
            analysisSize = if (combo.hasAnalysis) analysisSize(cap, aspect) else null,
        )
    }

    fun previewSize(cap: LensCapability, aspect: Double): Size2 {
        val candidates = cap.previewSizes.ifEmpty { cap.yuvSizes }
        return pick(candidates, aspect) { it.longEdge <= PREVIEW_MAX_LONG && minOf(it.width, it.height) <= PREVIEW_MAX_SHORT }
            ?: candidates.minByOrNull { it.pixels }
            ?: Size2(1280, 720)
    }

    fun analysisSize(cap: LensCapability, aspect: Double): Size2 {
        val candidates = cap.yuvSizes
        return pick(candidates, aspect) { it.longEdge in ANALYSIS_MIN_LONG..ANALYSIS_MAX_LONG }
            ?: candidates.filter { it.longEdge >= ANALYSIS_MIN_LONG }.minByOrNull { it.pixels }
            ?: Size2(640, 480)
    }

    /** アスペクトが最も近く、その中で最大のサイズ。 */
    private fun pick(sizes: List<Size2>, aspect: Double, filter: (Size2) -> Boolean): Size2? {
        val f = sizes.filter(filter)
        if (f.isEmpty()) return null
        val best = f.minOf { abs(it.aspect - aspect) }
        return f.filter { abs(it.aspect - aspect) <= best + 0.01 }.maxByOrNull { it.pixels }
    }
}

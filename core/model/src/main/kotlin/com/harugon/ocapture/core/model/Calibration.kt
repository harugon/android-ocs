package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable

/**
 * カメラ内部パラメータ（仕様書7.1節）。値は [imageSize] の画像座標系に対するもの。
 * 歪み係数はOpenCV形式 [k1, k2, p1, p2, k3]。
 */
@Serializable
data class CameraIntrinsics(
    val fx: Double,
    val fy: Double,
    val cx: Double,
    val cy: Double,
    val skew: Double = 0.0,
    val distortion: List<Double> = listOf(0.0, 0.0, 0.0, 0.0, 0.0),
    val imageSize: Size2,
) {
    /** 別解像度（同じアスペクト・同じ視野）への換算。クロップを含む場合は [crop] を指定する。 */
    fun scaledTo(target: Size2, crop: RectI? = null): CameraIntrinsics {
        val srcLeft = crop?.left?.toDouble() ?: 0.0
        val srcTop = crop?.top?.toDouble() ?: 0.0
        val srcW = crop?.width?.toDouble() ?: imageSize.width.toDouble()
        val srcH = crop?.height?.toDouble() ?: imageSize.height.toDouble()
        val sx = target.width / srcW
        val sy = target.height / srcH
        return copy(
            fx = fx * sx, fy = fy * sy,
            cx = (cx - srcLeft) * sx, cy = (cy - srcTop) * sy,
            skew = skew * sx,
            imageSize = target,
        )
    }

    fun matrix(): List<Double> = listOf(fx, skew, cx, 0.0, fy, cy, 0.0, 0.0, 1.0)
}

@Serializable
enum class CalibrationSource { CAMERA_CHARACTERISTICS, CHECKERBOARD, CHARUCO, MANUAL }

/**
 * 校正プロファイル（仕様書7.2節）。
 * 端末・物理カメラ・センサーモード・解像度/クロップ構成・フォーカス条件ごとに管理し、別レンズへ流用しない。
 */
@Serializable
data class CalibrationProfile(
    val schema: String = SchemaIds.CALIBRATION,
    val schemaVersion: Int = SchemaIds.CURRENT_VERSION,
    val id: String,
    val name: String,
    val deviceModel: String,
    val lensKey: String,
    val sensorPixelMode: SensorPixelMode = SensorPixelMode.DEFAULT,
    val intrinsics: CameraIntrinsics,
    val source: CalibrationSource,
    val rmsErrorPx: Double? = null,
    val sampleCount: Int = 0,
    val focusDistanceDiopter: Float? = null,
    val createdAtEpochMs: Long,
) {
    fun matches(deviceModel: String, lensKey: String, mode: SensorPixelMode): Boolean =
        this.deviceModel == deviceModel && this.lensKey == lensKey && this.sensorPixelMode == mode
}

/** チェッカーボード／ChArUcoボードの仕様。 */
@Serializable
data class CalibrationTarget(
    val type: CalibrationSource = CalibrationSource.CHECKERBOARD,
    /** 内側コーナー数（チェッカーボード）またはマス数（ChArUco）。 */
    val columns: Int = 9,
    val rows: Int = 6,
    val squareSizeMm: Double = 20.0,
    val markerSizeMm: Double = 14.0,
    val dictionary: MarkerDictionary = MarkerDictionary.ARUCO_5X5_100,
)

/** 対象平面上の実寸スケール（仕様書7.4節）。異なる奥行きへ一律に適用しない。 */
@Serializable
data class PlaneScale(
    val mmPerPx: Double,
    /** 算出に用いた基準（マーカーID・アンカーID等）。 */
    val source: String,
    /** スケールが有効な平面（ボード平面・基準線）。 */
    val plane: String,
    val analysisSize: Size2,
) {
    val pxPerMm: Double get() = if (mmPerPx == 0.0) 0.0 else 1.0 / mmPerPx

    fun measureMm(lengthPx: Double): Double = lengthPx * mmPerPx

    companion object {
        fun fromReference(lengthPx: Double, realLengthMm: Double, source: String, plane: String, analysisSize: Size2): PlaneScale? {
            if (lengthPx <= 0 || realLengthMm <= 0) return null
            return PlaneScale(realLengthMm / lengthPx, source, plane, analysisSize)
        }
    }
}

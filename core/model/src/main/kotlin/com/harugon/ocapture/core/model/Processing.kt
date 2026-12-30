package com.harugon.ocapture.core.model

import kotlinx.serialization.Serializable
import kotlin.math.pow

/** ブラケット撮影（Phase 4）。 */
@Serializable
sealed interface BracketPlan {
    val frameCount: Int

    /** フォーカスブラケット：近→遠のジオプター列。 */
    @Serializable
    data class Focus(val distancesDiopter: List<Float>) : BracketPlan {
        override val frameCount: Int get() = distancesDiopter.size
    }

    /** 露出ブラケット：基準露出からのEV差。 */
    @Serializable
    data class Exposure(val evSteps: List<Double>) : BracketPlan {
        override val frameCount: Int get() = evSteps.size
    }

    /** 同一条件の連写（マルチフレームノイズ低減用）。 */
    @Serializable
    data class Burst(val count: Int) : BracketPlan {
        override val frameCount: Int get() = count
    }

    companion object {
        /** near〜far（ジオプター）を等間隔に分割する。ジオプターは距離の逆数なので被写界深度に対して概ね均等。 */
        fun focusRange(nearDiopter: Float, farDiopter: Float, steps: Int): Focus {
            require(steps >= 2)
            val list = (0 until steps).map { i -> nearDiopter + (farDiopter - nearDiopter) * i / (steps - 1) }
            return Focus(list)
        }

        fun exposure(stops: Double, frames: Int): Exposure {
            require(frames >= 2 && frames % 2 == 1)
            val half = frames / 2
            return Exposure((-half..half).map { it * stops })
        }
    }
}

object BracketMath {
    /** EV差を露光時間に反映する（ISO固定）。範囲外はクランプし、クランプしたかを返す。 */
    fun exposureFor(baseExposureNs: Long, ev: Double, range: LongRange2?): Pair<Long, Boolean> {
        val t = (baseExposureNs * 2.0.pow(ev)).toLong()
        if (range == null) return t to false
        val c = t.coerceIn(range.lower, range.upper)
        return c to (c != t)
    }
}

@Serializable
enum class CompositeOperation { FOCUS_STACK, EXPOSURE_FUSION, HDR_MERGE, MULTI_FRAME_DENOISE, MULTI_FRAME_SUPER_RESOLUTION }

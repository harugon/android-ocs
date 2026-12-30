package com.harugon.ocapture.core.model

/**
 * 自動シャッターの状態機械（仕様書8.4節）。
 *
 * - 初期状態は無効（DISABLED）。
 * - ARMED で条件成立が [holdMs] 継続したら1回だけ発火する。
 * - 発火後は FIRED となり、再アーム操作か一致状態からの離脱まで再撮影しない。
 */
class AutoShutter(
    private val holdMs: Long = 500,
) {
    enum class State { DISABLED, ARMED, HOLDING, FIRED, WAITING_FOR_EXIT }

    var state: State = State.DISABLED
        private set
    private var holdStartMs: Long = 0

    /** 一致状態から離脱したら自動で再アームするか。 */
    var rearmOnExit: Boolean = true

    fun enable() {
        if (state == State.DISABLED) state = State.ARMED
    }

    fun disable() {
        state = State.DISABLED
    }

    /** 再アーム操作。 */
    fun rearm() {
        if (state != State.DISABLED) state = State.ARMED
    }

    /**
     * 条件を更新する。発火すべきときに true を返す（呼び出し側で撮影を実行する）。
     * @param conditionsMet 必須項目の一致・信頼度・AF・露出安定・静止をすべて満たすか
     * @param canCapture 保存可能・撮影中でない状態か
     */
    fun update(nowMs: Long, conditionsMet: Boolean, canCapture: Boolean): Boolean {
        when (state) {
            State.DISABLED -> return false
            State.ARMED -> if (conditionsMet && canCapture) {
                state = State.HOLDING
                holdStartMs = nowMs
                if (holdMs <= 0) return fire()
            }
            State.HOLDING -> when {
                !conditionsMet || !canCapture -> state = State.ARMED
                nowMs - holdStartMs >= holdMs -> return fire()
            }
            State.FIRED -> state = if (conditionsMet) State.WAITING_FOR_EXIT else exitState()
            State.WAITING_FOR_EXIT -> if (!conditionsMet) state = exitState()
        }
        return false
    }

    /** HOLDING 中の進捗（0〜1）。 */
    fun progress(nowMs: Long): Float = when (state) {
        State.HOLDING -> if (holdMs <= 0) 1f else ((nowMs - holdStartMs).toFloat() / holdMs).coerceIn(0f, 1f)
        State.FIRED, State.WAITING_FOR_EXIT -> 1f
        else -> 0f
    }

    private fun fire(): Boolean {
        state = State.FIRED
        return true
    }

    private fun exitState() = if (rearmOnExit) State.ARMED else State.WAITING_FOR_EXIT
}

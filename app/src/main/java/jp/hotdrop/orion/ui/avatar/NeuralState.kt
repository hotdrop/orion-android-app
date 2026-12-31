package jp.hotdrop.orion.ui.avatar

import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.data.llm.EngineState

/** コピー量や診断本文の更新では球体を再構成しない。警告は稼働状態と独立して残す。 */
internal data class NeuralState(
    val phase: EnginePhase = EnginePhase.OFFLINE,
    val warning: Boolean = false,
    val waiting: Boolean = false,
) {
    constructor(state: EngineState) : this(phase = state.phase, warning = state.error != null)

    val playful get() = phase == EnginePhase.ONLINE && !warning
    val idleAllowed get() = playful || phase == EnginePhase.OFFLINE || phase == EnginePhase.STANDBY

    /** 遊びの開始から次の開始まで。読書中や未ロード時は従来の仕草の間隔を保つ。 */
    fun gestureInterval(reading: Boolean): LongRange =
        if (playful && !reading) 15_000L..25_000L else 25_000L..45_999L

    val description: String
        get() = buildString {
            if (phase != EnginePhase.OFFLINE) append("、エンジン ${phase.name}")
            if (waiting) append("、発言待ち")
            if (warning) append("、エラー。SYSTEMで詳細を確認")
        }
}

internal enum class NeuralPlay { CHASE, PULL, TICK, DOZE }

/** 演出の期限は実時間で判定し、スクロールで隠れた間の光を後から再生しない。 */
internal data class NeuralPulse(val operation: EnginePhase, val start: Long) {
    fun progress(now: Long, state: NeuralState): Float {
        val target = if (operation == EnginePhase.RELEASING) EnginePhase.STANDBY else EnginePhase.ONLINE
        if (state.warning || state.phase != target) return 1f
        val duration = if (operation == EnginePhase.LOADING) 800f else 600f
        return ((now - start) / duration).coerceIn(0f, 1f)
    }
}

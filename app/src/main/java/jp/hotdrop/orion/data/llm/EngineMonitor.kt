package jp.hotdrop.orion.data.llm

import javax.inject.Inject
import javax.inject.Singleton
import jp.hotdrop.orion.BuildConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** SYSTEMを開くまでファイルやSDKに触れず、全画面で同じ処理状態を観測する。 */
@Singleton
class EngineMonitor @Inject constructor() {
    internal val current = MutableStateFlow(EngineState(phase = EnginePhase.OFFLINE))
    val state = current.asStateFlow()

    // 認証済みのデバッグ画面用。ディスクやログには書き出さず前回分を置き換える。
    private val latest = MutableStateFlow<AvatarInference?>(null)
    internal val inference = latest.asStateFlow()

    internal fun trace(value: AvatarInference) {
        if (BuildConfig.DEBUG) latest.value = value
    }

    // 高速な操作ではStateFlowの途中状態を観測できない。完了は前面の購読者だけに届ける。
    private val completed = MutableSharedFlow<EnginePhase>(extraBufferCapacity = 1)
    val completions = completed.asSharedFlow()

    internal fun finish(operation: EnginePhase) {
        val result = state.value
        if (result.error != null) return
        when (operation) {
            EnginePhase.LOADING -> if (result.phase == EnginePhase.ONLINE) completed.tryEmit(operation)
            EnginePhase.GENERATING -> if (result.diagnostic != null) completed.tryEmit(operation)
            EnginePhase.RELEASING -> if (result.phase == EnginePhase.STANDBY) completed.tryEmit(operation)
            else -> Unit
        }
    }
}

/** 表示用に整形する前の直近一回。再生成時は最後の入力・出力と再試行回数を示す。 */
internal data class AvatarInference(
    val trigger: String,
    val mood: String,
    val system: String,
    val prompt: String,
    val retry: Int = 0,
    val result: InferenceResult? = null,
    val topic: String? = null,
    val status: String = "GENERATING",
    val reason: String? = null,
)

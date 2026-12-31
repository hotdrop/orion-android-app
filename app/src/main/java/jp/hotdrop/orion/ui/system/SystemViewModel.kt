package jp.hotdrop.orion.ui.system

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.data.llm.LocalLlmRepository
import jp.hotdrop.orion.data.llm.runEngineCommand
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class SystemAction {
    LOAD, UNLOAD, DIAGNOSE, CANCEL, CLEAR_CACHE, REMOVE
}

/** 診断中に他のタブを開けるよう、画面の再コンポーズから操作の寿命を切り離す。 */
@HiltViewModel
class SystemViewModel @Inject constructor(
    private val repository: LocalLlmRepository,
    monitor: EngineMonitor,
) : ViewModel() {
    val state = repository.state
    internal val inference = monitor.inference
    private var operation: Job? = null

    fun install(uri: Uri) {
        execute { repository.install(uri) }
    }

    internal fun perform(action: SystemAction) {
        when (action) {
            SystemAction.LOAD -> execute { repository.load() }
            SystemAction.UNLOAD -> execute { repository.unload() }
            SystemAction.DIAGNOSE -> execute { repository.diagnose() }
            SystemAction.CANCEL -> operation?.cancel()
            SystemAction.CLEAR_CACHE -> execute { repository.clearCache() }
            SystemAction.REMOVE -> execute { repository.remove() }
        }
    }

    private fun execute(block: suspend () -> Unit) {
        if (operation?.isActive == true || (state.value.busy && !state.value.avatarGenerating)) return
        operation = viewModelScope.launch {
            runEngineCommand(block)
        }
    }
}

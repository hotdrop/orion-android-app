package jp.hotdrop.orion.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import jp.hotdrop.orion.data.AvatarStore
import jp.hotdrop.orion.data.llm.EngineAutoLoad
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.AvatarMood
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.navigation.OrionTopLevelDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class OrionViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val avatarStore: AvatarStore,
    internal val engine: EngineMonitor,
    private val autoLoad: EngineAutoLoad,
) : ViewModel() {
    private val position = MutableStateFlow<AvatarPosition?>(null)
    val avatarPosition = position.asStateFlow()

    private val mood = MutableStateFlow(AvatarMood(FusionMood.NORMAL, System.currentTimeMillis()))
    val avatarMood = mood.asStateFlow()

    init {
        viewModelScope.launch {
            mood.value = avatarStore.readMood()
            react(AvatarEvent.Resume)
            position.value = avatarStore.read()
        }
    }

    /** 画面遷移では再実行せず、認証済みのアプリが前面に戻ったときだけ復元する。 */
    suspend fun restoreEngine() = autoLoad.resume()

    /** 認証後の前面イベントを順に適用し、変化したときだけ保存する。 */
    fun react(event: AvatarEvent) {
        val next = mood.value.react(event, System.currentTimeMillis())
        if (next == mood.value) return
        mood.value = next
        avatarStore.saveMood(next)
    }

    /** 共有位置の変更は操作確定時に限り、表示領域の変化は保存しない。 */
    fun moveAvatar(value: AvatarPosition) {
        position.value = value
        avatarStore.save(value)
    }

    val selectedDestination: StateFlow<OrionTopLevelDestination> =
        savedStateHandle.getStateFlow(
            key = SELECTED_DESTINATION_KEY,
            initialValue = OrionTopLevelDestination.Incoming,
        )

    fun selectDestination(destination: OrionTopLevelDestination) {
        savedStateHandle[SELECTED_DESTINATION_KEY] = destination
    }

    private companion object {
        const val SELECTED_DESTINATION_KEY = "selected_destination"
    }
}

package jp.hotdrop.orion.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import jp.hotdrop.orion.data.AvatarPositionStore
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.navigation.OrionTopLevelDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class OrionViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val positionStore: AvatarPositionStore,
) : ViewModel() {
    private val position = MutableStateFlow<AvatarPosition?>(null)
    val avatarPosition = position.asStateFlow()

    init {
        viewModelScope.launch {
            position.value = positionStore.read()
        }
    }

    /** 共有位置の変更は操作確定時に限り、表示領域の変化は保存しない。 */
    fun moveAvatar(value: AvatarPosition) {
        position.value = value
        positionStore.save(value)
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

package jp.hotdrop.orion.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import jp.hotdrop.orion.data.AvatarMemoryRepository
import jp.hotdrop.orion.data.AvatarStore
import jp.hotdrop.orion.data.llm.EngineAutoLoad
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.AvatarMood
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.navigation.OrionTopLevelDestination
import jp.hotdrop.orion.ui.avatar.AvatarSpeech
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class OrionViewModel @Inject internal constructor(
    internal val speech: AvatarSpeech,
    private val savedStateHandle: SavedStateHandle,
    private val avatarStore: AvatarStore,
    private val memory: AvatarMemoryRepository,
    internal val engine: EngineMonitor,
    private val autoLoad: EngineAutoLoad,
) : ViewModel() {
    private val position = MutableStateFlow<AvatarPosition?>(null)
    val avatarPosition = position.asStateFlow()

    private val mood = MutableStateFlow(AvatarMood(FusionMood.NORMAL, System.currentTimeMillis()))
    val avatarMood = mood.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = avatarStore.readMood()
            mood.value = saved.at(System.currentTimeMillis())
            if (mood.value != saved) avatarStore.saveMood(mood.value)
            position.value = avatarStore.read()
        }
        viewModelScope.launch {
            engine.completions.collect { operation ->
                if (operation == EnginePhase.LOADING) {
                    memory.awaken(System.currentTimeMillis())
                    speech.onLoaded(mood.value.mood)
                }
            }
        }
    }

    /** 認証前は利用に数えない。前面の間だけ日付変更と期限切れを反映する。 */
    suspend fun foreground(): Unit = coroutineScope {
        val now = System.currentTimeMillis()
        speech.attach(this, mood)
        try {
            val previous = avatarStore.beginVisit(now)
            launch {
                autoLoad.resume()
                delay(1_050L)
                speech.greet(previous, mood.value.mood)
            }
            while (true) {
                memory.visit(System.currentTimeMillis())
                val zone = ZoneId.systemDefault()
                val tomorrow = LocalDate.now(zone).plusDays(1).atStartOfDay(zone)
                val remaining = tomorrow.toInstant().toEpochMilli() - System.currentTimeMillis()
                delay(remaining.coerceAtLeast(1L))
            }
        } finally {
            speech.detach()
            val end = System.currentTimeMillis()
            avatarStore.endVisit(now = end, mood = mood.value.at(end))
        }
    }

    /** 認証後の前面イベントを順に適用し、変化したときだけ保存する。 */
    fun react(event: AvatarEvent) {
        val now = System.currentTimeMillis()
        val before = mood.value.at(now)
        val next = before.react(event, now)
        when {
            event is AvatarEvent.Spoken -> viewModelScope.launch {
                memory.spoken(
                    now = now,
                    topic = event.topic,
                    words = event.words,
                    source = event.source,
                    generated = true,
                )
            }
            event == AvatarEvent.Resonate -> viewModelScope.launch {
                speech.beforeResonance = before.mood
                memory.resonate(now = now, mood = before.mood, manual = before.manual)
            }
            event is AvatarEvent.Tap && next.mood != before.mood -> viewModelScope.launch {
                memory.changed(now = now, mood = next.mood)
            }
        }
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

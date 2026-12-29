package jp.hotdrop.orion.ui.incoming

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import jp.hotdrop.orion.data.IncomingIntelligenceRepository
import jp.hotdrop.orion.model.IncomingIntelligenceDocument
import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 一覧と絞り込みを保持し、最終登録日時は編集日時と区別する。 */
@HiltViewModel
class IncomingIntelligenceViewModel @Inject constructor(
    private val repository: IncomingIntelligenceRepository,
) : ViewModel() {
    private val state = MutableStateFlow(IncomingIntelligenceUiState())
    val uiState = state.asStateFlow()
    private var observation: Job? = null
    private val formatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")

    init {
        observe()
    }

    fun observe() {
        observation?.cancel()
        state.update { it.copy(loading = true, error = null) }
        observation = viewModelScope.launch {
            repository.observe()
                .catch {
                    state.update { it.copy(loading = false, error = "一覧を読み込めませんでした。") }
                }
                .collect { rows ->
                    val documents = rows.map { row ->
                        IncomingIntelligenceDocument(
                            id = row.id,
                            title = row.title,
                            updatedAtLabel = format(row.updatedAt),
                            isNew = row.isNew,
                            isFavorite = row.isFavorite,
                            memo = row.memo,
                        )
                    }
                    state.update {
                        it.copy(
                            documents = documents,
                            lastImported = rows.maxOfOrNull { row -> row.createdAt }?.let(::format),
                            loading = false,
                            error = null,
                        )
                    }
                }
        }
    }

    fun filter(favoritesOnly: Boolean) {
        state.update { it.copy(favoritesOnly = favoritesOnly) }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch {
            try {
                repository.toggleFavorite(id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                state.update { it.copy(error = "お気に入りを更新できませんでした。") }
            }
        }
    }

    private fun format(time: Long) = Instant.ofEpochMilli(time)
        .atZone(ZoneId.systemDefault())
        .format(formatter)
}

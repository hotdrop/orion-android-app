package jp.hotdrop.orion.ui.incoming

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 新着が絞り込みで隠れないよう、取り込み時にALLへ戻す。 */
@Composable
fun IncomingIntelligenceRoute(
    onImport: () -> Unit,
    onRead: (String) -> Unit,
    viewModel: IncomingIntelligenceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    IncomingIntelligenceScreen(
        uiState = state,
        onImport = {
            viewModel.filter(favoritesOnly = false)
            onImport()
        },
        onOpenDocument = { onRead(it.id) },
        onRetry = viewModel::observe,
        onToggleFavorite = viewModel::toggleFavorite,
        onFavoritesOnlyChanged = viewModel::filter,
    )
}

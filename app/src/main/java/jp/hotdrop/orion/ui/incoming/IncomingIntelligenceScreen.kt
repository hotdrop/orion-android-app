package jp.hotdrop.orion.ui.incoming

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import jp.hotdrop.orion.model.IncomingIntelligenceDocument
import jp.hotdrop.orion.ui.incoming.components.IncomingIntelligenceDocumentCard
import jp.hotdrop.orion.ui.incoming.components.IncomingIntelligenceHeader
import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceUiState
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionCyanMuted
import jp.hotdrop.orion.ui.theme.OrionDeepNavy
import jp.hotdrop.orion.ui.theme.OrionPanelElevated
import jp.hotdrop.orion.ui.theme.OrionTextMuted

@Composable
fun IncomingIntelligenceScreen(
    uiState: IncomingIntelligenceUiState,
    onImport: () -> Unit,
    onRetry: () -> Unit = {},
    onOpenDocument: (IncomingIntelligenceDocument) -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (String) -> Unit = {},
    onFavoritesOnlyChanged: (Boolean) -> Unit = {},
    onEditMemo: (String) -> Unit = {},
) {
    val visibleDocuments = if (uiState.favoritesOnly) {
        uiState.documents.filter { it.isFavorite }
    } else {
        uiState.documents
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OrionDeepNavy)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        IncomingIntelligenceHeader(
            lastImported = uiState.lastImported,
            count = uiState.documents.size,
            unread = uiState.documents.count { it.isNew },
            onImport = onImport,
        )
        Spacer(modifier = Modifier.height(12.dp))
        uiState.error?.let { message ->
            Text(message, color = OrionTextMuted)
            TextButton(onClick = onRetry) { Text("RELOAD") }
        }

        val filterColors = FilterChipDefaults.filterChipColors(
            containerColor = OrionDeepNavy,
            labelColor = OrionTextMuted,
            selectedContainerColor = OrionPanelElevated,
            selectedLabelColor = OrionCyan,
        )
        val filterShape = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilterChip(
                selected = !uiState.favoritesOnly,
                onClick = { onFavoritesOnlyChanged(false) },
                label = { Text("ALL") },
                colors = filterColors,
                shape = filterShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!uiState.favoritesOnly) OrionCyan else OrionCyanMuted
                ),
            )
            FilterChip(
                selected = uiState.favoritesOnly,
                onClick = { onFavoritesOnlyChanged(true) },
                label = { Text("MARK") },
                colors = filterColors,
                shape = filterShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (uiState.favoritesOnly) OrionCyan else OrionCyanMuted
                ),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        when {
            uiState.loading -> Text("LOADING…", color = OrionTextMuted)
            uiState.error != null && uiState.documents.isEmpty() -> Unit
            uiState.favoritesOnly && visibleDocuments.isEmpty() ->
                Text("お気に入りはありません。", color = OrionTextMuted)
            uiState.documents.isEmpty() ->
                Text("IMPORT からMarkdownを貼り付けてください。", color = OrionTextMuted)
            else -> IncomingIntelligenceDocumentList(
                documents = visibleDocuments,
                onToggleFavorite = onToggleFavorite,
                onEditMemo = onEditMemo,
                onOpenDocument = onOpenDocument,
            )
        }
    }
}

@Composable
private fun IncomingIntelligenceDocumentList(
    documents: List<IncomingIntelligenceDocument>,
    onOpenDocument: (IncomingIntelligenceDocument) -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (String) -> Unit = {},
    onEditMemo: (String) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            items = documents,
            key = IncomingIntelligenceDocument::id,
        ) { document ->
            val isVisible by remember(listState, document.id) {
                derivedStateOf {
                    listState.layoutInfo.visibleItemsInfo.any { it.key == document.id }
                }
            }
            IncomingIntelligenceDocumentCard(
                playbackEnabled = isVisible && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                title = document.title,
                updatedAtLabel = document.updatedAtLabel,
                isFavorite = document.isFavorite,
                memo = document.memo,
                onToggleFavorite = { onToggleFavorite(document.id) },
                onEditMemo = { onEditMemo(document.id) },
                isNew = document.isNew,
                onClick = { onOpenDocument(document) },
            )
        }
    }
}

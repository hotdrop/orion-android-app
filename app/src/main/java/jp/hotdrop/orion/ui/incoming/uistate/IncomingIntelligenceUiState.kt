package jp.hotdrop.orion.ui.incoming.uistate

import jp.hotdrop.orion.model.IncomingIntelligenceDocument

data class IncomingIntelligenceUiState(
    val documents: List<IncomingIntelligenceDocument> = emptyList(),
    val favoritesOnly: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
    val lastImported: String? = null,
)

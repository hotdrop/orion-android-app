package jp.hotdrop.orion.model

import androidx.compose.runtime.Immutable

@Immutable
data class IncomingIntelligenceDocument(
    val id: String,
    val title: String,
    val updatedAtLabel: String,
    val isNew: Boolean,
    val isFavorite: Boolean = false,
    val memo: String = "",
)
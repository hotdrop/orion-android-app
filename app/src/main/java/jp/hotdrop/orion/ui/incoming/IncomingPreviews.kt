package jp.hotdrop.orion.ui.incoming

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import jp.hotdrop.orion.model.IncomingIntelligenceDocument
import jp.hotdrop.orion.model.parseReport
import jp.hotdrop.orion.ui.incoming.memo.IncomingMemoScreen
import jp.hotdrop.orion.ui.incoming.memo.uistate.IncomingMemoUiState
import jp.hotdrop.orion.ui.incoming.report.ReportDialog
import jp.hotdrop.orion.ui.incoming.report.ReportScreen
import jp.hotdrop.orion.ui.incoming.report.ReportState
import jp.hotdrop.orion.ui.incoming.uistate.IncomingIntelligenceUiState
import jp.hotdrop.orion.ui.theme.OrionTheme

private val example = """
    # Android / Kotlin Weekly
    ## 1. Compose
    - **状態管理**と *描画性能* の関係
    > 何を測定するか？
    [原文を読む](https://example.com)
    | 項目 | 結果 |
    | --- | --- |
    | 描画時間 | 12ms |
    ```kotlin
    val state = remember { mutableStateOf(false) }
    ```
""".trimIndent()

class IncomingPreviewStates : PreviewParameterProvider<IncomingIntelligenceUiState> {
    private val empty = IncomingIntelligenceUiState(loading = false)
    private val report = IncomingIntelligenceDocument(
        id = "1",
        title = "Android / Kotlin Weekly",
        updatedAtLabel = "12/28 09:00",
        isNew = true,
    )
    private val list = empty.copy(
        documents = listOf(
            report,
            report.copy(id = "2", isNew = false, isFavorite = true, memo = "描画時間を確認する。"),
        ),
        lastImported = report.updatedAtLabel,
    )
    override val values = sequenceOf(
        IncomingIntelligenceUiState(),
        empty,
        empty.copy(error = "一覧を読み込めませんでした。"),
        list,
        list.copy(favoritesOnly = true),
        list.copy(error = "お気に入りを更新できませんでした。"),
        list.copy(documents = listOf(report), favoritesOnly = true),
    )
}

class ReportPreviewStates : PreviewParameterProvider<ReportState> {
    private val editor = ReportState(editing = true, source = example)
    private val reader = ReportState(source = example, blocks = parseReport(example))
    override val values = sequenceOf(
        ReportState(loading = true),
        ReportState(error = "本文を読み込めませんでした。"),
        ReportState(editing = true),
        editor,
        editor.copy(source = example.repeat(20)),
        editor.copy(busy = true),
        editor.copy(error = "保存できませんでした。入力を保持しています。"),
        editor.copy(dialog = ReportDialog.Discard),
        reader,
        reader.copy(dialog = ReportDialog.Delete),
        reader.copy(busy = true),
        reader.copy(error = "削除できませんでした。"),
    )
}

class MemoPreviewStates : PreviewParameterProvider<IncomingMemoUiState> {
    private val editor = IncomingMemoUiState(title = "Weekly", isLoading = false, canSave = true)
    override val values = sequenceOf(
        IncomingMemoUiState(),
        editor,
        editor.copy(canSave = false, error = "資料が見つかりません。"),
        editor.copy(memo = "メモ", error = "保存できませんでした。"),
        editor.copy(memo = "メモ", showDiscard = true),
    )
}

@Preview
@Composable
private fun IncomingPreview(@PreviewParameter(IncomingPreviewStates::class) state: IncomingIntelligenceUiState) {
    OrionTheme {
        IncomingIntelligenceScreen(
            uiState = state,
            onImport = {},
            onOpenDocument = {},
        )
    }
}

@Preview
@Composable
private fun ReportPreview(@PreviewParameter(ReportPreviewStates::class) state: ReportState) {
    OrionTheme {
        Surface {
            ReportScreen(
                state = state,
                onChange = {},
                onSave = {},
                onEdit = {},
                onDelete = {},
                onConfirm = {},
                onDismiss = {},
                onRetry = {},
                onLink = {},
            )
        }
    }
}

@Preview
@Composable
private fun MemoPreview(@PreviewParameter(MemoPreviewStates::class) state: IncomingMemoUiState) {
    OrionTheme {
        IncomingMemoScreen(
            state = state,
            onMemoChanged = {},
            onSave = {},
            onRetry = {},
            onDismissDiscard = {},
            onConfirmDiscard = {},
        )
    }
}

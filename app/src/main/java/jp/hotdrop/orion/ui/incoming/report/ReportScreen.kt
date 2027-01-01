package jp.hotdrop.orion.ui.incoming.report

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import jp.hotdrop.orion.ui.avatar.trackAvatarInput
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionError

/**
 * 入力欄だけをスクロールさせ、長文やキーボード表示中も保存操作を残す。
 */
@Composable
internal fun ReportScreen(
    state: ReportState,
    onChange: (String) -> Unit,
    onOpenFile: () -> Unit,
    onSave: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLink: (String) -> Unit,
) {
    val shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        state.error?.let { Text(it, color = OrionError) }
        when {
            state.loading -> CircularProgressIndicator(color = OrionCyan)
            state.editing -> {
                OutlinedTextField(
                    value = state.source,
                    onValueChange = trackAvatarInput(onChange),
                    label = { Text("MARKDOWN") },
                    placeholder = { Text("レポートの原文を貼り付けてください") },
                    readOnly = state.busy,
                    textStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    shape = shape,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.creating) {
                        TextButton(
                            onClick = onOpenFile,
                            enabled = !state.busy,
                            shape = shape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (state.importing) "READING…" else "OPEN FILE")
                        }
                    }
                    TextButton(
                        onClick = onSave,
                        enabled = !state.busy && state.source.isNotBlank(),
                        border = BorderStroke(1.dp, OrionCyan),
                        shape = shape,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (state.busy && !state.importing) "SAVING…" else "SAVE")
                    }
                }
            }
            state.blocks.isEmpty() -> TextButton(onClick = onRetry) { Text("RETRY") }
            else -> {
                ReportBody(
                    blocks = state.blocks,
                    onLink = onLink,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onDelete, enabled = !state.busy) {
                        Text(if (state.busy) "DELETING…" else "DELETE", color = OrionError)
                    }
                    TextButton(
                        onClick = onEdit,
                        enabled = !state.busy,
                        shape = shape,
                        border = BorderStroke(1.dp, OrionCyan),
                    ) {
                        Text("EDIT SOURCE", color = OrionCyan)
                    }
                }
            }
        }
    }
    state.dialog?.let { dialog ->
        val title = when (dialog) {
            ReportDialog.Delete -> "資料を削除しますか？"
            ReportDialog.Discard -> "変更を破棄しますか？"
            is ReportDialog.Replace -> "入力中の本文を置き換えますか？"
        }
        val action = when (dialog) {
            ReportDialog.Delete -> "削除"
            ReportDialog.Discard -> "破棄"
            is ReportDialog.Replace -> "置き換える"
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Text(if (dialog == ReportDialog.Delete) "原文とお気に入りを削除します。元に戻せません。" else "未保存の入力は失われます。")
            },
            confirmButton = {
                TextButton(onClick = onConfirm) { Text(action) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("キャンセル") }
            },
        )
    }
}

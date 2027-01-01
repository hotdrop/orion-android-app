package jp.hotdrop.orion.ui.incoming.report

import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.hotdrop.orion.data.readReportFile
import jp.hotdrop.orion.model.isReportLink

/**
 * RETURNとシステムバックで共通の破棄判定を通す。
 */
@Composable
fun ReportRoute(
    onClose: () -> Unit,
    viewModel: ReportViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.applicationContext.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importFile { readReportFile(resolver, uri) }
        }
    }
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) {
        viewModel.closed.collect { onClose() }
    }
    ReportScreen(
        state = state,
        onChange = viewModel::change,
        onOpenFile = {
            try {
                picker.launch(arrayOf("text/markdown", "text/x-markdown", "text/plain", "application/octet-stream"))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "ファイル選択画面がありません。", Toast.LENGTH_SHORT).show()
            } catch (_: SecurityException) {
                Log.w("ReportRoute", "Document picker access denied")
                Toast.makeText(context, "ファイル選択画面を開けませんでした。", Toast.LENGTH_SHORT).show()
            }
        },
        onSave = viewModel::save,
        onEdit = viewModel::edit,
        onDelete = viewModel::askDelete,
        onConfirm = viewModel::confirm,
        onDismiss = viewModel::dismiss,
        onRetry = viewModel::load,
        onLink = { url ->
            if (isReportLink(url)) {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "リンクを開けるアプリがありません。", Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, "リンクを開けませんでした。", Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}

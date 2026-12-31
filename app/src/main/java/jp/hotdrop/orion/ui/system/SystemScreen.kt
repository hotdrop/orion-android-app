package jp.hotdrop.orion.ui.system

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jp.hotdrop.orion.BuildConfig
import jp.hotdrop.orion.data.llm.AvatarInference
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.data.llm.EngineState
import jp.hotdrop.orion.data.llm.InferenceResult
import jp.hotdrop.orion.data.llm.ModelInfo
import jp.hotdrop.orion.ui.avatar.FusionPanel
import jp.hotdrop.orion.ui.avatar.NeuralState
import jp.hotdrop.orion.ui.theme.OrionAmber
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionCyanMuted
import jp.hotdrop.orion.ui.theme.OrionError
import jp.hotdrop.orion.ui.theme.OrionPanel
import jp.hotdrop.orion.ui.theme.OrionText
import jp.hotdrop.orion.ui.theme.OrionTextMuted
import jp.hotdrop.orion.ui.theme.OrionTheme

/** MIME型が未登録のモデルも選べるようにし、内容の検証は公開前に行う。 */
@Composable
fun SystemRoute(viewModel: SystemViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::install)
    }
    SystemScreen(
        state = state,
        confirmRemoval = confirm,
        onConfirmChange = { confirm = it },
        onSelect = { picker.launch(arrayOf("*/*")) },
        onAction = viewModel::perform,
        onCopyInference = { sample -> copyInference(context, sample) },
        inference = if (BuildConfig.DEBUG) viewModel.inference.collectAsStateWithLifecycle().value else null,
    )
}

/** 記録由来の情報を含むため、コピーの通知に本文をプレビューさせない。 */
private fun copyInference(context: Context, sample: AvatarInference) {
    if (!BuildConfig.DEBUG) return
    val clip = ClipData.newPlainText("ORION Avatar Inference", sample.clipboardText())
    clip.description.extras = PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    try {
        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
        @Suppress("UsePropertyAccessSyntax")
        clipboard.setPrimaryClip(clip)
    } catch (_: RuntimeException) {
        Toast.makeText(context, "推論情報をコピーできませんでした。", Toast.LENGTH_SHORT).show()
    }
}

/** メモリ解放とファイル削除を分離し、失敗時も現在のモデルを表示する。 */
@Composable
private fun SystemScreen(
    state: EngineState,
    confirmRemoval: Boolean,
    onConfirmChange: (Boolean) -> Unit,
    onSelect: () -> Unit,
    onAction: (SystemAction) -> Unit,
    inference: AvatarInference? = null,
    onCopyInference: (AvatarInference) -> Unit = {},
) {
    val online = state.phase == EnginePhase.ONLINE
    val installed = state.model != null
    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
    Column(
        modifier = Modifier
            // タブに戻ったときは展開先の球体が見える先頭から始める。
            .verticalScroll(remember { ScrollState(0) })
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FusionPanel(active = !confirmRemoval, neural = NeuralState(state))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(OrionPanel, shape)
                .border(1.dp, OrionCyanMuted, shape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("NEURAL ENGINE   /   CPU", color = OrionTextMuted, letterSpacing = 2.sp)
            Text(
                text = state.phase.name,
                fontSize = 26.sp,
                fontFamily = FontFamily.Monospace,
                color = if (state.busy) OrionAmber else OrionCyan,
            )
            if (state.avatarGenerating) Text("AVATAR   /   考え中", color = OrionCyan)
            if (state.phase == EnginePhase.COPYING) {
                Text("${state.copiedBytes / 1_048_576} MiB コピー済み", color = OrionAmber)
            }
            Text(state.model?.name ?: ".litertlm を選択してください", color = OrionText)
            Text("MODEL  ${size(state.model?.bytes ?: 0)}    CACHE  ${size(state.cacheBytes)}", color = OrionTextMuted)
            state.loadMs?.let { Text("LOAD   $it ms", color = OrionCyan) }
            state.diagnostic?.let { result ->
                Text("FIRST   ${result.firstOutputMs} ms    TOTAL   ${result.elapsedMs} ms", color = OrionCyan)
                Text(result.text, color = OrionText)
            }
            state.error?.let { Text(it, color = OrionError) }
        }
        if (state.avatarGenerating) {
            Command("DIAGNOSTICS", onClick = { onAction(SystemAction.DIAGNOSE) })
            Command("UNLOAD", onClick = { onAction(SystemAction.UNLOAD) })
        } else if (state.phase == EnginePhase.GENERATING || state.phase == EnginePhase.COPYING) {
            Command("CANCEL", onClick = { onAction(SystemAction.CANCEL) })
        }
        if (!state.busy) {
            if (installed) {
                if (online) {
                    Command("DIAGNOSTICS", onClick = { onAction(SystemAction.DIAGNOSE) })
                    Command("UNLOAD", onClick = { onAction(SystemAction.UNLOAD) })
                } else {
                    Command("LOAD", onClick = { onAction(SystemAction.LOAD) })
                }
            }
            Text("選択したモデルをアプリ内にコピーします。交換時は新モデルの検証後に旧版を削除します。", color = OrionTextMuted)
            Command(if (installed) "REPLACE MODEL" else "INSTALL MODEL", onClick = onSelect)
            if (online) {
                Text("キャッシュを消去するとモデルもメモリから解放します。", color = OrionTextMuted)
            }
            if (installed || state.cacheBytes > 0) {
                Command("CLEAR CACHE", onClick = { onAction(SystemAction.CLEAR_CACHE) })
            }
            if (installed) {
                Command("REMOVE MODEL", destructive = true, onClick = { onConfirmChange(true) })
            }
        }
        if (BuildConfig.DEBUG) {
            AvatarInferencePanel(sample = inference, onCopy = onCopyInference)
        }
    }
    if (confirmRemoval && installed && !state.busy) {
        AlertDialog(
            onDismissRequest = { onConfirmChange(false) },
            title = { Text("REMOVE MODEL") },
            text = { Text("アプリ内のモデルと推論キャッシュを削除します。元ファイルや記録は残ります。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfirmChange(false)
                        onAction(SystemAction.REMOVE)
                    },
                ) { Text("削除", color = OrionError) }
            },
            dismissButton = {
                TextButton(onClick = { onConfirmChange(false) }) { Text("キャンセル") }
            },
        )
    }
}

private fun size(bytes: Long): String = "%.1f MiB".format(bytes / 1_048_576.0)

@Composable
internal fun Command(label: String, destructive: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = CutCornerShape(8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (destructive) OrionError else OrionCyan),
    ) {
        Text(label, letterSpacing = 2.sp)
    }
}

internal class SystemPreviews : PreviewParameterProvider<Pair<EngineState, Boolean>> {
    private val ready = EngineState(
        phase = EnginePhase.ONLINE,
        model = ModelInfo(name = "gemma-4-E4B-it.litertlm", bytes = 3_486_040_064),
        cacheBytes = 50_000_000,
        loadMs = 3250,
    )
    override val values = sequence {
        for (phase in EnginePhase.entries) {
            val state = when (phase) {
                EnginePhase.OFFLINE, EnginePhase.CHECKING -> EngineState(phase)
                else -> ready.copy(phase = phase)
            }
            yield(state to false)
        }
        yield(EngineState(phase = EnginePhase.COPYING, copiedBytes = 104_857_600) to false)
        yield(EngineState(phase = EnginePhase.OFFLINE, error = "空き容量が不足しています。") to false)
        yield(ready.copy(error = "モデルの検証に失敗しました。") to false)
        yield(ready.copy(diagnostic = InferenceResult("診断結果".repeat(80), 400, 2150)) to false)
        yield(ready.copy(phase = EnginePhase.GENERATING, avatarGenerating = true) to false)
        yield(ready to true)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF030812, heightDp = 800)
@Composable
private fun SystemScreenPreview(@PreviewParameter(SystemPreviews::class) sample: Pair<EngineState, Boolean>) {
    OrionTheme {
        SystemScreen(
            state = sample.first,
            confirmRemoval = sample.second,
            onConfirmChange = {},
            onSelect = {},
            onAction = {},
        )
    }
}

package jp.hotdrop.orion.ui.system

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.hotdrop.orion.data.llm.AvatarInference
import jp.hotdrop.orion.data.llm.InferenceResult
import jp.hotdrop.orion.ui.theme.OrionAmber
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionCyanMuted
import jp.hotdrop.orion.ui.theme.OrionError
import jp.hotdrop.orion.ui.theme.OrionPanel
import jp.hotdrop.orion.ui.theme.OrionText
import jp.hotdrop.orion.ui.theme.OrionTextMuted
import jp.hotdrop.orion.ui.theme.OrionTheme

/** タップ時の一回分を整形する。生の応答は改行や区切り文字も含めて末尾にそのまま残す。 */
internal fun AvatarInference.clipboardText(): String = buildString {
    appendLine("ORION / AVATAR INFERENCE")
    appendLine("STATUS  $status")
    appendLine("REASON  ${reason ?: "—"}")
    appendLine("TRIGGER  $trigger")
    appendLine("MOOD  $mood")
    appendLine("TOPIC  ${topic ?: "—"}")
    appendLine("RETRY  $retry")
    appendLine("FIRST  ${result?.let { "${it.firstOutputMs} ms" } ?: "—"}")
    appendLine("TOTAL  ${result?.let { "${it.elapsedMs} ms" } ?: "—"}")
    appendLine()
    appendLine("[SYSTEM PROMPT]")
    appendLine(system.ifEmpty { "（未作成）" })
    appendLine()
    appendLine("[USER PROMPT]")
    appendLine(prompt.ifEmpty { "（未作成）" })
    appendLine()
    appendLine("[RAW RESPONSE]")
    append(result?.text?.ifEmpty { "（空の応答）" } ?: "（未取得）")
}

/** 診断とは独立したデバッグ表示。プロンプトや応答を保存可能なUI状態には入れない。 */
@Composable
internal fun AvatarInferencePanel(
    sample: AvatarInference?,
    onCopy: (AvatarInference) -> Unit,
    expanded: Boolean = false,
) {
    val shape = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(OrionPanel, shape)
            .border(1.dp, OrionCyanMuted, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("AVATAR INFERENCE", color = OrionTextMuted, letterSpacing = 2.sp)
        if (sample == null) {
            Text("まだ発言用の推論はありません。", color = OrionText)
            return@Column
        }
        val accent = when (sample.status) {
            "ACCEPTED" -> OrionCyan
            "FAILED", "REJECTED" -> OrionError
            else -> OrionAmber
        }
        Text(sample.status, color = accent, fontFamily = FontFamily.Monospace, fontSize = 22.sp)
        sample.reason?.let { Text(it, color = OrionText) }
        Text("TRIGGER  ${sample.trigger}    MOOD  ${sample.mood}", color = OrionText)
        Text("TOPIC  ${sample.topic ?: "—"}    RETRY  ${sample.retry}", color = OrionTextMuted)
        sample.result?.let {
            Text("FIRST  ${it.firstOutputMs} ms    TOTAL  ${it.elapsedMs} ms", color = OrionCyan)
        }
        Command("COPY ALL", onClick = { onCopy(sample) })
        if (sample.system.isNotEmpty()) InferenceField("SYSTEM PROMPT", sample.system, expanded)
        if (sample.prompt.isNotEmpty()) InferenceField("USER PROMPT", sample.prompt, expanded)
        sample.result?.let { InferenceField("RAW RESPONSE", it.text, expanded) }
    }
}

/** 長い指示と応答を別々に開閉する。 */
@Composable
private fun InferenceField(label: String, content: String, expanded: Boolean) {
    var open by remember { mutableStateOf(expanded) }
    Text(
        text = if (open) "−  $label" else "＋  $label",
        color = OrionCyan,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = if (open) "閉じる" else "展開",
            ) { open = !open }
            .padding(vertical = 12.dp),
    )
    if (open) {
        Text(
            text = content.ifBlank { "（空の応答）" },
            color = OrionText,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )
    }
}

internal class InferencePreviews : PreviewParameterProvider<AvatarInference?> {
    override val values = sequence {
        val running = AvatarInference(
            trigger = "RESONANCE",
            mood = "CALM",
            system = "人格と発言の制約",
            prompt = "発言のきっかけと記憶の候補".repeat(5),
        )
        yield(null)
        val preparing = running.copy(trigger = "GREETING", system = "", prompt = "", status = "PREPARING")
        yield(preparing.copy(reason = "記憶の取得"))
        yield(preparing.copy(status = "FAILED", reason = "記憶の取得に失敗（IllegalStateException）"))
        yield(running)
        yield(running.copy(status = "FAILED", reason = "情報取得または推論に失敗"))
        yield(running.copy(status = "CANCELLED", reason = "操作による中止"))
        yield(running.copy(status = "REJECTED", reason = "空の応答", result = InferenceResult("", 0, 230)))
        val ready = running.copy(result = InferenceResult("プレビュー用の応答", 1234, 10300), topic = "RESONANCE")
        yield(ready.copy(status = "PENDING"))
        yield(ready.copy(status = "DISCARDED", reason = "表示期限切れ"))
        yield(ready.copy(status = "DISPLAYING"))
        yield(ready.copy(status = "ACCEPTED", reason = "全文表示", retry = 1))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 360)
@Composable
private fun AvatarInferencePreview(@PreviewParameter(InferencePreviews::class) sample: AvatarInference?) {
    OrionTheme {
        AvatarInferencePanel(
            sample = sample,
            onCopy = {},
            expanded = sample?.status in listOf("ACCEPTED", "REJECTED"),
        )
    }
}

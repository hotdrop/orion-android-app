package jp.hotdrop.orion.ui.incoming.report

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import jp.hotdrop.orion.model.ReportBlock
import jp.hotdrop.orion.model.isReportLink
import jp.hotdrop.orion.ui.avatar.AvatarClearance
import jp.hotdrop.orion.ui.theme.OrionAmber
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionCyanMuted
import jp.hotdrop.orion.ui.theme.OrionPanel
import jp.hotdrop.orion.ui.theme.OrionPanelElevated
import jp.hotdrop.orion.ui.theme.OrionText

/** 原文は実行せず、可視ブロックだけをComposeで描く。画像も外部取得しない。 */
@Composable
internal fun ReportBody(
    blocks: List<ReportBlock>,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        contentPadding = PaddingValues(bottom = AvatarClearance),
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(blocks) { block ->
            SelectionContainer {
                when (block) {
                    is ReportBlock.Heading -> Text(
                        text = remember(block, onLink) { inlineText(block.text, onLink) },
                        modifier = Modifier.padding(top = 10.dp),
                        style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium
                        },
                        color = OrionCyan,
                        fontWeight = FontWeight.Bold,
                    )
                    is ReportBlock.Code -> Text(
                        text = block.text,
                        fontFamily = FontFamily.Monospace,
                        color = OrionAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OrionPanelElevated)
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                    is ReportBlock.Table -> ReportTable(block.rows, onLink)
                    is ReportBlock.Line -> ReportLine(block.text, onLink)
                }
            }
        }
    }
}

private val bullet = Regex("""^(\s*)[-*+]\s+""")

@Composable
private fun ReportLine(source: String, onLink: (String) -> Unit) {
    if (source.trim() in listOf("---", "***", "___")) {
        HorizontalDivider(color = OrionCyanMuted)
        return
    }
    val quote = source.startsWith('>')
    val text = remember(source, onLink) {
        val line = if (quote) source.drop(1).trimStart() else source.replaceFirst(bullet, "$1• ")
        inlineText(line, onLink)
    }
    Text(
        text = text,
        color = if (quote) OrionCyan else OrionText,
        modifier = if (quote) {
            Modifier.fillMaxWidth()
                .background(OrionPanelElevated)
                .padding(12.dp)
        } else {
            Modifier
        },
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun ReportTable(rows: List<List<String>>, onLink: (String) -> Unit) {
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        rows.forEachIndexed { index, row ->
            Row(Modifier.background(if (index == 0) OrionPanelElevated else OrionPanel)) {
                row.forEach { cell ->
                    Text(
                        text = remember(cell, onLink) { inlineText(cell, onLink) },
                        color = if (index == 0) OrionCyan else OrionText,
                        modifier = Modifier
                            .width(176.dp)
                            .padding(10.dp),
                    )
                }
            }
        }
    }
}

private val inlineToken = Regex(
    """`([^`]+)`|!?\[([^\[\]]*)]\(([^\s()]+(?:\([^()]*\)[^\s()]*)?)\)|\*\*([^*]+)\*\*|\*([^*]+)\*""",
)

/**
 * リンクは明示的なタップだけを処理し、不正なURLは原文で表示する。
 */
internal fun inlineText(source: String, onLink: (String) -> Unit) = buildAnnotatedString {
    var start = 0
    for (match in inlineToken.findAll(source)) {
        append(source.substring(start, match.range.first))
        val [code, label, url, bold, italic] = match.destructured
        when {
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = OrionAmber)) {
                append(code)
            }
            match.value.startsWith("!") -> append(label.ifBlank { "[画像]" })
            url.isNotEmpty() && isReportLink(url) -> withLink(LinkAnnotation.Clickable(url) { onLink(url) }) {
                withStyle(SpanStyle(color = OrionCyan, textDecoration = TextDecoration.Underline)) {
                    append(label.ifBlank { url })
                }
            }
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
            else -> append(match.value)
        }
        start = match.range.last + 1
    }
    append(source.substring(start))
}

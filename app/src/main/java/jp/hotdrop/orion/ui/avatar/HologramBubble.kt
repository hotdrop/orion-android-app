package jp.hotdrop.orion.ui.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.ui.theme.OrionDeepNavy
import jp.hotdrop.orion.ui.theme.OrionPanel
import jp.hotdrop.orion.ui.theme.OrionText
import jp.hotdrop.orion.ui.theme.OrionTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 球体の上下で余白の広い側に寄せる。入力欄の下部操作と球体の中心を避ける。 */
@Composable
internal fun HologramBubble(
    line: AvatarLine,
    mood: FusionMood,
    center: Offset,
    diameter: Float,
    footer: Float,
    system: Boolean,
    onDismiss: (tapped: Boolean) -> Unit,
    onSpoken: () -> Unit = {},
    previewLetters: Int = line.text.length,
) {
    val accent = Color(mood.tint)
    val preview = LocalInspectionMode.current
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    var letters by remember(line, scale) {
        mutableIntStateOf(if (preview) previewLetters else if (scale == 0f) line.text.length else 0)
    }
    // 全文がComposeに反映されてから一度だけ通知する。復号中の破棄や倍率変更で二重に残さない。
    var reported by remember(line) { mutableStateOf(false) }
    if (!preview && !reported && letters == line.text.length) {
        LaunchedEffect(line) {
            reported = true
            onSpoken()
        }
    }
    LaunchedEffect(line, scale) {
        if (preview) return@LaunchedEffect
        while (letters < line.text.length) {
            delay((55 * scale).toLong().coerceAtLeast(1L))
            letters = minOf(letters + 2, line.text.length)
        }
        delay(line.displayMs)
        onDismiss(false)
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val bottom = (constraints.maxHeight - footer.roundToInt()).coerceAtLeast(0)
                val margin = minOf(8.dp.roundToPx(), width / 2, bottom / 2)
                val bubble = measurable.measure(
                    constraints.copy(
                        minWidth = 0,
                        minHeight = 0,
                        maxWidth = (width - 2 * margin).coerceAtLeast(0),
                        maxHeight = (bottom - 2 * margin).coerceAtLeast(0),
                    ),
                )
                val gap = diameter / 2f + margin
                val top = when {
                    // 展開時は球体の下端に重ね、直下の気分選択とモデル操作を空けておく。
                    system -> center.y + diameter / 2f - bubble.height - margin
                    center.y > bottom / 2f -> center.y - gap - bubble.height
                    else -> center.y + gap
                }
                val x = (center.x - bubble.width / 2).roundToInt().coerceIn(margin, width - bubble.width - margin)
                val y = top.roundToInt().coerceIn(margin, bottom - bubble.height - margin)
                layout(width, constraints.maxHeight) {
                    bubble.place(x, y)
                }
            }
            .widthIn(max = 268.dp)
            .fillMaxWidth()
            .background(OrionPanel, shape)
            .border(1.dp, accent.copy(alpha = 0.82f), shape)
            .pointerInput(line) {
                detectTapGestures { onDismiss(true) }
            }
            .clearAndSetSemantics {
                contentDescription = "ORION、${line.text}"
                liveRegion = LiveRegionMode.Polite
                onClick(label = "吹き出しを閉じる") {
                    onDismiss(true)
                    true
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "◆ ORION",
                modifier = Modifier.weight(1f),
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
            )
            Text(text = "×", color = OrionText, fontSize = 16.sp)
        }
        // 全文を一度組んでから未確定部分だけを覆い、復号中の改行と読み上げを固定する。
        var bounds by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = line.text,
            style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
            color = OrionText,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            onTextLayout = { bounds = it },
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .drawWithContent {
                    drawContent()
                    val result = bounds ?: return@drawWithContent
                    for (index in letters until line.text.length) {
                        val box = result.getBoundingBox(index)
                        drawRect(OrionPanel, box.topLeft, box.size)
                        val noise = (index * 7 + letters * 3) % 11
                        drawRect(
                            color = accent,
                            topLeft = Offset(box.left, box.top + box.height * (0.25f + noise * 0.03f)),
                            size = Size(box.width * 0.82f, box.height * 0.24f),
                            alpha = 0.3f + noise * 0.05f,
                        )
                    }
                },
        )
    }
}

@Preview(widthDp = 360, heightDp = 240)
@Composable
private fun DecodingGreetingPreview() {
    OrionTheme {
        Box(Modifier.fillMaxSize().background(OrionDeepNavy)) {
            HologramBubble(
                line = AvatarLine("プレビュー用の挨拶を復号しています。", 0L),
                mood = FusionMood.CURIOUS,
                center = Offset(820f, 600f),
                diameter = 280f,
                footer = 0f,
                system = false,
                onDismiss = {},
                previewLetters = 8,
            )
        }
    }
}

@Preview(widthDp = 320, heightDp = 320, fontScale = 1.5f)
@Composable
private fun FullReplyPreview() {
    OrionTheme {
        Box(Modifier.fillMaxSize().background(OrionDeepNavy)) {
            HologramBubble(
                line = AvatarLine("プレビュー用の発言を表示しています。", 0L),
                mood = FusionMood.CALM,
                center = Offset(100f, 90f),
                diameter = 280f,
                footer = 0f,
                system = false,
                onDismiss = {},
            )
        }
    }
}

@Preview(widthDp = 360, heightDp = 640)
@Preview(widthDp = 320, heightDp = 280, fontScale = 1.5f)
@Composable
private fun LongReplyPreview() {
    OrionTheme {
        Box(Modifier.fillMaxSize().background(OrionDeepNavy)) {
            HologramBubble(
                line = AvatarLine("長い発言の折り返しとスクロールを確認します。".repeat(7).take(140), 0L),
                mood = FusionMood.CALM,
                center = Offset(500f, 100f),
                diameter = 280f,
                footer = 0f,
                system = false,
                onDismiss = {},
            )
        }
    }
}

package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.ui.theme.OrionCyan
import jp.hotdrop.orion.ui.theme.OrionCyanMuted
import jp.hotdrop.orion.ui.theme.OrionDeepNavy
import jp.hotdrop.orion.ui.theme.OrionText
import jp.hotdrop.orion.ui.theme.OrionTheme

/** SYSTEM内の造形確認用。選択はエンジンの稼働状態やユーザーの記録に影響しない。 */
@Composable
internal fun FusionPanel(active: Boolean, neural: NeuralState = NeuralState()) {
    val stage = LocalAvatarStage.current
    var previewMood by rememberSaveable { mutableStateOf(FusionMood.NORMAL) }
    val mood = stage?.mood ?: previewMood
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val orb = Modifier.size(320.dp)
        if (stage == null) {
            FusionOrb(mood = mood, active = active, modifier = orb, neural = neural)
        } else {
            // スクロールする枠だけを配置し、実際の描画は通常画面と同じ球体に任せる。
            SideEffect { stage.active = active }
            val input = if (stage.unlocked && active && LocalWindowInfo.current.isWindowFocused) {
                Modifier.avatarTouch(stage.touch)
            } else {
                Modifier
            }
            Spacer(
                modifier = orb.then(input).onGloballyPositioned {
                    stage.frame = Rect(it.positionInRoot(), it.size.toSize())
                },
            )
        }
        MoodSelector(
            selected = mood,
            onSelect = {
                if (stage == null) {
                    previewMood = it
                } else {
                    stage.onEvent(AvatarEvent.Select(it))
                }
            },
        )
    }
}

/** 2段の並びは感情の原画と同じ。選択中は色に加えて枠と印でも示す。 */
@Composable
private fun MoodSelector(selected: FusionMood, onSelect: (FusionMood) -> Unit) {
    val shape = CutCornerShape(6.dp)
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (group in FusionMood.entries.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (mood in group) {
                    val current = selected == mood
                    val tint = Color(mood.tint)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .background(tint.copy(alpha = if (current) 0.16f else 0.03f), shape)
                            .border(1.dp, if (current) tint else OrionCyanMuted, shape)
                            .selectable(
                                selected = current,
                                role = Role.RadioButton,
                                onClick = { onSelect(mood) },
                            )
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (current) "◆ ${mood.label}" else mood.label,
                            color = OrionText,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}

/** 画面外や非アクティブ時はフレーム要求を止め、復帰時に停止中の時間を加算しない。 */
@Composable
internal fun FusionOrb(
    mood: FusionMood,
    active: Boolean,
    modifier: Modifier = Modifier,
    previewProgress: Float = 1f,
    touch: AvatarTouch? = null,
    previewGesture: Gesture = Gesture.STILL,
    neural: NeuralState = NeuralState(),
    pulse: NeuralPulse? = null,
    play: NeuralPlay = NeuralPlay.CHASE,
) {
    val renderer = remember { FusionRenderer() }
    val owner = LocalLifecycleOwner.current
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    var visible by remember { mutableStateOf(false) }
    var time by remember { mutableFloatStateOf(0f) }
    val preview = LocalInspectionMode.current
    val running = active && visible && scale > 0f && !preview
    LaunchedEffect(owner, running, scale) {
        if (!running) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    time += (now - last).coerceAtMost(64_000_000L) / 1_000_000_000f / scale
                    last = now
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
            .semantics { contentDescription = "ORION、${mood.label}${neural.description}" }
            .graphicsLayer(),
    ) {
        // 時刻の読み取りを描画に限定し、モデル管理画面の再構成を避ける。
        drawIntoCanvas { canvas ->
            val gesture = touch?.gesture ?: previewGesture
            val elapsed = when {
                touch == null && gesture == Gesture.PLAY -> 980L
                touch == null -> if (gesture == Gesture.HOLD) 1_050L else 320L
                !running -> if (gesture == Gesture.HOLD) 800L else 320L
                else -> SystemClock.uptimeMillis() - touch.started
            }
            renderer.draw(
                canvas = canvas.nativeCanvas,
                width = size.width,
                height = size.height,
                mood = mood,
                time = time,
                fixedProgress = if (running) null else previewProgress,
                gesture = gesture,
                elapsed = elapsed,
                neural = neural,
                play = play,
                pulse = pulse?.operation,
                pulseProgress = when {
                    pulse == null -> 1f
                    preview -> 0.38f
                    running -> pulse.progress(SystemClock.uptimeMillis(), neural)
                    else -> 1f
                },
                compact = size.minDimension < 180.dp.toPx(),
            )
        }
    }
}

internal class FusionPreviews : PreviewParameterProvider<Float> {
    override val values = sequenceOf(1f, 0.5f, 0.8f)
}

/** 完成時と通常からの遷移途中を、同一の縮尺と並びで比較する。 */
@Preview(showBackground = true, widthDp = 420)
@Composable
private fun FusionGridPreview(@PreviewParameter(FusionPreviews::class) progress: Float) {
    OrionTheme {
        Column(Modifier.background(OrionDeepNavy)) {
            for (diameter in listOf(140.dp, AvatarDiameter)) {
                for (group in FusionMood.entries.chunked(3)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (mood in group) {
                            FusionOrb(
                                mood = mood,
                                active = false,
                                modifier = Modifier.size(diameter),
                                previewProgress = progress,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 360)
@Composable
private fun FusionPanelPreview() {
    OrionTheme {
        FusionPanel(active = false)
    }
}

/** 共鳴中と完了時、タップや自発的な反応を同じサイズで見比べる。 */
@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 360)
@Composable
private fun FusionTouchPreview() {
    OrionTheme {
        Column {
            for (row in Gesture.entries.chunked(3)) {
                Row {
                    for (gesture in row) {
                        FusionOrb(
                            mood = if (gesture == Gesture.HOLD) FusionMood.UNEASY else FusionMood.CALM,
                            active = false,
                            modifier = Modifier.size(120.dp),
                            previewGesture = gesture,
                        )
                    }
                }
            }
        }
    }
}

/** 全処理、失敗後の復帰先、共鳴とONLINE限定の仕草を大小で比較する。 */
internal data class NeuralSample(
    val state: NeuralState,
    val gesture: Gesture = Gesture.STILL,
    val play: NeuralPlay = NeuralPlay.CHASE,
    val pulse: EnginePhase? = null,
)

internal class NeuralPreviews : PreviewParameterProvider<NeuralSample> {
    override val values = sequence {
        for (phase in EnginePhase.entries) yield(NeuralSample(NeuralState(phase)))
        for (phase in listOf(EnginePhase.OFFLINE, EnginePhase.STANDBY, EnginePhase.ONLINE)) {
            yield(NeuralSample(NeuralState(phase, warning = true)))
        }
        val online = NeuralState(EnginePhase.ONLINE)
        yield(NeuralSample(online.copy(waiting = true)))
        for (play in NeuralPlay.entries) {
            yield(NeuralSample(online, gesture = Gesture.PLAY, play = play))
        }
        for (gesture in listOf(Gesture.HOLD, Gesture.RELEASE)) {
            yield(NeuralSample(online, gesture = gesture))
            yield(NeuralSample(NeuralState(EnginePhase.GENERATING), gesture = gesture))
        }
        yield(NeuralSample(online, pulse = EnginePhase.LOADING))
        yield(NeuralSample(online, pulse = EnginePhase.GENERATING))
        yield(NeuralSample(NeuralState(EnginePhase.STANDBY), pulse = EnginePhase.RELEASING))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 360)
@Composable
private fun NeuralPreview(@PreviewParameter(NeuralPreviews::class) sample: NeuralSample) {
    OrionTheme {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            for (diameter in listOf(320.dp, AvatarDiameter)) {
                FusionOrb(
                    mood = if (diameter == AvatarDiameter) FusionMood.DEPRESSED else FusionMood.CURIOUS,
                    active = false,
                    modifier = Modifier.size(diameter),
                    previewGesture = sample.gesture,
                    neural = sample.state,
                    pulse = sample.pulse?.let { NeuralPulse(it, 0L) },
                    play = sample.play,
                )
            }
        }
    }
}

/** 推論中の光と軌跡を、気分ごとにSYSTEMと通常の大きさで比較する。 */
@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 960)
@Composable
private fun GatheringPreview() {
    OrionTheme {
        Column {
            for (group in FusionMood.entries.chunked(3)) {
                for (diameter in listOf(320.dp, AvatarDiameter)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        for (mood in group) {
                            FusionOrb(
                                mood = mood,
                                active = false,
                                modifier = Modifier.size(diameter),
                                neural = NeuralState(EnginePhase.GENERATING),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 拡大時は吹き出しが気分の選択欄を覆わないことを確認する。 */
@Preview(widthDp = 360, heightDp = 520, showBackground = true)
@Composable
private fun SystemReplyPreview() {
    OrionTheme {
        Box(Modifier.background(OrionDeepNavy)) {
            FusionPanel(active = false)
            val density = LocalDensity.current
            HologramBubble(
                line = AvatarLine("プレビュー用の発言を表示しています。", 0L),
                mood = FusionMood.NORMAL,
                center = with(density) { Offset(180.dp.toPx(), 160.dp.toPx()) },
                diameter = with(density) { 320.dp.toPx() },
                footer = 0f,
                system = true,
                onDismiss = {},
            )
        }
    }
}

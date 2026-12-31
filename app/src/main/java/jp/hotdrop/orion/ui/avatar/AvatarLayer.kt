package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.ui.theme.OrionTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map

/** SYSTEMのスクロールに追従する表示枠。座標は同じComposeルート内で共有する。 */
internal class AvatarStage(
    val speech: AvatarSpeech? = null,
    val onEvent: (AvatarEvent) -> Unit,
) {
    val touch = AvatarTouch(onEvent)
    var lastActivity by mutableLongStateOf(SystemClock.uptimeMillis())
    var lastInput by mutableLongStateOf(0L)
    var pulse by mutableStateOf<NeuralPulse?>(null)
    var play by mutableStateOf(NeuralPlay.CHASE)
    var unlocked by mutableStateOf(false)
    var frame by mutableStateOf<Rect?>(null)
    var mood by mutableStateOf(FusionMood.NORMAL)
    var active by mutableStateOf(true)
}

internal val LocalAvatarStage = staticCompositionLocalOf<AvatarStage?> { null }
internal val AvatarDiameter = 112.dp
private val AvatarMargin = 8.dp
internal val AvatarClearance = AvatarDiameter + AvatarMargin * 2

/** 認証後の球体を一つだけ描く。入力を受け取るのは通常表示の球体の範囲だけ。 */
@Composable
internal fun AvatarLayer(
    stage: AvatarStage,
    position: AvatarPosition,
    onDrop: (AvatarPosition) -> Unit,
    system: Boolean,
    report: Boolean,
    welcome: Boolean,
    reading: Boolean = report,
    engine: EngineMonitor? = null,
    modifier: Modifier = Modifier,
) {
    val preview = LocalInspectionMode.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val arrival = remember { Animatable(if (welcome && !preview) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (arrival.value < 1f) arrival.animateTo(1f, tween(850))
    }
    val frame = stage.frame
    val expansion by animateFloatAsState(
        targetValue = if (system && frame != null) 1f else 0f,
        animationSpec = tween(480),
        label = "SYSTEM expansion",
    )
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current
    val enabled = window.isWindowFocused && (!system || stage.active)
    val neural = if (engine == null) {
        NeuralState()
    } else {
        val signals = remember(engine) { engine.state.map { NeuralState(it) } }
        val current by signals.collectAsStateWithLifecycle(initialValue = NeuralState(engine.state.value))
        val waiting = stage.speech?.pending?.collectAsStateWithLifecycle()?.value != null
        remember(current, waiting) { current.copy(waiting = waiting) }
    }
    AvatarEffects(
        stage = stage,
        enabled = enabled,
        reading = reading,
        engine = engine,
        neural = neural,
    )
    val windowBottom = window.containerSize.height - WindowInsets.systemBars.getBottom(density)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .clipToBounds()
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val margin = with(density) { AvatarMargin.toPx() }
        val footer = with(density) { if (report) 64.dp.toPx() else 0f }
        val available = minOf(width, height - footer) - margin * 2
        if (available <= 0f) return@BoxWithConstraints
        val diameter = minOf(with(density) { AvatarDiameter.toPx() }, available)
        val travel = Offset(
            x = (width - diameter - margin * 2).coerceAtLeast(0f),
            y = (height - footer - diameter - margin * 2).coerceAtLeast(0f),
        )
        // 保存座標の基準にはIMEや下部ナビで縮む前の高さを使う。隠れるときだけ退避する。
        val fullTravelY = (windowBottom - origin.y - diameter - margin * 2).coerceAtLeast(travel.y)
        val home = Offset(
            x = position.x * travel.x,
            y = position.visibleTop(fullTravel = fullTravelY, available = travel.y),
        )
        val currentHome by rememberUpdatedState(home)
        val currentPosition by rememberUpdatedState(position)
        val commit by rememberUpdatedState(onDrop)
        var drag by remember(travel, system) { mutableStateOf<Offset?>(null) }
        val resting = (drag ?: home) + Offset(margin, margin) + Offset(diameter / 2f, diameter / 2f)
        val center = Offset(width / 2f, height / 2f)
        val destination = frame?.center?.minus(origin) ?: center
        val landing = ((arrival.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
        val location = lerp(lerp(center, resting, landing), destination, expansion)
        val pulse = 1f + 0.65f * (1f - landing)
        val restingSize = (diameter * pulse).coerceAtMost(available)
        val size = restingSize * (1f - expansion) + (frame?.width ?: diameter) * expansion
        val interactive = enabled && !system && expansion == 0f && arrival.value == 1f
        val gestures = if (interactive) {
            Modifier
                .avatarTouch(
                    touch = stage.touch,
                    travel = travel,
                    fullTravelY = fullTravelY,
                    onMove = { delta ->
                        val next = (drag ?: currentHome) + delta
                        drag = Offset(
                            x = next.x.coerceIn(0f, travel.x),
                            y = next.y.coerceIn(0f, travel.y),
                        )
                    },
                    onEnd = { dropped ->
                        val end = drag
                        if (dropped && end != null) {
                            commit(
                                currentPosition.dropped(
                                    left = end.x,
                                    top = end.y,
                                    travelX = travel.x,
                                    travelY = if (travel.y > 0f) fullTravelY else 0f,
                                ),
                            )
                        }
                        drag = null
                    },
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("左右を入れ替える") {
                            onDrop(position.copy(x = if (position.x >= 0.5f) 0f else 1f))
                            true
                        },
                        CustomAccessibilityAction("右下に戻す") {
                            onDrop(AvatarPosition())
                            true
                        },
                    )
                }
        } else {
            Modifier
        }
        FusionOrb(
            mood = stage.mood,
            neural = neural,
            pulse = stage.pulse,
            play = stage.play,
            active = enabled,
            touch = stage.touch,
            modifier = Modifier
                .absoluteOffset {
                    IntOffset(
                        x = (location.x - size / 2f).roundToInt(),
                        y = (location.y - size / 2f).roundToInt(),
                    )
                }
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                .requiredSize(with(density) { size.toDp() })
                .graphicsLayer {
                    val bloom = (arrival.value / 0.3f).coerceAtMost(1f)
                    alpha = bloom
                    scaleX = bloom
                    scaleY = bloom
                }
                .then(gestures),
        )
        if (!preview && enabled && lifecycle == Lifecycle.State.RESUMED &&
            location.y in 0f..height && width > margin * 2
        ) {
            AvatarMessages(
                stage = stage,
                reading = reading,
                system = system,
                center = location,
                diameter = size,
                footer = footer,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF030812, widthDp = 320, heightDp = 220)
@Composable
private fun MovedAvatarPreview() {
    OrionTheme {
        AvatarLayer(
            stage = remember { AvatarStage {}.apply { mood = FusionMood.CURIOUS } },
            position = AvatarPosition(x = 0.15f, y = 0.4f),
            onDrop = {},
            system = false,
            report = true,
            welcome = false,
        )
    }
}

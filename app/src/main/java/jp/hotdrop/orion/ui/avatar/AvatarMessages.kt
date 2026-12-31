package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import jp.hotdrop.orion.model.AvatarEvent
import jp.hotdrop.orion.model.AvatarTopic
import kotlinx.coroutines.delay

/** 入力内容を渡さず、ソフトキーボード・外付けキーボードの編集時刻だけを共有する。 */
@Composable
internal fun trackAvatarInput(onChange: (String) -> Unit): (String) -> Unit {
    val stage = LocalAvatarStage.current
    return { value ->
        stage?.let {
            it.lastInput = SystemClock.uptimeMillis()
            it.lastActivity = it.lastInput
        }
        onChange(value)
    }
}

/** 推論は認証後の前面スコープに任せ、ここでは仕草・入力と表示のタイミングを合わせる。 */
@Composable
internal fun AvatarMessages(
    stage: AvatarStage,
    reading: Boolean,
    system: Boolean,
    center: Offset,
    diameter: Float,
    footer: Float,
) {
    val speech = stage.speech ?: return
    val pending by speech.pending.collectAsState()
    val touch = stage.touch
    val keyboard = WindowInsets.isImeVisible
    val openedAt = remember(keyboard) { SystemClock.uptimeMillis() }
    val lastInput = when {
        keyboard -> maxOf(openedAt, stage.lastInput)
        stage.lastInput > openedAt -> stage.lastInput
        else -> null
    }
    var shown by remember { mutableStateOf<AvatarLine?>(null) }

    DisposableEffect(speech) {
        stage.lastActivity = SystemClock.uptimeMillis()
        onDispose { speech.closed() }
    }

    LaunchedEffect(stage.lastActivity, reading, shown, pending) {
        if (shown != null || pending != null) return@LaunchedEffect
        delay(idleInterval(reading).random())
        if (touch.busy || touch.gesture == Gesture.HOLD) return@LaunchedEffect
        val play = stage.play.takeIf { touch.gesture == Gesture.PLAY }
        speech.request(
            SpeechRequest(
                trigger = if (play == null) AvatarTopic.IDLE else AvatarTopic.PLAY,
                mood = stage.mood,
                play = play,
            ),
        )
        stage.lastActivity = SystemClock.uptimeMillis()
    }

    // タップは連打の判定が終わるまで待つ。開始済みの推論は次の仕草で中断しない。
    LaunchedEffect(touch.started, touch.gesture) {
        val trigger = when (touch.gesture) {
            Gesture.TAP -> AvatarTopic.TAP
            Gesture.FLURRY -> AvatarTopic.FLURRY
            Gesture.RELEASE -> AvatarTopic.RESONANCE
            Gesture.HOLD -> {
                if (shown != null) speech.closed()
                shown = null
                return@LaunchedEffect
            }
            else -> return@LaunchedEffect
        }
        delay(if (trigger == AvatarTopic.RESONANCE) 600L else 450L)
        speech.request(
            SpeechRequest(
                trigger = trigger,
                mood = stage.mood,
                before = speech.beforeResonance.takeIf { trigger == AvatarTopic.RESONANCE },
            ),
        )
    }

    LaunchedEffect(lastInput) {
        if (lastInput != null && shown != null) {
            speech.closed()
            shown = null
        }
    }
    LaunchedEffect(lastInput, pending, touch.gesture == Gesture.HOLD) {
        val line = pending ?: return@LaunchedEffect
        if (touch.gesture == Gesture.HOLD) return@LaunchedEffect
        val ready = line.readyAt(lastInput = lastInput, now = SystemClock.uptimeMillis())
        if (ready == null) return@LaunchedEffect
        delay(ready - SystemClock.uptimeMillis())
        if (speech.accept(line) { stage.mood }) {
            shown = line
            stage.lastActivity = SystemClock.uptimeMillis()
        }
    }
    shown?.let { line ->
        HologramBubble(
            line = line,
            mood = stage.mood,
            center = center,
            diameter = diameter,
            footer = footer,
            system = system,
            onSpoken = {
                speech.spoken()
                stage.onEvent(
                    AvatarEvent.Spoken(
                        topic = line.choice.topic,
                        words = line.text,
                        source = line.choice.source,
                    ),
                )
            },
            onDismiss = { tapped ->
                speech.closed()
                stage.lastActivity = SystemClock.uptimeMillis()
                shown = null
                if (tapped && touch.gesture == Gesture.STILL) {
                    touch.show(Gesture.IDLE)
                }
            },
        )
    }
}

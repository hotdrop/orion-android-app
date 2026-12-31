package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import java.time.LocalTime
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

/**
 * 認証後かつ前面で球体が見える間だけ保持する。保留は最大1件とし、
 * 再表示や復帰で挨拶・保留を再生しない。タイマーは既存の仕草と入力変更を起点にする。
 */
@Composable
internal fun AvatarMessages(
    stage: AvatarStage,
    welcome: Boolean,
    onGreetingStarted: () -> Unit,
    reading: Boolean,
    system: Boolean,
    center: Offset,
    diameter: Float,
    footer: Float,
) {
    val touch = stage.touch
    val keyboard = WindowInsets.isImeVisible
    val openedAt = remember(keyboard) { SystemClock.uptimeMillis() }
    val lastInput = when {
        keyboard -> maxOf(openedAt, stage.lastInput)
        stage.lastInput > openedAt -> stage.lastInput
        else -> null
    }
    var pending by remember { mutableStateOf<AvatarLine?>(null) }
    var shown by remember { mutableStateOf<AvatarLine?>(null) }
    val idleInterval = remember(stage.lastActivity, reading, stage.mood) {
        AvatarLines.interval(stage.mood, reading)
    }

    LaunchedEffect(Unit) {
        stage.lastActivity = SystemClock.uptimeMillis()
        if (welcome) {
            onGreetingStarted()
            val start = SystemClock.uptimeMillis()
            delay(1_050L)
            if (stage.lastActivity <= start && touch.gesture == Gesture.STILL) {
                pending = AvatarLine(
                    text = AvatarLines.greeting(LocalTime.now().hour),
                    created = start,
                    topic = AvatarTopic.GREETING,
                )
            }
        }
    }

    LaunchedEffect(touch.started, touch.gesture) {
        val gesture = touch.gesture
        when (gesture) {
            Gesture.STILL -> return@LaunchedEffect
            Gesture.HOLD -> {
                pending = null
                shown = null
                return@LaunchedEffect
            }
            Gesture.TAP, Gesture.FLURRY -> delay(450L)
            Gesture.RELEASE -> delay(600L)
            Gesture.IDLE, Gesture.PLAY -> {
                delay(gesture.duration * 9 / 10)
                if (SystemClock.uptimeMillis() - stage.lastActivity < idleInterval) return@LaunchedEffect
            }
        }
        val now = SystemClock.uptimeMillis()
        val text = when (gesture) {
            Gesture.TAP -> AvatarLines.reply(stage.mood)
            Gesture.FLURRY -> "ちょ、ちょっと。リングがもつれます……！"
            Gesture.RELEASE -> "……落ち着きました。ありがとうございます。"
            Gesture.PLAY -> AvatarLines.afterPlay(stage.play)
            Gesture.IDLE -> AvatarLines.idle(stage.mood)
        }
        if (shown == null && pending == null) {
            val lifetime = if (gesture == Gesture.IDLE) 300_000L else INPUT_PAUSE_MS
            val topic = when (gesture) {
                Gesture.TAP -> AvatarTopic.TAP
                Gesture.FLURRY -> AvatarTopic.FLURRY
                Gesture.RELEASE -> AvatarTopic.RESONANCE
                Gesture.PLAY -> AvatarTopic.PLAY
                Gesture.IDLE -> AvatarTopic.IDLE
            }
            pending = AvatarLine(
                text = text,
                created = now,
                lifetime = lifetime,
                topic = topic,
            )
        }
    }

    // 入力を再開した瞬間だけ閉じる。無操作で保留を解除した一言は表示したままにする。
    LaunchedEffect(lastInput) {
        if (lastInput != null) shown = null
    }
    LaunchedEffect(lastInput, pending) {
        val line = pending ?: return@LaunchedEffect
        val deadline = line.created + line.lifetime
        val ready = line.readyAt(lastInput = lastInput, now = SystemClock.uptimeMillis())
        delay((ready ?: deadline) - SystemClock.uptimeMillis())
        if (ready != null && pending == line) {
            shown = line
            stage.lastActivity = SystemClock.uptimeMillis()
        }
        pending = null
    }
    shown?.let { line ->
        HologramBubble(
            line = line,
            mood = stage.mood,
            center = center,
            diameter = diameter,
            footer = footer,
            system = system,
            onSpoken = { stage.onEvent(AvatarEvent.Spoken(line.topic, line.text)) },
            onDismiss = { tapped ->
                shown = null
                if (tapped && touch.gesture == Gesture.STILL) {
                    stage.lastActivity = SystemClock.uptimeMillis()
                    touch.show(Gesture.IDLE)
                }
            },
        )
    }
}

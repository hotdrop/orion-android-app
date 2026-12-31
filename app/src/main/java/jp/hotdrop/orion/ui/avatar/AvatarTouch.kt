package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import jp.hotdrop.orion.model.AvatarEvent

internal const val RESONANCE_MS = 1_500L
private const val TAP_LIMIT_MS = 350L
private const val REPEAT_MS = 420L

internal enum class Gesture { STILL, TAP, FLURRY, HOLD, RELEASE, IDLE, PLAY }

internal const val PLAY_MS = 10_000L
private const val REACTION_MS = 900L

/** 遊びは2.5秒の仕草を4回繰り返す。タップや共鳴の余韻は従来の長さを保つ。 */
internal fun Gesture.progress(elapsed: Long): Float = when {
    this != Gesture.PLAY -> (elapsed.toFloat() / REACTION_MS).coerceIn(0f, 1f)
    elapsed >= PLAY_MS -> 1f
    else -> (elapsed % (PLAY_MS / 4)) / (PLAY_MS / 4f)
}

internal val Gesture.duration get() = if (this == Gesture.PLAY) PLAY_MS else REACTION_MS

/** 描画と触覚の共通の起点。進行中の操作は保存せず、完了したイベントだけを通知する。 */
internal class AvatarTouch(private val onEvent: (AvatarEvent) -> Unit) {
    var gesture by mutableStateOf(Gesture.STILL)
        private set
    var started by mutableStateOf(0L)
        private set
    var feedback: (() -> Unit)? = null
    var busy = false
    private var lastTap = 0L
    private var count = 0

    fun show(value: Gesture) {
        started = SystemClock.uptimeMillis()
        gesture = value
    }

    fun tap() {
        val now = SystemClock.uptimeMillis()
        count = if (now - lastTap <= REPEAT_MS) count + 1 else 1
        lastTap = now
        show(if (count > 1) Gesture.FLURRY else Gesture.TAP)
        onEvent(AvatarEvent.Tap(count))
    }

    fun resonate() {
        count = 0
        show(Gesture.RELEASE)
        onEvent(AvatarEvent.Resonate)
        feedback?.invoke()
    }
}

/**
 * 指を置いた瞬間から実時間で計る。通常画面では移動に切り替え、SYSTEMでは
 * スクロールを親へ譲る。一度動き始めた指からはタップも共鳴も発生させない。
 */
internal fun Modifier.avatarTouch(
    touch: AvatarTouch,
    travel: Offset? = null,
    fullTravelY: Float = 0f,
    onMove: ((Offset) -> Unit)? = null,
    onEnd: (Boolean) -> Unit = {},
): Modifier = semantics {
    onClick(label = "触れる") {
        touch.tap()
        true
    }
    onLongClick(label = "共鳴する") {
        touch.resonate()
        true
    }
}.pointerInput(touch, travel, fullTravelY) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture
        touch.busy = true
        var moved = false
        var dropped = false
        try {
            touch.show(Gesture.HOLD)
            // 指を離した場合や別の指が加わった場合には、その場でタイマーを終了する。
            val ended = withTimeoutOrNull(RESONANCE_MS) {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    val distance = change.position - down.position
                    if (distance.getDistance() > viewConfiguration.touchSlop) {
                        if (onMove != null && change.pressed) {
                            moved = true
                            change.consume()
                            onMove(distance)
                        }
                        break
                    }
                    if (!change.pressed) {
                        change.consume()
                        val held = change.uptimeMillis - down.uptimeMillis
                        if (held < TAP_LIMIT_MS) touch.tap()
                        if (held >= RESONANCE_MS) touch.resonate()
                        break
                    }
                }
                true
            }
            if (ended == null) {
                touch.resonate()
            } else if (moved) {
                touch.show(Gesture.STILL)
                dropped = drag(down.id) { change ->
                    onMove?.invoke(change.positionChange())
                    change.consume()
                }
            }
        } finally {
            if (moved) onEnd(dropped)
            if (touch.gesture == Gesture.HOLD) touch.show(Gesture.STILL)
            touch.busy = false
        }
    }
}

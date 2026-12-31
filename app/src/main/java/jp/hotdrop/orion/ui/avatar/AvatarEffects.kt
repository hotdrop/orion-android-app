package jp.hotdrop.orion.ui.avatar

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import jp.hotdrop.orion.R
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.model.AvatarEvent
import kotlin.random.Random
import kotlinx.coroutines.delay

internal val heartbeatTimes = longArrayOf(400L, 540L, 1_030L, 1_170L)

/** 前面かつ認証済みの間だけ、控えめな自発動作と操作のフィードバックを有効にする。 */
@Composable
internal fun AvatarEffects(
    stage: AvatarStage,
    enabled: Boolean,
    engine: EngineMonitor?,
    neural: NeuralState,
) {
    if (!enabled || LocalInspectionMode.current) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val touch = stage.touch
    val view = LocalView.current
    val current by rememberUpdatedState(neural)
    LaunchedEffect(lifecycle, engine, stage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            engine?.completions?.collect { operation ->
                stage.pulse = NeuralPulse(operation, SystemClock.uptimeMillis())
                if (operation == EnginePhase.LOADING) stage.awakening?.invoke()
            }
        }
    }
    LaunchedEffect(lifecycle, stage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            stage.onEvent(AvatarEvent.Resume)
            while (true) {
                delay(Random.nextLong(25_000L, 46_000L))
                if (!touch.busy && touch.gesture == Gesture.STILL) {
                    stage.onEvent(AvatarEvent.Idle(Random.nextInt(100)))
                    if (current.playful) {
                        stage.play = NeuralPlay.entries.random()
                        touch.show(Gesture.PLAY)
                    } else if (current.idleAllowed) {
                        touch.show(Gesture.IDLE)
                    }
                }
            }
        }
    }

    LaunchedEffect(neural.playful) {
        if (!neural.playful && touch.gesture == Gesture.PLAY) touch.show(Gesture.STILL)
    }

    // 同じ仕草の連打でも起点が変われば前の鼓動と終了処理をキャンセルする。
    LaunchedEffect(touch, touch.started, touch.gesture) {
        val start = touch.started
        when (touch.gesture) {
            Gesture.STILL -> Unit
            Gesture.HOLD -> {
                for (beat in heartbeatTimes) {
                    delay(start + beat - SystemClock.uptimeMillis())
                    if (touch.started == start && SystemClock.uptimeMillis() - start - beat < 100L) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            else -> {
                delay(start + touch.gesture.duration - SystemClock.uptimeMillis())
                if (touch.started == start) touch.show(Gesture.STILL)
            }
        }
    }

    DisposableEffect(view, touch) {
        val context = view.context
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pool = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        val sound = pool.load(context, R.raw.resonance, 1)
        val boot = pool.load(context, R.raw.awakening, 1)
        stage.awakening = {
            if (touch.gesture != Gesture.HOLD && touch.gesture != Gesture.RELEASE) {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                    pool.play(boot, 0.42f, 0.42f, 0, 0, 1f)
                }
            }
        }
        touch.feedback = {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            // 読み込み前の完了音は遅延再生しない。サイレントとバイブ時は触覚と光だけ。
            if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                pool.play(sound, 0.45f, 0.45f, 0, 0, 1f)
            }
        }
        onDispose {
            stage.awakening = null
            touch.feedback = null
            pool.release()
            touch.show(Gesture.STILL)
        }
    }
}

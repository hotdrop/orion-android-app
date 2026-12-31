package jp.hotdrop.orion.ui.avatar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.model.FusionMood
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val FusionMood.label: String
    get() = when (this) {
        FusionMood.CALM -> "穏やか"
        FusionMood.NORMAL -> "通常"
        FusionMood.EXCITED -> "上機嫌"
        FusionMood.CURIOUS -> "好奇心"
        FusionMood.UNEASY -> "不安"
        FusionMood.DEPRESSED -> "消沈"
    }

/** 気分ごとの発光色。核から外円まで順に伝わる。 */
internal val FusionMood.tint: Int
    get() = when (this) {
        FusionMood.CALM -> 0xFF31F69A
        FusionMood.NORMAL -> 0xFF35D8FF
        FusionMood.EXCITED -> 0xFF55AEFF
        FusionMood.CURIOUS -> 0xFFFFBA32
        FusionMood.UNEASY -> 0xFFBE71FF
        FusionMood.DEPRESSED -> 0xFFFF485F
    }.toInt()

private const val NAVY = 0xFF030812.toInt()
private const val TURN = (2 * PI).toFloat()
private const val TRANSITION_SECONDS = 1.15f
private const val TICKS = 96

/** 半径100の座標系に球体を投影する。描画用バッファとシェーダーは球体ごとに再利用する。 */
internal class FusionRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val circuit = NeuralRenderer()
    private val waves = FusionWaves()
    private val ticks = FloatArray(TICKS * 4)
    private val segments = FloatArray(TICKS * 4)
    private val halo = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(Color.WHITE, 0x92FFFFFF.toInt(), 0x26FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.12f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val glass = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(NAVY, 0xFF051224.toInt(), 0xFF0B2939.toInt(), 0xFF061324.toInt(), 0xFF286781.toInt()),
        floatArrayOf(0f, 0.68f, 0.88f, 0.96f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val start = FloatArray(FusionMood.entries.size)
    private val weights = FloatArray(start.size)
    private var target = FusionMood.NORMAL
    private var since = -TRANSITION_SECONDS
    private var originTint = target.tint
    private var coreTint = originTint
    private var ringTint = originTint
    private var waveTint = originTint
    private var startRingTint = originTint
    private var startWaveTint = originTint
    private var rimTint = originTint
    private var startRimTint = originTint

    /** 前回の描画結果から補間し、連打でも姿勢を初期値へ飛ばさない。 */
    private fun pose(mood: FusionMood, time: Float, fixedProgress: Float?) {
        if (fixedProgress != null) {
            start.fill(0f)
            start[FusionMood.NORMAL.ordinal] = 1f
            originTint = FusionMood.NORMAL.tint
            startRingTint = originTint
            startWaveTint = originTint
            startRimTint = originTint
            target = mood
            since = time - TRANSITION_SECONDS
        } else if (mood != target) {
            weights.copyInto(start)
            originTint = coreTint
            startRingTint = ringTint
            startWaveTint = waveTint
            startRimTint = rimTint
            target = mood
            since = time
        }
        val progress = fixedProgress ?: ((time - since) / TRANSITION_SECONDS).coerceIn(0f, 1f)
        val eased = smooth(progress)
        for (index in weights.indices) {
            weights[index] = start[index] * (1f - eased) + if (index == mood.ordinal) eased else 0f
        }
        coreTint = ColorUtils.blendARGB(originTint, mood.tint, smooth(progress * 2f))
        ringTint = ColorUtils.blendARGB(startRingTint, mood.tint, smooth((progress - 0.20f) * 2f))
        waveTint = ColorUtils.blendARGB(startWaveTint, mood.tint, smooth((progress - 0.40f) * 2f))
        rimTint = ColorUtils.blendARGB(startRimTint, mood.tint, smooth((progress - 0.6f) * 2.5f))
    }

    private fun smooth(value: Float): Float {
        val x = value.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** 奥の軌道と粒子、核、手前の軌道を順に描き、交差部に奥行きを作る。 */
    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        mood: FusionMood,
        time: Float,
        fixedProgress: Float?,
        gesture: Gesture,
        elapsed: Long,
        neural: NeuralState,
        play: NeuralPlay,
        pulse: EnginePhase?,
        pulseProgress: Float,
        compact: Boolean,
    ) {
        pose(mood, time, fixedProgress)
        val radius = minOf(width, height) / 240f
        val small = minOf(width, height) < 240f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(radius, radius)
        val calm = weights[FusionMood.CALM.ordinal]
        val excited = weights[FusionMood.EXCITED.ordinal]
        val curious = weights[FusionMood.CURIOUS.ordinal]
        val uneasy = weights[FusionMood.UNEASY.ordinal]
        val low = weights[FusionMood.DEPRESSED.ordinal]
        // 呼吸の間隔をゆっくり揺らし、核の膨らみを少し遅れて外円の光が追う。
        val phase = time * 1.6f + 0.38f * sin(time * 0.71f)
        val breath = sin(phase)
        val jitter = uneasy * (sin(9f * time) + sin(13f * time))
        val progress = gesture.progress(elapsed)
        val response = sin(progress * TURN / 2f).coerceAtLeast(0f)
        val charge = if (gesture == Gesture.HOLD) smooth(elapsed.toFloat() / RESONANCE_MS) else 0f
        val release = if (gesture == Gesture.RELEASE) 1f - smooth(progress) else 0f
        val gathering = charge + release
        circuit.update(
            state = neural,
            time = time,
            fixed = fixedProgress != null,
            small = compact,
            tint = rimTint,
            coreTint = coreTint,
            play = if (gesture == Gesture.PLAY) play else null,
            gestureProgress = progress,
            gathering = gathering,
            pulse = pulse,
            pulseProgress = pulseProgress,
        )
        val focus = circuit.focus * (1f - gathering)
        val drift = sin(time * 0.48f) * 7f * (1f - 0.8f * focus)
        val flurry = if (gesture == Gesture.FLURRY) response * sin(progress * TURN * 3f) else 0f
        val reply = when (gesture) {
            Gesture.TAP -> response
            Gesture.FLURRY -> response * 1.4f
            Gesture.IDLE, Gesture.PLAY -> response * 0.55f
            else -> 0f
        }
        val beat = if (gesture == Gesture.HOLD) heartbeat(elapsed) else 0f
        val x = circuit.chaseX + curious * (32f + drift * 0.4f) + jitter + curious * reply * 7f
        val y = circuit.chaseY + 39f * low - 22f * curious +
            breath * (1.4f - focus) - reply * (3f + excited * 7f + low * 5f)
        val spread = 1f - low * 0.93f - calm * 0.91f - curious * 0.87f
        val tilt = (drift * spread - 32f * curious + jitter) * (1f - gathering) +
            flurry * 26f + reply * (10f - calm * 8f - low * 6f - uneasy * 24f)
        val coreRadius = 32f + breath * (1f + calm) - 8f * low - 4f * curious + beat * 4f + reply * 2f
        glow(
            canvas = canvas,
            x = x,
            y = y,
            radius = 105f,
            color = waveTint,
            alpha = (56f + 13f * breath - 22f * low + 96f * gathering + 30f * reply).toInt(),
        )
        for (front in 0..1) {
            for (axis in -1..1) {
                val orbitTilt = axis * (56f + (5f - 4f * focus) * sin(time * 0.6f + axis)) * spread +
                    uneasy * (if (axis == 0) -24f else 32f)
                val angle = tilt + orbitTilt * (1f - gathering - 0.15f * focus) + axis * flurry * 32f
                orbit(
                    canvas = canvas,
                    angle = angle,
                    centerY = low * 40f + (1f - spread) * axis * 10f,
                    a = 94f - gathering * 14f - 5f * axis * axis - low * 10f + excited * 3f,
                    b = 24f + 5f * cos(time * 0.7f + axis) - 9f * low + uneasy * axis * 6f,
                    phase = time * (if (axis == 0) 0.36f else -0.23f) + axis,
                    front = front == 1,
                    small = small,
                )
            }
            if (front == 0) {
                canvas.save()
                canvas.translate(x * gathering, y * gathering)
                val scale = 1f - gathering * 0.64f - focus * 0.13f
                canvas.scale(scale, scale)
                waves.draw(
                    canvas = canvas,
                    weights = weights,
                    time = time,
                    tint = waveTint,
                    small = small,
                )
                canvas.restore()
                core(
                    canvas = canvas,
                    x = x,
                    y = y,
                    radius = coreRadius,
                    reflection = drift + breath * 2f,
                    pulse = 1f + excited * 2.3f + breath * 0.16f - low * 0.35f +
                        reply * (0.65f + calm) + beat + gathering * 1.1f,
                )
            }
        }
        rim(
            canvas = canvas,
            time = time,
            light = 0.83f + 0.09f * sin(phase - 0.8f) + 0.08f * excited - 0.25f * low,
            small = small,
        )
        if (gesture == Gesture.HOLD || gesture == Gesture.RELEASE) {
            paint.color = ColorUtils.blendARGB(coreTint, Color.WHITE, 0.45f)
            paint.alpha = if (gesture == Gesture.HOLD) 240 else (release * 255).toInt()
            paint.strokeWidth = if (small) 4f else 1.6f
            val reach = if (neural.phase == EnginePhase.OFFLINE) 10f else 3f
            val extent = 106f + if (gesture == Gesture.RELEASE) reach * progress else 0f
            val sweep = if (gesture == Gesture.HOLD) 360f * charge else 360f
            canvas.drawArc(-extent, -extent, extent, extent, -90f, sweep, false, paint)
        }
        circuit.draw(
            canvas = canvas,
            x = x,
            y = y,
            gathering = gathering,
            beat = beat,
            release = release,
            time = time,
            fixed = fixedProgress != null,
        )
        canvas.restore()
    }

    /** 触覚と同じ時刻に核を明るくし、次の拍までに光を引く。 */
    private fun heartbeat(elapsed: Long): Float {
        for (beat in heartbeatTimes) {
            val age = elapsed - beat
            if (age in 0L..130L) return 1f - age / 130f
        }
        return 0f
    }

    /** 外円の切れ目を保ち、細い光の強弱だけを円周に沿って移す。 */
    private fun rim(canvas: Canvas, time: Float, light: Float, small: Boolean) {
        val offset = 6f + 4f * sin(time * 0.34f)
        val highlight = ColorUtils.blendARGB(rimTint, Color.WHITE, 0.18f)
        paint.style = Paint.Style.STROKE
        for (arc in 0 until 8) {
            val angle = 45f * arc + offset
            val shine = 0.5f + 0.5f * cos(arc * TURN / 8f - time * 0.86f)
            paint.color = rimTint
            paint.alpha = ((30f + 44f * shine) * light).toInt()
            paint.strokeWidth = 2.2f
            canvas.drawArc(-100f, -100f, 100f, 100f, angle, 28f, false, paint)
            paint.color = highlight
            paint.alpha = ((174f + 81f * shine) * light).toInt()
            paint.strokeWidth = if (small) 1.5f else 0.55f
            canvas.drawArc(-100f, -100f, 100f, 100f, angle, 28f, false, paint)
        }
    }

    /** 回転する目盛りを楕円の手前と奥に振り分け、半周単位でまとめて描く。 */
    private fun orbit(
        canvas: Canvas,
        angle: Float,
        centerY: Float,
        a: Float,
        b: Float,
        phase: Float,
        front: Boolean,
        small: Boolean,
    ) {
        canvas.save()
        canvas.translate(0f, centerY)
        canvas.rotate(angle)
        val startAngle = if (front) 0f else 180f
        paint.style = Paint.Style.STROKE
        paint.color = ringTint
        paint.strokeWidth = 5f
        paint.alpha = if (front) 48 else 15
        canvas.drawArc(-a, -b, a, b, startAngle, 180f, false, paint)
        paint.color = ColorUtils.blendARGB(ringTint, Color.WHITE, if (front) 0.46f else 0f)
        for (edge in -1..1 step 2) {
            val w = a + edge * 2.5f
            val h = b + edge * 2.5f
            paint.strokeWidth = if (small) 1.6f else 0.55f
            paint.alpha = if (front) 225 else 87
            canvas.drawArc(-w, -h, w, h, startAngle, 180f, false, paint)
        }

        var n = 0
        var m = 0
        for (i in 0 until TICKS) {
            val theta = phase + i * TURN / TICKS
            val sy = sin(theta)
            if ((sy >= 0f) != front) continue
            val cx = cos(theta)
            if (i % 16 == 0) {
                segments[m++] = a * cos(theta - 0.045f)
                segments[m++] = b * sin(theta - 0.045f)
                segments[m++] = a * cos(theta + 0.045f)
                segments[m++] = b * sin(theta + 0.045f)
            } else if (!small) {
                val length = if (i % 4 == 0) 3.4f else 1.5f
                ticks[n++] = (a + 2f) * cx
                ticks[n++] = (b + 2f) * sy
                ticks[n++] = (a + 2f - length) * cx
                ticks[n++] = (b + 2f - length) * sy
            }
        }
        paint.strokeWidth = 0.38f
        canvas.drawLines(ticks, 0, n, paint)
        paint.color = ringTint
        paint.alpha = if (front) 64 else 20
        paint.strokeWidth = 6f
        canvas.drawLines(segments, 0, m, paint)
        paint.color = ColorUtils.blendARGB(ringTint, Color.WHITE, 0.55f)
        paint.alpha = if (front) 255 else 104
        paint.strokeWidth = 2.5f
        canvas.drawLines(segments, 0, m, paint)
        canvas.restore()
    }

    /** 透明な核の縁と対角の反射を描く。発光の広がりで呼吸を示す。 */
    private fun core(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        reflection: Float,
        pulse: Float,
    ) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)
        paint.style = Paint.Style.FILL
        paint.shader = glass
        paint.alpha = 242
        canvas.drawCircle(0f, 0f, 1f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = coreTint
        paint.strokeWidth = 0.075f
        paint.alpha = 96
        canvas.drawCircle(0f, 0f, 0.95f, paint)
        paint.strokeWidth = 0.025f
        paint.alpha = 245
        canvas.drawCircle(0f, 0f, 1f, paint)
        canvas.rotate(reflection)
        for (i in 0..1) {
            paint.color = coreTint
            paint.alpha = if (i == 0) 215 else 125
            paint.strokeWidth = 0.08f
            canvas.drawArc(-0.9f, -0.9f, 0.9f, 0.9f, 202f, 45f, false, paint)
            paint.color = Color.WHITE
            paint.alpha = if (i == 0) 245 else 138
            paint.strokeWidth = 0.032f
            canvas.drawArc(-0.91f, -0.91f, 0.91f, 0.91f, 209f, 20f, false, paint)
            canvas.rotate(180f)
        }
        glow(
            canvas = canvas,
            x = 0f,
            y = 0f,
            radius = pulse * 0.67f,
            color = coreTint,
            alpha = 235,
        )
        glow(
            canvas = canvas,
            x = 0f,
            y = 0f,
            radius = pulse * 0.26f,
            color = Color.WHITE,
            alpha = 240,
        )
        paint.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 0.06f * pulse, paint)
        canvas.restore()
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, alpha: Int) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)
        paint.style = Paint.Style.FILL
        paint.shader = halo
        val layer = when (color) {
            Color.WHITE -> 0
            coreTint -> 1
            else -> 2
        }
        if (colors[layer] != color) {
            filters[layer] = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            colors[layer] = color
        }
        paint.colorFilter = filters[layer]
        paint.alpha = alpha
        canvas.drawCircle(0f, 0f, 1f, paint)
        paint.shader = null
        paint.colorFilter = null
        canvas.restore()
    }

    // 補間中の全色を保持せず、核・波・白の各レイヤーで直近の色だけを再利用する。
    private val colors = IntArray(3)
    private val filters = arrayOfNulls<PorterDuffColorFilter>(3)
}

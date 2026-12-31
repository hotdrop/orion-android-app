package jp.hotdrop.orion.ui.avatar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.ColorUtils
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.model.FusionMood
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val WARNING_AMBER = 0xFFFFBA32.toInt()
private const val SEGMENTS = 12
private const val WAVES = 3
private const val RING = 113f
private const val RAD = (PI / 180).toFloat()

/** 既存の球体と同じ半径120の描画枠を使う。停止時は点灯箇所と形だけで状態を示す。 */
internal class NeuralRenderer {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val trails = FloatArray(SEGMENTS * 4)
    private val heads = FloatArray(SEGMENTS * 2)

    // 目盛りの間隔は固定。角度だけCanvasで変えて60本を一括描画する。
    private val ticks = FloatArray(SEGMENTS * 5 * 4).apply {
        var index = 0
        for (segment in 0 until SEGMENTS) {
            for (tick in -2..2) {
                val angle = (segment * 30f + tick * 5f) * RAD
                val end = if (tick == 0) 119f else 116f
                this[index++] = cos(angle) * 114f
                this[index++] = sin(angle) * 114f
                this[index++] = cos(angle) * end
                this[index++] = sin(angle) * end
            }
        }
    }
    private val signal = ColorUtils.blendARGB(FusionMood.NORMAL.tint, Color.WHITE, 0.7f)
    private var phase = EnginePhase.OFFLINE
    private var entered = 0f
    private var previous = 0f
    private var rotation = 0f
    private var age = 0f
    private var warningTime = -10f
    private var warning = false
    private var game: NeuralPlay? = null
    private var action = 0f
    private var progress = 0f
    private var wake = 0f
    private var sleep = 0f
    private var result = 0f
    private var compact = false
    private var coreColor = Color.WHITE
    private var rimColor = Color.WHITE
    var focus = 0f
        private set
    val chaseX get() = if (game == NeuralPlay.CHASE) 9f * action * cos(progress * 360f * RAD) else 0f
    val chaseY get() = if (game == NeuralPlay.CHASE) 9f * action * sin(progress * 360f * RAD) else 0f

    /** 回転角は速度の変更をまたいで積算する。処理の進捗率は推定しない。 */
    fun update(
        state: NeuralState,
        time: Float,
        fixed: Boolean,
        small: Boolean,
        tint: Int,
        coreTint: Int,
        play: NeuralPlay?,
        gestureProgress: Float,
        gathering: Float,
        pulse: EnginePhase?,
        pulseProgress: Float,
    ) {
        if (phase != state.phase) {
            phase = state.phase
            entered = time
        }
        if (!warning && state.warning) warningTime = time
        warning = state.warning
        compact = small
        rimColor = tint
        coreColor = coreTint
        age = if (fixed) 0.85f else time - entered
        game = if (state.playful) play else null
        progress = gestureProgress
        action = sin(progress * PI.toFloat()).coerceAtLeast(0f)
        wake = if (pulse == EnginePhase.LOADING) 1f - pulseProgress else 0f
        sleep = if (pulse == EnginePhase.RELEASING) 1f - pulseProgress else 0f
        result = when {
            pulse == EnginePhase.GENERATING -> 1f - pulseProgress
            state.waiting && phase == EnginePhase.ONLINE -> 0.5f
            else -> 0f
        }
        val dt = (time - previous).coerceIn(0f, 0.1f)
        previous = time
        val target = when (phase) {
            EnginePhase.GENERATING -> 1f
            EnginePhase.LOADING -> 0.65f
            EnginePhase.VERIFYING -> 0.25f
            else -> 0f
        }
        focus += (target - focus) * if (fixed) 1f else minOf(1f, dt * 7f)
        val speed = when (phase) {
            EnginePhase.ONLINE, EnginePhase.GENERATING -> 15f * (1f - gathering * 0.8f) *
                (if (game == NeuralPlay.DOZE) 1f - action else 1f)
            EnginePhase.LOADING -> 48f * ((age - 1.2f) * 2f).coerceIn(0f, 1f)
            EnginePhase.RELEASING -> 15f * (1f - age).coerceAtLeast(0f)
            EnginePhase.STANDBY -> 12f * sleep
            else -> 0f
        }
        rotation = (rotation + dt * speed) % 360f
    }

    /** 核が沈んだり動いたりしても信号の終点を中心に合わせる。 */
    fun draw(
        canvas: Canvas,
        x: Float,
        y: Float,
        gathering: Float,
        beat: Float,
        release: Float,
        time: Float,
        fixed: Boolean,
    ) {
        val alarm = warning && !fixed && time - warningTime < 0.48f
        if (phase != EnginePhase.OFFLINE) {
            ring(canvas)
            if (!alarm) links(canvas, x, y, gathering, beat, release)
        }
        if (warning) {
            pen.style = Paint.Style.FILL
            pen.color = WARNING_AMBER
            if (alarm) pen.alpha = (180 + 75 * cos((time - warningTime) * 1500f * RAD)).toInt()
            canvas.drawCircle(80f, -80f, if (compact) 12f else 9f, pen)
            pen.color = 0xFF030812.toInt()
            pen.strokeWidth = 3f
            canvas.drawLine(80f, -86f, 80f, -79f, pen)
            canvas.drawCircle(80f, -76f, 1.6f, pen)
        }
    }

    private fun ring(canvas: Canvas) {
        pen.style = Paint.Style.STROKE
        pen.color = rimColor
        val breath = sin(age * 72f * RAD)
        val formation = ((age - 0.4f) / 0.8f).coerceIn(0f, 1f)
        val fade = (1f - age / 0.8f).coerceIn(0.12f, 1f)
        for (i in 0 until SEGMENTS) {
            val angle = sourceAngle(i)
            val intensity = when (phase) {
                EnginePhase.OFFLINE, EnginePhase.CHECKING -> 0f
                EnginePhase.COPYING -> if (i % 3 == 0) 0.52f else 0.13f
                EnginePhase.VERIFYING -> if (i % 2 == 0) 0.6f else 0.18f
                EnginePhase.STANDBY -> 0.24f + 0.09f * breath + sleep * 0.48f
                EnginePhase.LOADING -> if (i % 3 == 0 || i < formation * SEGMENTS) 0.8f else 0.11f
                EnginePhase.ONLINE -> 0.7f + 0.3f * wake
                EnginePhase.GENERATING -> 0.78f + 0.12f * sin(age * 3f)
                EnginePhase.RELEASING -> fade * 0.72f
                EnginePhase.CLEARING -> if (i >= age * 10f) 0.65f else 0.1f
                EnginePhase.REMOVING -> 0.6f * fade
            }
            if (intensity == 0f) continue
            val radius = when {
                game == NeuralPlay.TICK && i % 3 == 0 -> RING + action * 5f
                phase == EnginePhase.REMOVING -> RING + (1f - fade) * 5f
                else -> RING
            }
            pen.alpha = (255 * intensity).toInt()
            pen.strokeWidth = if (compact) 2.3f else 1.2f
            val sweep = if (phase == EnginePhase.REMOVING) 22f * fade else 23f
            canvas.drawArc(-radius, -radius, radius, radius, angle - sweep / 2, sweep, false, pen)
        }
        if (!compact && phase != EnginePhase.CHECKING && phase != EnginePhase.REMOVING) {
            pen.strokeWidth = 0.85f
            pen.alpha = when (phase) {
                EnginePhase.STANDBY -> (45 + 16 * breath).toInt()
                EnginePhase.LOADING -> (45 + 90 * formation).toInt()
                EnginePhase.RELEASING, EnginePhase.CLEARING -> (110 * fade).toInt()
                else -> 105
            }
            canvas.save()
            canvas.rotate(rotation)
            canvas.drawLines(ticks, pen)
            canvas.restore()
        }
        pen.color = signal
        pen.strokeWidth = if (compact) 3.5f else 2.2f
        when (phase) {
            EnginePhase.CHECKING -> arc(canvas, age * 150f, 46f)
            EnginePhase.COPYING -> for (i in 0..3) arc(canvas, age * 180f - i * 17f, 13f - i * 2f)
            EnginePhase.VERIFYING -> for (i in 0..1) arc(canvas, scan() + i * 180f - 18f, 36f)
            EnginePhase.ONLINE -> {
                pen.color = rimColor
                val angle = if (game == NeuralPlay.CHASE) progress * 360f else rotation * 2f
                arc(canvas, angle, 7f)
                arc(canvas, angle + 180f, 7f)
            }
            EnginePhase.GENERATING -> {
                pen.color = rimColor
                for (i in 0 until SEGMENTS) {
                    arc(canvas, sourceAngle(i) - 6f, 12f)
                }
            }
            EnginePhase.RELEASING -> arc(canvas, 90f, 120f * fade)
            EnginePhase.CLEARING -> arc(canvas, age * 300f, 25f)
            else -> Unit
        }
        if (wake > 0f) {
            pen.alpha = (wake * 255).toInt()
            canvas.drawCircle(0f, 0f, 76f + 42f * (1f - wake), pen)
        }
    }

    private fun arc(canvas: Canvas, angle: Float, sweep: Float) {
        canvas.drawArc(-RING, -RING, RING, RING, angle, sweep, false, pen)
    }

    private fun scan() = sin(age * 2.5f) * 85f

    private fun sourceAngle(index: Int) = rotation - 90f + index * 360f / SEGMENTS

    private fun links(canvas: Canvas, x: Float, y: Float, gathering: Float, beat: Float, release: Float) {
        val online = phase == EnginePhase.ONLINE || phase == EnginePhase.GENERATING
        val verifying = phase == EnginePhase.VERIFYING
        val thinking = phase == EnginePhase.GENERATING
        val loading = phase == EnginePhase.LOADING
        val shutting = phase == EnginePhase.RELEASING || sleep > 0f
        if (!online && !verifying && !loading && !shutting) return
        val fraction = when {
            wake > 0f -> 1f - wake
            shutting -> if (sleep > 0f) 1f - sleep else age.coerceAtMost(1f)
            result > 0f -> 1f - result
            online && release > 0f -> 1f - release
            online && gathering > 0f -> if (beat > 0f) 1f - beat else gathering
            game == NeuralPlay.PULL -> progress
            verifying -> age * 1.4f % 1f
            thinking -> age * 0.85f % 1f
            loading -> (age - 0.4f).coerceAtLeast(0f) % 1f
            else -> age % 8f
        }
        val count = when {
            wake > 0f -> if (compact) 2 else 6
            gathering > 0f -> 1
            compact -> 1
            verifying || loading || shutting -> 2
            else -> 1
        }
        val outward = wake > 0f || shutting || result > 0f || release > 0f
        val collecting = thinking && gathering == 0f
        val arrival = if (collecting) collectEnergy(canvas, x, y, fraction) else 0f
        if (!collecting && fraction < 1f) {
            for (i in 0 until count) {
                val angle = when {
                    verifying -> scan() + i * 180f
                    thinking -> sourceAngle(i)
                    else -> rotation - 60f + i * 360f / count
                }
                link(
                    canvas = canvas,
                    x = x,
                    y = y,
                    angle = angle * RAD,
                    distance = if (outward) fraction else 1f - fraction,
                    dim = thinking && gathering > 0f,
                )
            }
        }
        val power = when {
            shutting -> 1f - fraction
            verifying -> 0.45f * fraction
            loading -> (age / 1.2f).coerceAtMost(1f)
            else -> 1f
        }
        val pulse = if (thinking) 1f + 3f * arrival else sin(age * 120f * RAD)
        val radius = (4f + pulse + 4f * beat + 5f * release + 12f * wake + 6f * result) * power
        pen.color = if (thinking) coreColor else Color.WHITE
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = if (compact) 1.8f else 1f
        pen.alpha = 175
        canvas.drawCircle(x, y, radius * 1.65f, pen)
        pen.style = Paint.Style.FILL
        pen.alpha = 54
        canvas.drawCircle(x, y, radius * 1.35f, pen)
        pen.alpha = 235
        canvas.drawCircle(x, y, radius * 0.8f, pen)
    }

    /**
     * 直交する4本を一組にして順に核へ送り、到着直後の発光量を返す。
     * 常時12本の線が核を覆わないよう、移動点とその後ろの短い軌跡だけを一括描画する。
     */
    private fun collectEnergy(canvas: Canvas, x: Float, y: Float, fraction: Float): Float {
        var arrival = 0f
        for (i in 0 until SEGMENTS) {
            val travel = (fraction + (i % WAVES).toFloat() / WAVES) % 1f
            arrival = maxOf(arrival, 1f - travel * 6f)
            val angle = sourceAngle(i) * RAD
            val dx = RING * cos(angle) - x
            val dy = RING * sin(angle) - y
            // 核に近づくほど加速する。尾は外周で止め、区画の外へはみ出さない。
            val distance = 1f - travel * (0.55f + 0.45f * travel)
            val tail = minOf(1f, distance + 0.24f)
            val headX = x + dx * distance
            val headY = y + dy * distance
            heads[i * 2] = headX
            heads[i * 2 + 1] = headY
            trails[i * 4] = headX
            trails[i * 4 + 1] = headY
            trails[i * 4 + 2] = x + dx * tail
            trails[i * 4 + 3] = y + dy * tail
        }
        pen.color = coreColor
        pen.strokeWidth = if (compact) 5f else 3f
        pen.alpha = 125
        canvas.drawLines(trails, pen)
        pen.strokeWidth = if (compact) 2.3f else 1.2f
        pen.alpha = 210
        canvas.drawLines(trails, pen)
        pen.strokeCap = Paint.Cap.ROUND
        pen.strokeWidth = if (compact) 7.5f else 5f
        pen.alpha = 255
        canvas.drawPoints(heads, pen)
        pen.strokeCap = Paint.Cap.BUTT
        return arrival
    }

    /** 二次曲線上の移動点を直接計算し、描画中にPathや座標配列を作らない。 */
    private fun link(canvas: Canvas, x: Float, y: Float, angle: Float, distance: Float, dim: Boolean) {
        val endX = RING * cos(angle)
        val endY = RING * sin(angle)
        val midX = (x + endX) / 2f - 18f * sin(angle)
        val midY = (y + endY) / 2f + 18f * cos(angle)
        val u = 1f - distance
        val light = sin(distance * PI.toFloat()).coerceAtLeast(0f)
        pen.color = if (phase == EnginePhase.GENERATING) coreColor else signal
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = if (compact) 1.7f else 0.9f
        pen.alpha = (light * if (dim) 55 else 145).toInt()
        path.rewind()
        path.moveTo(x, y)
        path.quadTo(midX, midY, endX, endY)
        canvas.drawPath(path, pen)
        pen.style = Paint.Style.FILL
        pen.alpha = (light * if (dim) 120 else 255).toInt()
        canvas.drawCircle(
            u * u * x + 2f * u * distance * midX + distance * distance * endX,
            u * u * y + 2f * u * distance * midY + distance * distance * endY,
            if (compact) 3.8f else 2.8f,
            pen,
        )
    }
}

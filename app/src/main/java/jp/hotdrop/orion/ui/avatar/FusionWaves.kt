package jp.hotdrop.orion.ui.avatar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import jp.hotdrop.orion.model.FusionMood
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val COLUMNS = 144
private const val ROWS = 15
private const val TAU = (2 * PI).toFloat()

/** 緯度の異なる粒子列を球面に沿わせ、波の山と手前の粒子に光を集める。 */
internal class FusionWaves {
    // 微粒子は角形の点として一括描画し、点ごとの円の描画を避ける。
    private val paint = Paint()
    private val points = Array(4) { FloatArray(COLUMNS * ROWS * 4) }
    private val counts = IntArray(points.size)
    private val longitude = FloatArray(COLUMNS) { TAU * it / COLUMNS }
    private val horizontal = FloatArray(COLUMNS) { sin(longitude[it]) }
    private val depth = FloatArray(COLUMNS) { cos(longitude[it]) }

    /** 経度ごとに波を一度評価して全行で共有し、明るさ別に一括描画する。 */
    fun draw(canvas: Canvas, weights: FloatArray, time: Float, tint: Int, small: Boolean) {
        val calm = weights[FusionMood.CALM.ordinal]
        val excited = weights[FusionMood.EXCITED.ordinal]
        val curious = weights[FusionMood.CURIOUS.ordinal]
        val uneasy = weights[FusionMood.UNEASY.ordinal]
        val low = weights[FusionMood.DEPRESSED.ordinal]
        val amplitude = 0.17f - calm * 0.1f + excited * 0.08f
        counts.fill(0)
        canvas.save()
        canvas.rotate(-19f * (1f - calm - low) - 13f * curious)
        for (side in -1..1 step 2) {
            for (i in 0 until COLUMNS step if (small) 3 else 1) {
                // 奥側の列を間引き、手前の波頭に粒子を集めても総描画数を抑える。
                val behind = depth[i] < 0f
                if (behind && i % 2 != 0) continue
                val theta = longitude[i]
                val wave = sin(3f * theta + time * 0.84f + side) +
                    0.46f * sin(5f * theta - time * 0.65f)
                val ripple = uneasy * 0.085f * sin(18f * theta + 4f * time)
                val slope = 0.46f + 0.16f * sin(4f * theta + side + time * 0.55f)
                val fold = sin(6f * theta - side * time * 1.12f)
                val base = 0.53f + amplitude * wave + ripple
                val focus = curious * (horizontal[i] + 1f) * 0.5f
                for (row in 0 until ROWS step if (small) 4 else 1) {
                    val line = row.toFloat() / ROWS
                    // 波の両端を固定したまま中間の列を寄せ、光の筋を流す。
                    val band = line - (0.38f + 0.26f * fold) * line * (1f - line)
                    val latitude = side * (base + slope * band)
                    var v = latitude + low * (0.66f - latitude * 0.64f)
                    v *= 1f - focus
                    if (v !in -0.99f..0.99f) continue
                    val x = 96f * horizontal[i] * sqrt(1f - v * v)
                    val bucket = when {
                        behind -> 0
                        row == 0 -> 3
                        row <= 3 -> 2
                        else -> 1
                    }
                    val offset = counts[bucket]
                    points[bucket][offset] = x
                    points[bucket][offset + 1] = 96f * v
                    counts[bucket] += 2
                }
            }
        }
        for (bucket in points.indices) {
            paint.color = if (bucket == 3) ColorUtils.blendARGB(tint, Color.WHITE, 0.5f) else tint
            paint.alpha = when (bucket) {
                0 -> 56
                1 -> 96
                2 -> 164
                else -> 245
            }
            paint.strokeWidth = if (small) 1.9f else 0.65f + 0.17f * bucket
            canvas.drawPoints(points[bucket], 0, counts[bucket], paint)
        }
        paint.color = tint
        paint.strokeWidth = 3.8f
        paint.alpha = 36
        canvas.drawPoints(points[3], 0, counts[3], paint)
        if (curious > 0f) {
            paint.alpha = (curious * 255).toInt()
            canvas.drawCircle(96f, 0f, 2f, paint)
        }
        canvas.restore()
        if (excited > 0f) {
            spray(canvas = canvas, strength = excited, time = time, tint = tint)
        }
    }

    /** 上機嫌のときだけ、外周を越える弧を描いて粒子を放つ。 */
    private fun spray(canvas: Canvas, strength: Float, time: Float, tint: Int) {
        // 波の描画後に同じバッファを再利用し、尾の明度ごとにまとめる。
        counts.fill(0)
        for (i in 0 until 24) {
            val t = (time * 0.65f + i * 0.381966f) % 1f
            val fan = sin(i * 2.4f)
            for (j in 0..6) {
                val tail = t - j * 0.018f
                if (tail < 0f) break
                val bucket = ((1f - t * t) * (4f - j * 0.55f)).toInt().coerceAtMost(3)
                val offset = counts[bucket]
                points[bucket][offset] = fan * tail * 76f
                points[bucket][offset + 1] = -38f - (75f - fan * fan * 26f) * tail * (2f - tail)
                counts[bucket] += 2
            }
        }
        paint.color = tint
        for (bucket in points.indices) {
            paint.strokeWidth = 0.85f + bucket * 0.46f
            paint.alpha = (strength * (30 + 74 * bucket)).toInt()
            canvas.drawPoints(points[bucket], 0, counts[bucket], paint)
        }
    }
}

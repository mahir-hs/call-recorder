package dev.opencallrecorder.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import dev.opencallrecorder.data.Recording
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val PETALS = 28

/** The sound of a call bent into a circle, from the top down both sides, so that it is even like a leaf. Each call has a shape that no other has. Without [bars] it is a plain circle. */
class Bloom(bars: List<Int>) {
    private val reach: FloatArray = if (bars.isEmpty()) FloatArray(PETALS) { 1f } else {
        val loudest = bars.max().coerceAtLeast(12).toFloat()
        val half = PETALS / 2
        val side = FloatArray(half + 1) { i ->
            val from = i * bars.size / (half + 1)
            bars.subList(from, ((i + 1) * bars.size / (half + 1)).coerceIn(from + 1, bars.size)).average().toFloat() / loudest
        }
        val rough = FloatArray(PETALS) { i -> side[minOf(i, PETALS - i)] }
        // Rounded towards its neighbours, so that it is a petal and not a spike. The ends meet.
        val soft = FloatArray(PETALS) { i -> (rough[(i + PETALS - 1) % PETALS] + 2 * rough[i] + rough[(i + 1) % PETALS]) / 4 }
        val low = soft.min()
        val range = soft.max() - low
        FloatArray(PETALS) { if (range < 0.01f) 1f else (soft[it] - low) / range }
    }

    /** Fills [path]. [depth] is how far the quiet moments sink in, [turn] is in radians. */
    fun into(path: Path, middle: Offset, radius: Float, depth: Float, turn: Float) {
        fun point(i: Int): Offset {
            val r = radius * (1 - depth + depth * reach[i % PETALS])
            val angle = turn + 2 * PI.toFloat() * (i % PETALS) / PETALS - PI.toFloat() / 2
            return Offset(middle.x + r * cos(angle), middle.y + r * sin(angle))
        }
        path.rewind()
        val start = (point(PETALS - 1) + point(0)) / 2f
        path.moveTo(start.x, start.y)
        repeat(PETALS) { i ->
            val here = point(i)
            val next = (here + point(i + 1)) / 2f
            path.quadraticTo(here.x, here.y, next.x, next.y)
        }
        path.close()
    }
}

@Composable
fun VoiceMark(recording: Recording, size: Dp, modifier: Modifier = Modifier) =
    VoiceMark(if (recording.voice) null else recording.caller ?: recording.name, recording.bars, recording.symbol, size, modifier, recording.tone)

/** A call or a person: their colour, their initials, and the shape of their voice. */
@Composable
fun VoiceMark(name: String?, bars: List<Int>, @DrawableRes symbol: Int, size: Dp, modifier: Modifier = Modifier, tone: Tone = toneOf(name)) {
    val bloom = remember(bars) { Bloom(bars) }
    val path = remember { Path() }
    val initials = name?.let(::initials).orEmpty()
    Box(
        modifier.size(size).drawBehind {
            bloom.into(path, center, this.size.minDimension / 2, 0.24f, 0f)
            drawPath(path, Brush.linearGradient(listOf(lerp(tone.base, tone.glow, 0.35f), tone.base)))
        },
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isEmpty()) {
            Icon(painterResource(symbol), null, Modifier.size(size * 0.38f), tint = Color.White)
        } else {
            Text(initials, style = MaterialTheme.typography.titleSmall.copy(fontSize = (size.value * 0.3f).sp, lineHeight = (size.value * 0.36f).sp), color = Color.White)
        }
    }
}

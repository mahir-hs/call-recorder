package dev.opencallrecorder.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.audio.Levels
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the wave shows of a recording. [measured] may still be growing; [coarse] fills the rest until then. */
class WaveLevels(private val measured: ByteArray, private val coarse: List<Int>, private val lengthMs: Int) {
    val loudest = maxOf(12, measured.maxOfOrNull { it.toInt() and 0xFF } ?: 0, coarse.maxOrNull() ?: 0)

    /** The loudest moment between two times, in units of [Levels.MS]. */
    fun between(from: Int, to: Int): Int {
        var peak = 0
        for (i in from until to) {
            peak = maxOf(peak, if (i < measured.size) measured[i].toInt() and 0xFF else rough(i))
        }
        return peak
    }

    /** How loud it is around [ms], from 0 to 1. */
    fun near(ms: Int): Float = between((ms / Levels.MS - 1).coerceAtLeast(0), ms / Levels.MS + 2) / loudest.toFloat()

    private fun rough(i: Int): Int = coarse.getOrElse((i.toLong() * Levels.MS * coarse.size / lengthMs).toInt()) { 0 }
}

/** The shortest and longest stretch of sound the wave can show at once, in ms. */
private const val CLOSEST = 1_500f
private const val START = 20_000f

fun firstSpan(lengthMs: Int) = START.coerceAtMost(lengthMs.coerceAtLeast(CLOSEST.toInt()).toFloat())

fun zoomed(span: Float, by: Float, lengthMs: Int) = (span / by).coerceIn(CLOSEST, maxOf(lengthMs.toFloat(), CLOSEST))

private val rulerSteps = intArrayOf(100, 200, 500, 1_000, 2_000, 5_000, 10_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000, 3_600_000)

/**
 * The recording moves under a fixed middle line: drag it to any moment, spread two fingers to look closer.
 * [span] is how many ms fit in the width.
 */
@Composable
fun PreciseWave(
    levels: WaveLevels,
    lengthMs: Int,
    position: Int,
    span: Float,
    tone: Tone,
    marks: List<Int>,
    part: IntRange?,
    grown: Float,
    onZoom: (Float) -> Unit,
    onMove: (Int) -> Unit,
    onMoved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.6f))
    val now by rememberUpdatedState(position)
    val shown by rememberUpdatedState(span)
    val zoom by rememberUpdatedState(onZoom)
    val move by rememberUpdatedState(onMove)
    val moved by rememberUpdatedState(onMoved)

    Canvas(
        modifier.clipToBounds().pointerInput(lengthMs) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var travelled = Offset.Zero
                var holding = false
                var exact = now.toFloat()
                while (true) {
                    val event = awaitPointerEvent()
                    val pan = event.calculatePan()
                    val spread = event.calculateZoom()
                    travelled += pan
                    if (!holding) {
                        val pinching = event.changes.count { it.pressed } > 1
                        // Up and down belongs to the page.
                        if (!pinching && abs(travelled.y) > viewConfiguration.touchSlop && abs(travelled.y) > abs(travelled.x)) return@awaitEachGesture
                        holding = pinching || abs(travelled.x) > viewConfiguration.touchSlop
                        exact = now.toFloat()
                    }
                    if (holding) {
                        if (spread != 1f) zoom(spread)
                        exact = (exact - pan.x * shown / size.width).coerceIn(0f, lengthMs.toFloat())
                        move(exact.roundToInt())
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    if (event.changes.none { it.pressed }) break
                }
                if (!holding) move((now + (down.position.x - size.width / 2f) * shown / size.width).roundToInt().coerceIn(0, lengthMs))
                moved()
            }
        },
    ) {
        val perMs = size.width / span
        val left = position - span / 2
        fun x(ms: Float) = (ms - left) * perMs
        val ruler = 26.dp.toPx()
        val tall = size.height - ruler
        val middle = tall / 2

        if (part != null) {
            drawRect(Color.White.copy(alpha = 0.10f), Offset(x(part.first.toFloat()), 0f), Size((part.last - part.first) * perMs, tall))
        }

        // Each bar always covers the same moments, so the wave does not shimmer while it moves.
        val units = (5.dp.toPx() / perMs / Levels.MS).roundToInt().coerceAtLeast(1)
        val barMs = units * Levels.MS
        val pitch = barMs * perMs
        val thick = (pitch * 0.56f).coerceAtMost(9.dp.toPx())
        val first = (left / barMs).toInt().coerceAtLeast(0)
        val last = ((left + span) / barMs).toInt().coerceAtMost((lengthMs - 1) / barMs)
        for (bar in first..last) {
            val at = (bar + 0.5f) * barMs
            val half = ((middle - thick) * levels.between(bar * units, (bar + 1) * units) / levels.loudest * grown).coerceAtLeast(0.1f)
            val inside = part == null || at.toInt() in part
            val color = if (!inside) Color.White.copy(alpha = 0.14f) else if (at <= position) tone.glow else Color.White.copy(alpha = 0.42f)
            drawLine(color, Offset(x(at), middle - half), Offset(x(at), middle + half), thick, StrokeCap.Round)
        }

        for (mark in marks) {
            val at = x(mark.toFloat())
            if (at !in 0f..size.width) continue
            drawLine(Color.White, Offset(at, 0f), Offset(at, tall), 1.5.dp.toPx())
            drawCircle(Color.White, 4.5.dp.toPx(), Offset(at, 4.5.dp.toPx()))
        }

        val step = rulerSteps.firstOrNull { it * perMs >= 62.dp.toPx() } ?: rulerSteps.last()
        var tick = (left / step).toInt().coerceAtLeast(0) * step
        while (tick <= minOf(left + span, lengthMs.toFloat())) {
            val text = measurer.measure(if (step < 1000) formatPrecise(tick) else formatDuration(tick.toLong()), label)
            drawText(text, topLeft = Offset(x(tick.toFloat()) - text.size.width / 2, size.height - text.size.height))
            tick += step
        }

        drawLine(Color.White, Offset(size.width / 2, 0f), Offset(size.width / 2, tall), 3.dp.toPx(), StrokeCap.Round)
    }
}

package dev.opencallrecorder.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Recording
import java.util.Locale

/** The left and right margin of every screen. */
val Edge = 24.dp

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?) = Icon(painterResource(id), description)

/** A large title, with the way back above it when there is one. */
@Composable
fun ScreenTitle(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    Column(Modifier.statusBarsPadding().fillMaxWidth()) {
        if (onBack != null) {
            IconButton(onClick = onBack, Modifier.padding(start = 12.dp, top = 8.dp)) {
                AppIcon(R.drawable.ic_back, stringResource(R.string.back))
            }
        }
        Row(
            Modifier.padding(start = Edge, end = 12.dp, top = if (onBack == null) 20.dp else 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            actions()
        }
    }

/** A person's initials, or a symbol when nobody is named. */
@Composable
fun Avatar(name: String?, @DrawableRes symbol: Int = R.drawable.ic_person, size: Dp = 48.dp) {
    val tint = if (name == null) MaterialTheme.colorScheme.onSurfaceVariant else avatarTint(name)
    val initials = name?.let(::initials).orEmpty()
    Box(
        Modifier.size(size).background(tint.copy(alpha = 0.13f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (initials.isEmpty()) {
            Icon(painterResource(symbol), null, Modifier.size(size * 0.44f), tint = tint)
        } else {
            Text(initials, style = MaterialTheme.typography.titleSmall, color = tint)
        }
    }
}

@Composable
private fun avatarTint(name: String): Color {
    val tints = if (LocalDark.current) {
        listOf(Color(0xFF9ADBC3), Color(0xFFA9D3F5), Color(0xFFFFA594))
    } else {
        listOf(Brand.Bottle, Color(0xFF1F5B87), Color(0xFFB03A22))
    }
    return tints[name.hashCode().mod(tints.size)]
}

fun initials(name: String): String {
    val words = name.split(' ').filter { it.firstOrNull()?.isLetter() == true }
    return listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.first().uppercase() }
}

/** The sound of a call. Heights are relative to its loudest moment, so quiet calls still have a shape. */
@Composable
fun SoundWave(
    levels: List<Int>,
    bars: Int,
    played: Color,
    modifier: Modifier = Modifier,
    ahead: Color = played,
    progress: Float = 1f,
    playhead: Color? = null,
    grown: Float = 1f,
) {
    val loudest = (levels.maxOrNull() ?: 0).coerceAtLeast(12)
    Canvas(modifier) {
        val step = size.width / bars
        val thick = step * 0.56f
        val middle = size.height / 2
        repeat(bars) { i ->
            val from = i * levels.size / bars
            val to = ((i + 1) * levels.size / bars).coerceAtLeast(from + 1)
            val level = (from until to).maxOfOrNull { levels.getOrElse(it) { 0 } } ?: 0
            val half = ((middle - thick) * level / loudest * grown).coerceAtLeast(0.1f)
            val x = step * (i + 0.5f)
            drawLine(
                if ((i + 0.5f) / bars <= progress) played else ahead,
                Offset(x, middle - half), Offset(x, middle + half), thick, StrokeCap.Round,
            )
        }
        if (playhead != null) {
            val x = (size.width * progress).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
            drawLine(playhead, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** The bars of the app's icon. */
@Composable
fun Mark(modifier: Modifier = Modifier, bars: Color = MaterialTheme.colorScheme.primary) = Canvas(modifier) {
    val step = size.width / 5
    listOf(0.28f, 0.62f, 1f, 0.62f, 0.28f).forEachIndexed { i, tall ->
        val half = (size.height / 2 - step * 0.3f) * tall
        val x = step * (i + 0.5f)
        drawLine(
            if (i == 2) Brand.Red else bars,
            Offset(x, size.height / 2 - half), Offset(x, size.height / 2 + half), step * 0.58f, StrokeCap.Round,
        )
    }
}

@Composable
fun Recording.title(): String = name ?: number ?: when (app) {
    null -> stringResource(R.string.unknown_number)
    "" -> stringResource(R.string.app_call)
    else -> stringResource(R.string.named_app_call, app)
}

/** Which way a SIM call went, or the app of an internet call. */
@Composable
fun Recording.kind(): String = when {
    app == "" -> stringResource(R.string.other_app)
    app != null -> app
    else -> stringResource(if (incoming) R.string.incoming else R.string.outgoing)
}

/** With tenths of a second. */
fun formatPrecise(ms: Int): String = formatDuration(ms.toLong()) + "%c%d".format(
    java.text.DecimalFormatSymbols.getInstance().decimalSeparator, ms / 100 % 10,
)

fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.getDefault(), h, m, s) else "%d:%02d".format(Locale.getDefault(), m, s)
}

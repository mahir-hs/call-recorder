package dev.opencallrecorder.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.opencallrecorder.R
import dev.opencallrecorder.data.Recording
import java.util.Locale

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?) = Icon(painterResource(id), description)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit) = TopAppBar(
    title = { Text(title) },
    navigationIcon = {
        IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.back)) }
    },
)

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

fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.getDefault(), h, m, s) else "%d:%02d".format(Locale.getDefault(), m, s)
}

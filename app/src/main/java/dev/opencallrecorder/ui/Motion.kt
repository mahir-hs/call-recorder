package dev.opencallrecorder.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.opencallrecorder.R

/** Movement in this app is springy: quick to answer a finger, with a small bounce where something arrives. */
object Springs {
    fun <T> quick() = spring<T>(dampingRatio = 0.8f, stiffness = 700f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.62f, stiffness = 380f)
    fun <T> calm() = spring<T>(dampingRatio = 0.9f, stiffness = 260f)
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalFlight = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalStage = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/** Carries this to the thing with the same [key] on the next screen, instead of cutting to it. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.flies(key: String, corner: Dp? = null): Modifier {
    val flight = LocalFlight.current ?: return this
    val stage = LocalStage.current ?: return this
    return with(flight) {
        val state = rememberSharedContentState(key)
        val moves = BoundsTransform { _, _ -> Springs.calm() }
        if (corner == null) {
            sharedElement(state, stage, boundsTransform = moves)
        } else {
            sharedBounds(
                state, stage, boundsTransform = moves,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(corner)),
            )
        }
    }
}

/** Gives way a little under the finger. */
@Composable
fun Modifier.gives(touch: InteractionSource, to: Float = 0.95f): Modifier {
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) to else 1f, Springs.bouncy(), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

enum class Tab(val icon: Int, val label: Int) {
    CALLS(R.drawable.ic_phone, R.string.calls),
    STARRED(R.drawable.ic_star, R.string.starred),
    SETTINGS(R.drawable.ic_settings, R.string.settings),
}

/** Within reach of the thumb. [query] is null while not searching; then the bar turns into the search field. */
@Composable
fun FloatingBar(tab: Tab, onTab: (Tab) -> Unit, query: String?, onQuery: (String?) -> Unit, canSearch: Boolean, modifier: Modifier = Modifier) {
    val shadow = if (LocalDark.current) 0.dp else 14.dp
    AnimatedContent(
        query != null,
        modifier.imePadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        transitionSpec = {
            (fadeIn(Springs.quick()) + scaleIn(Springs.bouncy(), 0.92f)) togetherWith fadeOut(Springs.quick()) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.Center,
        label = "bar",
    ) { searching ->
        if (searching) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Surface(Modifier.fillMaxWidth().height(64.dp), CircleShape, MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = shadow) {
                Row(Modifier.padding(start = 22.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_search, null)
                    BasicTextField(
                        query.orEmpty(), { onQuery(it) },
                        Modifier.weight(1f).padding(horizontal = 14.dp).focusRequester(focus),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        decorationBox = { field ->
                            if (query.isNullOrEmpty()) {
                                Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            field()
                        },
                    )
                    IconButton({ onQuery(null) }) { AppIcon(R.drawable.ic_close, stringResource(R.string.close_search)) }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = shadow) {
                    Row(Modifier.padding(6.dp).selectableGroup()) {
                        Tab.entries.forEach { TabButton(it, it == tab) { onTab(it) } }
                    }
                }
                AnimatedVisibility(canSearch, enter = fadeIn() + scaleIn(Springs.bouncy()), exit = fadeOut() + scaleOut()) {
                    val touch = remember { MutableInteractionSource() }
                    Surface(
                        { onQuery("") }, Modifier.size(64.dp).gives(touch, 0.9f), shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary, shadowElevation = shadow, interactionSource = touch,
                    ) { Box(contentAlignment = Alignment.Center) { AppIcon(R.drawable.ic_search, stringResource(R.string.search)) } }
                }
            }
        }
    }
}

/** Only the open tab spells out its name. */
@Composable
private fun TabButton(tab: Tab, on: Boolean, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "tab")
    val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "tab")
    val label = stringResource(tab.label)
    Row(
        Modifier.height(52.dp).clip(CircleShape).background(back)
            .selectable(on, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(tab.icon), null, tint = tint)
        AnimatedVisibility(on, enter = fadeIn() + expandHorizontally(Springs.bouncy()), exit = fadeOut() + shrinkHorizontally(Springs.quick())) {
            Text(label, Modifier.padding(start = 9.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, softWrap = false)
        }
    }
}

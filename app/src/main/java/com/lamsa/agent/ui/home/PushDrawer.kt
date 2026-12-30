package com.lamsa.agent.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DRAWER_WIDTH = 318.dp

/** 0 is closed, 1 is open; the page follows the finger and settles with a spring without bounce. */
@Stable
class PushDrawerState {
    internal val progress = Animatable(0f)

    /** True from the first pixel the drawer shows. */
    private val shownState = derivedStateOf { progress.value > 0f }
    val isOpen: Boolean get() = shownState.value

    suspend fun open() = settle(1f)

    suspend fun close() = settle(0f)

    suspend fun snapClosed() = progress.snapTo(0f)

    internal suspend fun settle(target: Float, velocity: Float = 0f) {
        progress.animateTo(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f), velocity)
    }
}

@Composable
fun rememberPushDrawerState(): PushDrawerState = remember { PushDrawerState() }

/**
 * The page slides aside and the list sits under it. A horizontal swipe anywhere opens or closes it;
 * children that scroll sideways (code blocks, chip rows) take their own drags first.
 */
@Composable
fun PushDrawer(
    state: PushDrawerState,
    scrim: Color,
    sheetColor: Color,
    pageColor: Color,
    drawer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = min(DRAWER_WIDTH, maxWidth * 0.86f)
        val widthPx = with(LocalDensity.current) { width.toPx() }
        val visible by remember { derivedStateOf { state.progress.value > 0f } }
        val drag = rememberDraggableState { delta ->
            scope.launch { state.progress.snapTo((state.progress.value + delta / widthPx).coerceIn(0f, 1f)) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    state = drag,
                    orientation = Orientation.Horizontal,
                    reverseDirection = rtl,
                    onDragStarted = { focus.clearFocus() },
                    onDragStopped = { velocity ->
                        val fling = 900f
                        val target = when {
                            velocity > fling -> 1f
                            velocity < -fling -> 0f
                            state.progress.value > 0.4f -> 1f
                            else -> 0f
                        }
                        state.settle(target, velocity / widthPx)
                    },
                ),
        ) {
            Box(
                Modifier
                    .width(width)
                    .fillMaxHeight()
                    .offset { IntOffset(((state.progress.value - 1f) * widthPx * 0.25f).roundToInt(), 0) }
                    .graphicsLayer { alpha = 0.4f + 0.6f * state.progress.value }
                    .background(sheetColor)
                    .then(if (visible) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                drawer()
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .offset { IntOffset((state.progress.value * widthPx).roundToInt(), 0) }
                    .background(pageColor),
            ) {
                content()
                if (visible) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = state.progress.value }
                            .background(scrim)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                scope.launch { state.close() }
                            },
                    )
                }
            }
        }
    }
}

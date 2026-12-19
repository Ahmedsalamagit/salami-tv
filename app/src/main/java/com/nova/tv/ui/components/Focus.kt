package com.nova.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Remote-friendly focus modifier: OK = click, hold OK or press Menu = long click.
 */
fun Modifier.tvClickable(
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier = this
    .onPreviewKeyEvent { e ->
        if (onLongClick == null) return@onPreviewKeyEvent false
        val native = e.nativeKeyEvent
        val isSelect = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        when {
            e.key == Key.Menu && e.type == KeyEventType.KeyDown -> {
                if (native.repeatCount == 0) onLongClick()
                true
            }
            // Held OK: fire once on the first auto-repeat, swallow the rest.
            isSelect && e.type == KeyEventType.KeyDown && native.repeatCount > 0 -> {
                if (native.repeatCount == 1) onLongClick()
                true
            }
            // Swallow the release of a long press so it doesn't also count as a click.
            isSelect && e.type == KeyEventType.KeyUp && native.eventTime - native.downTime > LONG_PRESS_MS -> true
            else -> false
        }
    }
    .clickable(interactionSource = interaction, indication = null, onClick = onClick)

private const val LONG_PRESS_MS = 450L

/** A card that scales up and gets a white outline when focused — the Netflix/HBO look. */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    shape: Shape = RoundedCornerShape(10.dp),
    focusedScale: Float = 1.08f,
    borderWidth: Dp = 3.dp,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, tween(160), label = "cardScale")
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .clip(shape)
            .then(if (focused) Modifier.border(borderWidth, Color.White, shape) else Modifier)
            .tvClickable(interaction, onClick, onLongClick)
    ) {
        content(focused)
    }
}

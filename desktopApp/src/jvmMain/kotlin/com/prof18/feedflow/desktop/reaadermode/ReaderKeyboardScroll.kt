package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun rememberReaderScrollKeys(scrollState: ScrollState, enabled: Boolean): (KeyEvent) -> Boolean {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val lineStep = with(LocalDensity.current) { readerLineStep.roundToPx() }
    // While an animated scroll runs, the next key steps from where it is heading, so held keys do not fall short.
    val lastTarget = remember { mutableIntStateOf(0) }
    var keyScroll by remember { mutableStateOf<Job?>(null) }
    return { event ->
        val target = if (enabled && event.type == KeyEventType.KeyDown) {
            readerScrollTarget(
                key = event.key,
                modifiers = KeyModifiers(
                    shift = event.isShiftPressed,
                    meta = event.isMetaPressed,
                    ctrlOrAlt = event.isCtrlPressed || event.isAltPressed,
                ),
                current = if (keyScroll?.isActive == true) lastTarget.intValue else scrollState.value,
                max = scrollState.maxValue,
                viewport = scrollState.viewportSize,
                lineStep = lineStep,
            )
        } else {
            null
        }
        if (target != null) {
            lastTarget.intValue = target
            keyScroll = scope.launch {
                if (reduceMotion) scrollState.scrollTo(target) else scrollState.animateScrollTo(target)
            }
        }
        target != null
    }
}

internal fun readerScrollTarget(
    key: Key,
    modifiers: KeyModifiers,
    current: Int,
    max: Int,
    viewport: Int,
    lineStep: Int,
): Int? {
    if (modifiers.ctrlOrAlt) return null
    val page = (viewport * READER_PAGE_FRACTION).roundToInt().coerceAtLeast(1)
    val target = when {
        modifiers.meta -> metaArrowTarget(key, max) ?: return null
        key == Key.DirectionDown -> current + lineStep
        key == Key.DirectionUp -> current - lineStep
        key == Key.PageDown || (key == Key.Spacebar && !modifiers.shift) -> current + page
        key == Key.PageUp || (key == Key.Spacebar && modifiers.shift) -> current - page
        key == Key.MoveHome -> 0
        key == Key.MoveEnd -> max
        else -> return null
    }.coerceIn(0, max)
    return target.takeIf { it != current }
}

private fun metaArrowTarget(key: Key, max: Int): Int? = when (key) {
    Key.DirectionUp -> 0
    Key.DirectionDown -> max
    else -> null
}

internal data class KeyModifiers(val shift: Boolean, val meta: Boolean, val ctrlOrAlt: Boolean)

private val readerLineStep = 48.dp
private const val READER_PAGE_FRACTION = 0.9f

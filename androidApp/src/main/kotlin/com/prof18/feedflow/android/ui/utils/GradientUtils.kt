package com.prof18.feedflow.android.ui.utils

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp

private const val DEFAULT_INTERPOLATION_DEGREE = 16

/**
 * A vertical gradient whose transition between colors follows [easing], approximated with
 * [interpolationDegree] evenly weighted samples (https://css-tricks.com/easing-linear-gradients/).
 *
 * The easing restarts in every segment between two consecutive colors, and each segment takes an
 * equal share of the gradient.
 */
@Composable
fun Brush.Companion.easedVerticalGradient(
    colors: List<Color>,
    easing: Easing = EaseInOutSine,
    startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY,
    tileMode: TileMode = TileMode.Clamp,
    interpolationDegree: Int = DEFAULT_INTERPOLATION_DEGREE,
): Brush = Brush.verticalGradient(
    colorStops = remember(colors) {
        easedColorStops(easing, colors, interpolationDegree).toTypedArray()
    },
    startY = startY,
    endY = endY,
    tileMode = tileMode,
)

private fun easedColorStops(
    easing: Easing,
    colors: List<Color>,
    interpolationDegree: Int,
): List<Pair<Float, Color>> {
    require(colors.size >= 2) { "At least 2 colors are required" }
    val segmentCount = colors.size - 1
    require(interpolationDegree >= segmentCount) {
        "interpolationDegree must be at least the number of segments between colors"
    }

    val baseSteps = interpolationDegree / segmentCount
    val remainder = interpolationDegree % segmentCount

    return buildList {
        colors.zipWithNext().forEachIndexed { segment, (startColor, endColor) ->
            val steps = baseSteps + if (segment < remainder) 1 else 0
            repeat(steps) { step ->
                val t = step.toFloat() / steps
                val eased = easing.transform(t).coerceIn(0f, 1f)
                add((segment + t) / segmentCount to lerpKeepingHue(startColor, endColor, eased))
            }
        }
        add(1f to colors.last())
    }
}

// Compose's lerp is not alpha-premultiplied: fading to Color.Transparent (black, alpha 0) would pass
// through grey. A fully transparent endpoint carries no color, so borrow the other endpoint's.
private fun lerpKeepingHue(start: Color, end: Color, fraction: Float): Color = when {
    start.alpha == 0f && end.alpha != 0f -> lerp(end.copy(alpha = 0f), end, fraction)
    end.alpha == 0f && start.alpha != 0f -> lerp(start, start.copy(alpha = 0f), fraction)
    else -> lerp(start, end, fraction)
}

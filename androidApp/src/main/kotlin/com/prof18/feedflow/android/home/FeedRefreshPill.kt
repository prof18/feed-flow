package com.prof18.feedflow.android.home

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.ConditionalAnimatedVisibility
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.DownloadingOlderArticlesStatus
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.InProgressFeedUpdateStatus
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import java.text.NumberFormat

@Composable
internal fun FeedRefreshPill(
    loadingState: FeedUpdateStatus,
    pendingNewArticlesCount: Int,
    modifier: Modifier = Modifier,
) {
    // Keep the last text on screen while the pill fades out.
    val currentText = loadingState.refreshMessage()
    var shownText by remember { mutableStateOf(currentText.orEmpty()) }
    if (currentText != null && currentText != shownText) {
        shownText = currentText
    }

    ConditionalAnimatedVisibility(
        modifier = modifier,
        // Older articles can take minutes, so they leave the place to the new articles pill.
        visible = loadingState.isLoading() ||
            (loadingState is DownloadingOlderArticlesStatus && pendingNewArticlesCount == 0),
        enter = fadeIn(animationSpec = tween(durationMillis = ANIMATION_DURATION)) +
            slideInVertically(
                animationSpec = tween(durationMillis = ANIMATION_DURATION, easing = FastOutSlowInEasing),
            ) { -it / 2 },
        exit = fadeOut(animationSpec = tween(durationMillis = ANIMATION_DURATION)) +
            slideOutVertically(
                animationSpec = tween(durationMillis = ANIMATION_DURATION, easing = FastOutSlowInEasing),
            ) { -it / 2 },
    ) {
        // The elevation shadow is drawn against the layer's rectangular bounds while the
        // enter/exit alpha is below 1, which shows up as a square behind the pill in light
        // theme (dark theme hides it, the shadow is invisible there). Only cast it once the
        // transition has settled.
        val isTransitionSettled = transition.currentState == transition.targetState &&
            transition.currentState == EnterExitState.Visible

        Surface(
            shape = CircleShape,
            color = homeFloatingToolbarContainerColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = if (isTransitionSettled) PILL_ELEVATION else 0.dp,
            border = homeFloatingToolbarBorder(),
        ) {
            Row(
                modifier = Modifier.padding(
                    start = Spacing.regular - Spacing.xsmall,
                    end = Spacing.regular,
                    top = Spacing.small,
                    bottom = Spacing.small,
                ),
                horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(INDICATOR_SIZE),
                    strokeWidth = INDICATOR_STROKE,
                )

                Text(
                    text = shownText,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
@ReadOnlyComposable
private fun FeedUpdateStatus.refreshMessage(): String? {
    val strings = LocalFeedFlowStrings.current
    return when (this) {
        is DownloadingOlderArticlesStatus -> {
            val numberFormat = NumberFormat.getIntegerInstance()
            strings.loadingOlderArticlesMessage(numberFormat.format(downloadedCount), numberFormat.format(totalCount))
        }
        is InProgressFeedUpdateStatus if refreshedFeedCount > 0 && totalFeedCount > 0 ->
            strings.loadingFeedMessage("$refreshedFeedCount/$totalFeedCount")
        is InProgressFeedUpdateStatus, StartedFeedUpdateStatus -> strings.loadingFeedMessage("...")
        FinishedFeedUpdateStatus, NoFeedSourcesStatus -> null
    }
}

private val PILL_ELEVATION = 6.dp
private val INDICATOR_SIZE = 16.dp
private val INDICATOR_STROKE = 2.dp

private const val ANIMATION_DURATION = 350

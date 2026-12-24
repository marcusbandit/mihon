package mihon.bandit.library

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/** Scrolls the card above the library's covers away with them, and back once they're at their top again. */
@Composable
internal fun rememberCollapsingCardBehavior(hasCard: Boolean): TopAppBarScrollBehavior {
    // Without a card there is no height to stop at, and the covers would never get to scroll
    val canScroll by rememberUpdatedState(hasCard)
    return TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState(), canScroll = { canScroll })
}

@Composable
internal fun CollapsingCard(
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                scrollBehavior.state.heightOffsetLimit = -placeable.height.toFloat()
                val offset = scrollBehavior.state.heightOffset.roundToInt()
                layout(placeable.width, (placeable.height + offset).coerceAtLeast(0)) { placeable.place(0, offset) }
            },
    ) {
        content()
    }
}

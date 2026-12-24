package mihon.bandit.series

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.manga.MangaViewModel
import eu.kanade.tachiyomi.util.chapter.getNextUnread
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.HourglassEmpty
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Sync
import mihon.icons.materialsymbols.roundedfilled.Favorite
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import kotlin.time.Clock
import kotlin.time.Instant
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

private val ButtonHeight = 60.dp

/** The chapter to read next, the series' other buttons, and how much of it has been read. */
@Composable
internal fun SeriesActions(
    state: MangaViewModel.State.Success,
    nextUpdate: Instant?,
    onContinueReading: () -> Unit,
    onAddToLibraryClicked: () -> Unit,
    onEditCategory: (() -> Unit)?,
    onTrackingClicked: () -> Unit,
    onWebViewClicked: (() -> Unit)?,
    onWebViewLongClicked: (() -> Unit)?,
    onEditIntervalClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val favorite = state.manga.favorite
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MainButton(state, nextUpdate, onContinueReading, onEditIntervalClicked)
            SquareButton(
                icon = if (favorite) MaterialSymbols.RoundedFilled.Favorite else MaterialSymbols.Rounded.Favorite,
                label = mokoStringResource(if (favorite) MR.strings.in_library else MR.strings.add_to_library),
                checked = favorite,
                onClick = onAddToLibraryClicked,
                onLongClick = onEditCategory,
            )
            SquareButton(
                icon = if (state.trackingCount > 0) MaterialSymbols.Rounded.Check else MaterialSymbols.Rounded.Sync,
                label = if (state.trackingCount > 0) {
                    pluralStringResource(
                        MR.plurals.num_trackers,
                        count = state.trackingCount,
                        state.trackingCount,
                    )
                } else {
                    mokoStringResource(MR.strings.manga_tracking_tab)
                },
                checked = state.trackingCount > 0,
                onClick = onTrackingClicked,
            )
            if (onWebViewClicked != null) {
                SquareButton(
                    icon = MaterialSymbols.Rounded.Public,
                    label = mokoStringResource(MR.strings.action_web_view),
                    checked = false,
                    onClick = onWebViewClicked,
                    onLongClick = onWebViewLongClicked,
                )
            }
        }
        if (state.chapters.isNotEmpty()) {
            ReadProgress(read = state.chapters.count { it.chapter.read }, total = state.chapters.size)
        }
    }
}

/** Continues at the next chapter or, once all are read, says when one is expected. */
@Composable
private fun RowScope.MainButton(
    state: MangaViewModel.State.Success,
    nextUpdate: Instant?,
    onContinueReading: () -> Unit,
    onEditIntervalClicked: (() -> Unit)?,
) {
    val nextChapter = remember(state) { state.chapters.getNextUnread(state.manga, state.downloadedOnly) }
    if (state.isCaughtUp) {
        val expected = nextUpdateLabel(nextUpdate)
        SeriesButton(
            icon = if (expected == null) MaterialSymbols.Rounded.Check else MaterialSymbols.Rounded.HourglassEmpty,
            label = expected ?: stringResource(R.string.bandit_section_caught_up),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            onClick = onEditIntervalClicked,
            modifier = Modifier.weight(1f),
        )
        return
    }
    if (nextChapter == null) {
        SeriesButton(
            icon = null,
            label = mokoStringResource(
                when {
                    state.chapters.isNotEmpty() -> MR.strings.no_next_chapter
                    state.isRefreshingData -> MR.strings.loading
                    else -> MR.strings.no_chapters_error
                },
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            onClick = null,
            modifier = Modifier.weight(1f),
        )
        return
    }
    val number = chapterNumberLabel(nextChapter.chapterNumber)
    SeriesButton(
        icon = MaterialSymbols.RoundedFilled.PlayArrow,
        label = when {
            number != null -> mokoStringResource(MR.strings.display_mode_chapter, number)
            state.hasReadChapters -> mokoStringResource(MR.strings.action_resume)
            else -> mokoStringResource(MR.strings.action_start)
        },
        containerColor = MaterialTheme.colorScheme.primary,
        onClick = onContinueReading,
        modifier = Modifier.weight(1f),
    )
}

/** When the next chapter is expected, or null when nobody can tell. */
@Composable
internal fun nextUpdateLabel(nextUpdate: Instant?): String? {
    if (nextUpdate == null) return null
    val days = remember(nextUpdate) {
        Clock.System.now().daysUntil(nextUpdate, TimeZone.currentSystemDefault()).coerceAtLeast(0)
    }
    return if (days == 0) {
        mokoStringResource(MR.strings.manga_interval_expected_update_soon)
    } else {
        pluralStringResource(MR.plurals.day, count = days, days)
    }
}

@Composable
private fun SeriesButton(
    icon: ImageVector?,
    label: String,
    containerColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    PressableSurface(
        containerColor = containerColor,
        restingCorner = ButtonHeight / 2,
        interactionSource = interactionSource,
        modifier = modifier.height(ButtonHeight),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(26.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 18.sp, stepSize = 1.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SquareButton(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    PressableSurface(
        containerColor = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        restingCorner = if (checked) ButtonHeight / 2 else 20.dp,
        interactionSource = interactionSource,
        modifier = Modifier.size(width = 56.dp, height = ButtonHeight),
        onClick = onClick,
        onLongClick = onLongClick,
    ) {
        Icon(imageVector = icon, contentDescription = label)
    }
}

/** A button that squares off while pressed. Material's own can't be long-pressed. */
@Composable
private fun PressableSurface(
    containerColor: Color,
    restingCorner: Dp,
    interactionSource: MutableInteractionSource,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val isPressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (isPressed) 12.dp else restingCorner,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "corner",
    )
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Surface(modifier = modifier, shape = shape, color = containerColor) {
        Box(
            modifier = Modifier.combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = onClick != null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = { onClick?.invoke() },
            ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun ReadProgress(read: Int, total: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinearWavyProgressIndicator(
            progress = { read.toFloat() / total },
            modifier = Modifier.weight(1f),
            // Standing still, since nothing is loading
            waveSpeed = 0.dp,
        )
        Text(
            text = stringResource(R.string.bandit_read_of_total, read, total),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

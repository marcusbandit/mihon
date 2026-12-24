package mihon.bandit.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.crossfade
import eu.kanade.presentation.manga.components.DotSeparatorText
import eu.kanade.presentation.manga.components.query
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.bandit.library.LocalMangaOnHiatus
import mihon.bandit.ui.coverTarget
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Pause
import mihon.icons.materialsymbols.roundedfilled.Warning
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.clickableNoIndication

/** How far below the title's top the cover reaches before it has faded out. */
private val CoverBehindTitle = 132.dp

@Composable
private fun titleTop(appBarHeight: Dp): Dp {
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return (windowHeight * 0.34f).coerceAtMost(320.dp).coerceAtLeast(appBarHeight + 24.dp)
}

/** How far the page scrolls, in pixels, before its title reaches the app bar. */
@Composable
internal fun titleScrollDistance(): Float {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val appBarHeight = statusBarHeight + TopAppBarDefaults.TopAppBarExpandedHeight
    return with(LocalDensity.current) { (titleTop(appBarHeight) - appBarHeight).toPx() }
}

/** The cover across the top of a series' page, fading into its title and status. */
@Composable
internal fun SeriesHeader(
    appBarPadding: Dp,
    manga: Manga,
    source: Source,
    sourceName: String,
    isStubSource: Boolean,
    onCoverClick: () -> Unit,
    doSearch: (query: String, global: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleTop = titleTop(appBarPadding)
    val coverHeight = titleTop + CoverBehindTitle

    Box(modifier = modifier.fillMaxWidth()) {
        SeriesBackdrop(
            manga = manga,
            modifier = Modifier
                .fillMaxWidth()
                .height(coverHeight)
                .coverTarget(manga.id)
                .clickableNoIndication(onClick = onCoverClick),
        )
        Column(
            modifier = Modifier.padding(start = 16.dp, top = titleTop, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SeriesTitle(title = manga.title, onSearch = { doSearch(it, true) })
            Spacer(modifier = Modifier.height(2.dp))
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                    SeriesCreators(author = manga.author, artist = manga.artist, onSearch = { doSearch(it, true) })
                    SeriesStatus(
                        status = manga.status,
                        sourceName = sourceName,
                        isStubSource = isStubSource,
                        onSourceClick = { doSearch(source.query(), false) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesBackdrop(manga: Manga, modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    val fade = remember(background) {
        Brush.verticalGradient(
            // The status bar has to stay readable over any cover
            0f to background.copy(alpha = 0.6f),
            0.26f to Color.Transparent,
            0.42f to Color.Transparent,
            0.72f to background.copy(alpha = 0.72f),
            0.94f to background,
        )
    }
    val context = LocalContext.current
    val request = remember(context, manga) {
        ImageRequest.Builder(context)
            .data(manga)
            // The cover as the list it was tapped in shows it
            .placeholderMemoryCacheKey(context.imageLoader.components.key(manga, Options(context)))
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = stringResource(MR.strings.manga_cover),
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = modifier.drawWithContent {
            drawContent()
            // The cover can bleed a pixel past its edge, which would show as a line
            drawRect(fade, size = size.copy(height = size.height + 1.dp.toPx()))
        },
    )
}

@Composable
private fun SeriesTitle(title: String, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    Text(
        text = title.ifBlank { stringResource(MR.strings.unknown_title) },
        modifier = Modifier.clickableNoIndication(
            onLongClick = { if (title.isNotBlank()) context.copyToClipboard(title, title) },
            onClick = { if (title.isNotBlank()) onSearch(title) },
        ),
        style = MaterialTheme.typography.displaySmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            lineHeight = 1.1.em,
        ),
        color = MaterialTheme.colorScheme.onBackground,
        autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 40.sp, stepSize = 2.sp),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun SeriesCreators(author: String?, artist: String?, onSearch: (String) -> Unit) {
    val names = listOfNotNull(author, artist).filter { it.isNotBlank() }.distinct()
    if (names.isEmpty()) {
        Text(text = stringResource(MR.strings.unknown_author))
        return
    }
    val context = LocalContext.current
    Row {
        names.forEachIndexed { index, name ->
            if (index > 0) DotSeparatorText()
            Text(
                text = name,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickableNoIndication(
                        onLongClick = { context.copyToClipboard(name, name) },
                        onClick = { onSearch(name) },
                    ),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SeriesStatus(
    status: MangaStatus,
    sourceName: String,
    isStubSource: Boolean,
    onSourceClick: () -> Unit,
) {
    val onHiatus = LocalMangaOnHiatus.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onHiatus) {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.Pause,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = statusLabel(if (onHiatus) MangaStatus.OnHiatus else status),
            color = if (onHiatus) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            maxLines = 1,
        )
        DotSeparatorText()
        if (isStubSource) {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.Warning,
                contentDescription = null,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(18.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }
        Text(
            text = sourceName,
            modifier = Modifier.clickableNoIndication(onClick = onSourceClick),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
        )
    }
}

@Composable
private fun statusLabel(status: MangaStatus): String {
    return stringResource(
        when (status) {
            MangaStatus.Ongoing -> MR.strings.ongoing
            MangaStatus.Completed -> MR.strings.completed
            MangaStatus.Licensed -> MR.strings.licensed
            MangaStatus.PublishingFinished -> MR.strings.publishing_finished
            MangaStatus.Cancelled -> MR.strings.cancelled
            MangaStatus.OnHiatus -> MR.strings.on_hiatus
            MangaStatus.Dropped -> MR.strings.dropped
            MangaStatus.Upcoming -> MR.strings.upcoming
            else -> MR.strings.unknown
        },
    )
}

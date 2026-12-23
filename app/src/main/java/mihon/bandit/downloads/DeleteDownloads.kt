package mihon.bandit.downloads

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

/** Asks to delete all downloads of the series on screen, or null where there's no such series or nothing to delete. */
private val LocalDeleteDownloads = compositionLocalOf<(() -> Unit)?> { null }

/** Lets the download menu in [content] delete everything downloaded or queued of the series with [mangaId]. */
@Composable
fun DeleteDownloads(mangaId: Long, content: @Composable () -> Unit) {
    val viewModel = metroViewModel<DeleteDownloadsViewModel>()
    val hasDownloads by remember(mangaId) { viewModel.hasDownloads(mangaId) }
        .collectAsStateWithLifecycle(initialValue = false)
    var isConfirming by rememberSaveable(mangaId) { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalDeleteDownloads provides { isConfirming = true }.takeIf { hasDownloads },
        content = content,
    )
    if (isConfirming) {
        ConfirmDialog(
            onDismissRequest = { isConfirming = false },
            onConfirm = { viewModel.deleteDownloads(mangaId) },
        )
    }
}

@Composable
private fun ConfirmDialog(onDismissRequest: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = mokoStringResource(MR.strings.action_cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onConfirm()
                },
            ) {
                Text(text = mokoStringResource(MR.strings.action_delete))
            }
        },
        text = { Text(text = stringResource(R.string.bandit_delete_downloads_confirm)) },
    )
}

/** The entry at the top of the download menu, on the manga screen of a series with downloads. */
@Composable
internal fun DeleteDownloadsMenuItem(onDismissRequest: () -> Unit) {
    val deleteDownloads = LocalDeleteDownloads.current ?: return
    DropdownMenuItem(
        text = { Text(text = stringResource(R.string.bandit_delete_downloads)) },
        onClick = {
            deleteDownloads()
            onDismissRequest()
        },
    )
    HorizontalDivider()
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DeleteDownloadsViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val downloadCache: DownloadCache,
    private val downloadManager: DownloadManager,
    private val getManga: GetManga,
    private val sourceManager: SourceManager,
) : ViewModel() {

    fun hasDownloads(mangaId: Long): Flow<Boolean> {
        return combine(
            getManga.subscribe(mangaId),
            downloadManager.queueState,
            downloadCache.changes,
        ) { manga, queue, _ ->
            queue.any { it.manga.id == mangaId } || downloadManager.getDownloadCount(manga) > 0
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    fun deleteDownloads(mangaId: Long) {
        // Outlives the screen, which the reader may leave right away
        appScope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            downloadManager.deleteManga(manga, sourceManager.getOrStub(manga.source))
        }
    }
}

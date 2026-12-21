package mihon.bandit.hidden

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The series the reader keeps out of sight, which only incognito mode shows.
 *
 * They're remembered by source and url rather than by id, in a preference that goes into backups, so they are still
 * hidden after a restore gives them new ids.
 */
@Inject
@SingleIn(AppScope::class)
class HiddenManga(
    preferenceStore: PreferenceStore,
    private val mangaRepository: MangaRepository,
    @AppCoroutineScope scope: CoroutineScope,
) {

    private val preference = preferenceStore.getStringSet("bandit_hidden_manga", emptySet())

    // The same preference as BasePreferences.incognitoMode, which this module can't see
    private val incognitoMode = preferenceStore.getBoolean(Preference.appStateKey("incognito_mode"), false)

    val incognito: Flow<Boolean> = incognitoMode.changes()

    /** Every hidden series known to the database, looked up again when the library grows, as it does in a restore. */
    private val hidden: Flow<List<Manga>> = preference.changes()
        .distinctUntilChanged()
        .flatMapLatest { keys ->
            if (keys.isEmpty()) return@flatMapLatest flowOf(emptyList())
            mangaRepository.getLibraryMangaAsFlow()
                .map { it.size }
                .distinctUntilChanged()
                .map { keys.mapNotNull { key -> find(key) } }
        }
        // Without a replay kept from earlier subscribers, which could briefly show a series hidden since
        .shareIn(
            scope,
            SharingStarted.WhileSubscribed(stopTimeout = 5.seconds, replayExpiration = Duration.ZERO),
            replay = 1,
        )

    val ids: Flow<Set</* Manga */ Long>> = hidden
        .map { manga -> manga.mapTo(HashSet()) { it.id } }
        .distinctUntilChanged()

    /** The hidden series that nothing may show right now: all of them, or none in incognito mode. */
    val concealed: Flow<List<Manga>> = combine(hidden, incognito) { manga, incognito ->
        if (incognito) emptyList() else manga
    }

    /** [items] without the ones of [concealed] series, or of any hidden one when [evenInIncognito]. */
    fun <T> conceal(
        items: Flow<List<T>>,
        evenInIncognito: Boolean = false,
        mangaId: (T) -> Long,
    ): Flow<List<T>> {
        val concealedIds = if (evenInIncognito) ids else concealed.map { manga -> manga.mapTo(HashSet()) { it.id } }
        return combine(items, concealedIds) { list, hiddenIds ->
            if (hiddenIds.isEmpty()) list else list.filterNot { mangaId(it) in hiddenIds }
        }
    }

    suspend fun isConcealed(mangaId: Long): Boolean = concealed.first().any { it.id == mangaId }

    fun isHidden(manga: Manga): Boolean = manga.key in preference.get()

    suspend fun setHidden(mangaIds: Collection<Long>, hidden: Boolean) {
        setHidden(mangaIds.map { mangaRepository.getMangaById(it) }, hidden)
    }

    /** Hides a series added to the library in incognito mode, and shows one added outside of it. */
    suspend fun onUpdate(update: MangaUpdate) {
        if (update.favoriteAt != null) setHidden(listOf(update.id), hidden = incognitoMode.get())
    }

    /** Keeps a series hidden, or shown, when it moves to another source, whatever mode it's moved in. */
    fun onMigrate(from: Manga, to: Manga) {
        setHidden(listOf(to), hidden = isHidden(from))
    }

    @Synchronized
    private fun setHidden(manga: List<Manga>, hidden: Boolean) {
        val keys = manga.mapTo(HashSet()) { it.key }
        val current = preference.get()
        val updated = if (hidden) current + keys else current - keys
        if (updated != current) preference.set(updated)
    }

    private val Manga.key: String get() = "$source $url"

    private suspend fun find(key: String): Manga? {
        val sourceId = key.substringBefore(' ').toLongOrNull() ?: return null
        return mangaRepository.getMangaByUrlAndSourceId(key.substringAfter(' '), sourceId)
    }
}

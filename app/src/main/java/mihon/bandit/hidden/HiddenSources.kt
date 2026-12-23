package mihon.bandit.hidden

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** The sources of the [HiddenExtensions]. */
@Inject
class HiddenSources(
    hiddenExtensions: HiddenExtensions,
    extensionManager: ExtensionManager,
) {

    private val concealedIds: Flow<Set</* Source */ Long>> = combine(
        extensionManager.loadedExtensionsFlow,
        hiddenExtensions.concealed,
    ) { extensions, concealedPackages ->
        extensions
            .filter { it.pkgName in concealedPackages }
            .flatMapTo(HashSet()) { extension -> extension.sources.map { it.id } }
    }

    /** [sources] without the ones that nothing may show right now. */
    fun <T> conceal(sources: Flow<List<T>>, sourceId: (T) -> Long): Flow<List<T>> {
        return combine(sources, concealedIds) { list, ids -> list.filterNot { sourceId(it) in ids } }
    }

    suspend fun <T> conceal(sources: List<T>, sourceId: (T) -> Long): List<T> {
        val ids = concealedIds.first()
        return sources.filterNot { sourceId(it) in ids }
    }
}

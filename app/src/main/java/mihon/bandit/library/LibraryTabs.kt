package mihon.bandit.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.category.model.Category

/** One of the library's top tabs: a reading status with its sections as [categories], or a single category. */
data class LibraryTab(val key: String, val status: ReadingStatus?, val categories: List<Category>)

/**
 * How the reader arranged the library.
 *
 * @property order the keys of the tabs, and of the sections within them, in the order they show. Categories go by name
 *  rather than id, so it still holds after a restore gives them new ids.
 * @property start the key of the section or category the library opens on, or empty for the first one.
 * @property update the keys of the sections and categories that the library's update button checks for chapters.
 */
@Serializable
data class LibraryLayout(
    val order: List<String> = emptyList(),
    val start: String = "",
    val update: Set<String> = setOf(sectionKey(ReadingSection.CaughtUp), sectionKey(ReadingSection.Hiatus)),
) {

    /** [categories] as tabs in the reader's order. The ones the reader hasn't placed yet go last, as they came. */
    fun tabs(categories: Collection<Category>): List<LibraryTab> {
        val ranks = order.withIndex().associate { (rank, key) -> key to rank }
        fun rank(key: String) = ranks[key] ?: Int.MAX_VALUE
        return categories
            .groupBy(::tabKey)
            .map { (key, pages) ->
                LibraryTab(
                    key = key,
                    status = ReadingSection.fromCategoryId(pages.first().id)?.status,
                    categories = pages.sortedBy { rank(pageKey(it)) },
                )
            }
            .sortedBy { rank(it.key) }
    }

    /** The page the library opens on among [categories], which are in the order they show. */
    fun startPage(categories: Collection<Category>): Int {
        return categories.indexOfFirst { pageKey(it) == start }.coerceAtLeast(0)
    }

    /** Arranges the library as [shown], keeping the tabs of [all] that aren't shown behind the same tab as before. */
    fun arrange(shown: List<LibraryTab>, all: List<LibraryTab>): LibraryLayout {
        val arranged = shown.toMutableList()
        all.forEachIndexed { index, tab ->
            if (arranged.any { it.key == tab.key }) return@forEachIndexed
            val previousKey = all.getOrNull(index - 1)?.key
            arranged.add(arranged.indexOfFirst { it.key == previousKey } + 1, tab)
        }
        return copy(order = arranged.flatMap { tab -> listOf(tab.key) + tab.categories.map(::pageKey) }.distinct())
    }

    fun rename(from: Category, name: String): LibraryLayout {
        val oldKey = pageKey(from)
        val newKey = pageKey(from.copy(name = name))
        if (newKey == oldKey) return this
        // A deleted category that had the new name may have left its place behind
        return copy(
            order = order.filterNot { it == newKey }.map { if (it == oldKey) newKey else it },
            start = when (start) {
                oldKey -> newKey
                newKey -> ""
                else -> start
            },
            update = if (oldKey in update) update - oldKey + newKey else update - newKey,
        )
    }

    fun toggleUpdate(category: Category): LibraryLayout {
        val key = pageKey(category)
        return copy(update = if (key in update) update - key else update + key)
    }

    companion object {
        /** Names a section or category in the layout. */
        fun pageKey(category: Category): String {
            val section = ReadingSection.fromCategoryId(category.id)
            return when {
                section != null -> sectionKey(section)
                category.isSystemCategory -> "default"
                else -> "category/${category.name}"
            }
        }

        private fun sectionKey(section: ReadingSection): String = "section/${section.name}"

        private fun tabKey(category: Category): String {
            val status = ReadingSection.fromCategoryId(category.id)?.status
            return if (status != null) "status/${status.name}" else pageKey(category)
        }
    }
}

/** Keeps the [LibraryLayout] in a preference that goes into backups. */
@Inject
@SingleIn(AppScope::class)
class LibraryLayoutStore(
    preferenceStore: PreferenceStore,
    private val json: Json,
) {

    private val preference: Preference<LibraryLayout> = preferenceStore.getObjectFromString(
        key = "bandit_library_layout",
        defaultValue = LibraryLayout(),
        serializer = { json.encodeToString(it) },
        deserializer = { runCatching { json.decodeFromString<LibraryLayout>(it) }.getOrDefault(LibraryLayout()) },
    )

    fun changes(): Flow<LibraryLayout> = preference.changes()

    fun get(): LibraryLayout = preference.get()

    @Synchronized
    fun update(transform: (LibraryLayout) -> LibraryLayout) {
        preference.set(transform(preference.get()))
    }
}

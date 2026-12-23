package mihon.bandit.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.manga.model.Manga

/** The [status] the reader picked for a series, when [readCount] of its chapters were read. */
@Serializable
data class StatusPick(val status: ReadingStatus, val readCount: Long)

/**
 * The statuses picked for series on no tracker, which have nowhere else to go. They're kept by source and url in a
 * preference that goes into backups, so they still hold after a restore gives series new ids.
 */
@Inject
@SingleIn(AppScope::class)
class StatusPicks(
    preferenceStore: PreferenceStore,
    private val json: Json,
) {

    private val preference: Preference<Map<String, StatusPick>> = preferenceStore.getObjectFromString(
        key = "bandit_status_picks",
        defaultValue = emptyMap(),
        serializer = { json.encodeToString(it) },
        deserializer = { runCatching { json.decodeFromString<Map<String, StatusPick>>(it) }.getOrDefault(emptyMap()) },
    )

    fun changes(): Flow<Map</* Key */ String, StatusPick>> = preference.changes()

    fun getAll(): Map</* Key */ String, StatusPick> = preference.get()

    /** Records [pick] for [manga], or forgets the one it has when null. */
    @Synchronized
    fun set(manga: Manga, pick: StatusPick?) {
        val current = preference.get()
        val updated = if (pick != null) current + (key(manga) to pick) else current - key(manga)
        if (updated != current) preference.set(updated)
    }

    fun onMigrate(from: Manga, to: Manga) {
        getAll()[key(from)]?.let { set(to, it) }
    }

    companion object {
        fun key(manga: Manga): String = "${manga.source} ${manga.url}"
    }
}

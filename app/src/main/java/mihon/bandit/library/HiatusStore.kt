package mihon.bandit.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

/**
 * The [HiatusRecord]s by manga id. Kept as app state rather than in the database so the fork adds no migration that
 * could clash with upstream's, and left out of backups since manga ids differ after a restore.
 */
@Inject
@SingleIn(AppScope::class)
class HiatusStore(
    preferenceStore: PreferenceStore,
    private val json: Json,
) {

    private val preference: Preference<Map<Long, HiatusRecord>> = preferenceStore.getObjectFromString(
        key = Preference.appStateKey("bandit_hiatus_records"),
        defaultValue = emptyMap(),
        serializer = { json.encodeToString(it) },
        deserializer = { runCatching { json.decodeFromString<Map<Long, HiatusRecord>>(it) }.getOrDefault(emptyMap()) },
    )

    fun get(): Map<Long, HiatusRecord> = preference.get()

    fun changes(): Flow<Map<Long, HiatusRecord>> = preference.changes()

    fun set(records: Map<Long, HiatusRecord>) {
        if (records != preference.get()) preference.set(records)
    }
}

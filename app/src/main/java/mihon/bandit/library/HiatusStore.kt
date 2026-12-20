package mihon.bandit.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import kotlin.time.Instant

/**
 * When each library entry was moved out of Reading for a hiatus, by manga id. Kept as app state rather than in the
 * database so the fork adds no migration that could clash with upstream's, and left out of backups since manga ids
 * differ after a restore.
 */
@Inject
@SingleIn(AppScope::class)
class HiatusStore(
    preferenceStore: PreferenceStore,
    private val json: Json,
) {

    private val preference: Preference<Map<Long, Long>> = preferenceStore.getObjectFromString(
        key = Preference.appStateKey("bandit_hiatus_since"),
        defaultValue = emptyMap(),
        serializer = { json.encodeToString(it) },
        deserializer = { runCatching { json.decodeFromString<Map<Long, Long>>(it) }.getOrDefault(emptyMap()) },
    )

    fun get(): Map<Long, Instant> = preference.get().toInstants()

    fun changes(): Flow<Map<Long, Instant>> = preference.changes().map { it.toInstants() }

    fun set(hiatusSince: Map<Long, Instant>) {
        val millis = hiatusSince.mapValues { (_, since) -> since.toEpochMilliseconds() }
        if (millis != preference.get()) preference.set(millis)
    }

    private fun Map<Long, Long>.toInstants() = mapValues { (_, millis) -> Instant.fromEpochMilliseconds(millis) }
}

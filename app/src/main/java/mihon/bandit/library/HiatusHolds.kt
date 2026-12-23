package mihon.bandit.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.Track
import java.io.IOException

/**
 * Puts series on hold on their trackers while they're in Hiatus, and gives each tracker its own status back after.
 *
 * That status is kept by the tracker's entry rather than by series, in a preference that goes into backups, so it
 * still holds after a restore or a migration.
 */
@Inject
@SingleIn(AppScope::class)
class HiatusHolds(
    preferenceStore: PreferenceStore,
    private val json: Json,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
) {

    private val preference: Preference<Map<String, Long>> = preferenceStore.getObjectFromString(
        key = "bandit_hiatus_holds",
        defaultValue = emptyMap(),
        serializer = { json.encodeToString(it) },
        deserializer = { runCatching { json.decodeFromString<Map<String, Long>>(it) }.getOrDefault(emptyMap()) },
    )

    fun changes(): Flow<Map</* Key */ String, Long>> = preference.changes()

    fun getAll(): Map</* Key */ String, Long> = preference.get()

    /** The library's tracker entries, by whether their series is in Hiatus. */
    data class Entries(val onHiatus: List<Track>, val others: List<Track>)

    private val syncMutex = Mutex()

    /** Held for one entry at a time, as a sync takes minutes when there are many and the tracker limits requests. */
    private val entryMutex = Mutex()

    /** Keys of the entries that were forgotten since the running sync loaded its own. */
    private val forgotten = HashSet<String>()

    /**
     * Puts the entries in Hiatus that [load] returns on hold, and gives the others that were their status back.
     * Whatever fails is tried again the next time.
     */
    suspend fun sync(load: suspend () -> Entries) = syncMutex.withLock {
        entryMutex.withLock { forgotten.clear() }
        val (onHiatus, others) = load()
        val unreachable = HashSet</* Tracker */ Long>()
        onHiatus.forEach { track -> attempt(track, unreachable) { tracker -> hold(tracker, track) } }

        // The same series from two sources shares its tracker's entry
        val onHiatusKeys = onHiatus.mapTo(HashSet(), ::key)
        others
            .filter { key(it) !in onHiatusKeys && key(it) in getAll() }
            .forEach { track -> attempt(track, unreachable) { tracker -> release(tracker, track) } }
    }

    /** Leaves [tracks] at the status they have. */
    suspend fun forget(tracks: List<Track>) = entryMutex.withLock {
        val keys = tracks.mapTo(HashSet(), ::key)
        forgotten += keys
        update { it - keys }
    }

    private suspend fun hold(tracker: Tracker, track: Track) {
        val onHold = TrackerStatusNames.numberFor(tracker, ReadingStatus.OnHold) ?: return
        if (!isHoldable(tracker, track.status)) return

        val current = refresh(tracker, track)
        if (!isHoldable(tracker, current.status)) return
        // Kept even if the change fails, since it may still have reached the tracker
        update { it + (key(track) to current.status) }
        setStatus(tracker, current, onHold)
    }

    private suspend fun release(tracker: Tracker, track: Track) {
        val held = getAll()[key(track)] ?: return
        val current = refresh(tracker, track)
        if (isOnHold(tracker, current.status)) setStatus(tracker, current, held)
        update { it - key(track) }
    }

    /** Brings [track] up to date first, or a change of status would undo progress made elsewhere. */
    private suspend fun refresh(tracker: Tracker, track: Track): Track {
        val current = tracker.refresh(track.toDbTrack()).toDomainTrack()!!
        upsertTrack.await(current)
        return current
    }

    private suspend fun setStatus(tracker: Tracker, track: Track, status: Long) {
        val dbTrack = track.copy(status = status).toDbTrack()
        val _ = tracker.update(dbTrack)
        upsertTrack.await(dbTrack.toDomainTrack()!!)
    }

    private suspend fun attempt(track: Track, unreachable: MutableSet<Long>, block: suspend (Tracker) -> Unit) {
        val tracker = trackerManager.get(track.trackerId)
            ?.takeIf { it.isLoggedIn && it !is EnhancedTracker && it.id !in unreachable }
            ?: return
        try {
            withContext(Dispatchers.IO) {
                entryMutex.withLock { if (key(track) !in forgotten) block(tracker) }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is IOException) unreachable += tracker.id
            logcat(LogPriority.WARN, e) { "Failed to change a hold on ${tracker.name}" }
        }
    }

    @Synchronized
    private fun update(transform: (Map<String, Long>) -> Map<String, Long>) {
        val current = preference.get()
        val updated = transform(current)
        if (updated != current) preference.set(updated)
    }

    companion object {
        private val holdableStatuses = setOf(ReadingStatus.Reading, ReadingStatus.PlanToRead)

        fun key(track: Track): String = "${track.trackerId} ${track.remoteId}"

        /** The status of [track] on [tracker], or the one it had before a hiatus put it on hold there. */
        fun ownStatus(tracker: Tracker, track: Track, holds: Map<String, Long>): ReadingStatus? {
            val status = holds[key(track)]?.takeIf { isOnHold(tracker, track.status) } ?: track.status
            return TrackerStatusNames.statusFor(tracker.getStatus(status))
        }

        private fun isHoldable(tracker: Tracker, status: Long): Boolean {
            return TrackerStatusNames.statusFor(tracker.getStatus(status)) in holdableStatuses
        }

        private fun isOnHold(tracker: Tracker, status: Long): Boolean {
            return TrackerStatusNames.statusFor(tracker.getStatus(status)) == ReadingStatus.OnHold
        }
    }
}

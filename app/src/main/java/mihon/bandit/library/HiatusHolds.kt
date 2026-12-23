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
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.Track
import java.io.IOException
import eu.kanade.tachiyomi.data.database.models.Track as DbTrack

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
    private val getTracks: GetTracks,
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

    /** The tracker entries of every series that isn't hidden, by whether the series is in Hiatus. */
    data class Entries(val onHiatus: List<Track>, val others: List<Track>)

    private val syncMutex = Mutex()

    /** Held for one entry at a time, as a sync takes minutes when there are many and the tracker limits requests. */
    private val entryMutex = Mutex()

    /**
     * Puts the entries in Hiatus on hold, and gives the others that were their status back. [load] is asked again
     * before each change, since much can happen while a sync runs. Whatever fails is tried again the next time.
     */
    suspend fun sync(load: suspend () -> Entries) = syncMutex.withLock {
        val entries = load()
        val unreachable = HashSet</* Tracker */ Long>()
        entries.onHiatus.filter(::isHoldable).forEach { track ->
            attempt(track.trackerId, unreachable) { tracker ->
                load().onHiatus
                    .find { it.mangaId == track.mangaId && key(it) == key(track) }
                    ?.let { hold(tracker, it) }
            }
        }
        held(entries).forEach { (key, tracks) ->
            attempt(tracks.first().trackerId, unreachable) { tracker ->
                held(load())[key]?.let { release(tracker, key, it) }
            }
        }
    }

    /**
     * Sets the [status] the reader picked for [track], after [edit]. Once the tracker has it, it stays through and
     * after any hiatus.
     */
    suspend fun pick(track: Track, status: Long, edit: DbTrack.() -> Unit = {}) = entryMutex.withLock {
        val tracker = trackerManager.get(track.trackerId) ?: return@withLock
        val current = current(track) ?: return@withLock
        if (current.status != status) tracker.setRemoteStatus(current.toDbTrack().apply(edit), status)
        if (current(track)?.status == status) update { it - key(track) }
    }

    /** Runs [block], which changes a tracker's entry, while no hold does, or one would undo the other. */
    suspend fun <T> exclusively(block: suspend () -> T): Result<T> = entryMutex.withLock { runCatching { block() } }

    private suspend fun current(track: Track): Track? {
        return getTracks.await(track.mangaId).find { key(it) == key(track) }
    }

    /** The entries that have left Hiatus with a hold, by key. The same series from two sources shares one. */
    private fun held(entries: Entries): Map</* Key */ String, List<Track>> {
        val onHiatusKeys = entries.onHiatus.mapTo(HashSet(), ::key)
        val holds = getAll()
        return entries.others
            .filter { key(it) in holds && key(it) !in onHiatusKeys }
            .groupBy(::key)
    }

    private suspend fun hold(tracker: Tracker, track: Track) {
        val onHold = TrackerStatusNames.numberFor(tracker, ReadingStatus.OnHold) ?: return
        val current = refresh(tracker, track)
        if (!isHoldable(current)) return

        // Reading on during the hiatus sets the tracker to reading, which mustn't replace a rereading held before
        val own = getAll()[key(track)]
            ?.takeIf { statusOf(tracker, it) == statusOf(tracker, current.status) }
            ?: current.status
        // Kept even if the change fails, since it may still have reached the tracker
        update { it + (key(track) to own) }
        setStatus(tracker, current, onHold)
    }

    private suspend fun release(tracker: Tracker, key: String, tracks: List<Track>) {
        val own = getAll()[key] ?: return
        tracks.forEach { track ->
            val current = refresh(tracker, track)
            if (statusOf(tracker, current.status) == ReadingStatus.OnHold) setStatus(tracker, current, own)
        }
        update { it - key }
    }

    private fun isHoldable(track: Track): Boolean {
        return trackerManager.get(track.trackerId)?.let { statusOf(it, track.status) } in holdableStatuses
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

    private suspend fun attempt(trackerId: Long, unreachable: MutableSet<Long>, block: suspend (Tracker) -> Unit) {
        val tracker = trackerManager.get(trackerId)
            ?.takeIf { it.isLoggedIn && it !is EnhancedTracker && it.id !in unreachable }
            ?: return
        try {
            withContext(Dispatchers.IO) {
                entryMutex.withLock { block(tracker) }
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
            val status = holds[key(track)]?.takeIf { statusOf(tracker, track.status) == ReadingStatus.OnHold }
            return statusOf(tracker, status ?: track.status)
        }

        private fun statusOf(tracker: Tracker, status: Long): ReadingStatus? {
            return TrackerStatusNames.statusFor(tracker.getStatus(status))
        }
    }
}

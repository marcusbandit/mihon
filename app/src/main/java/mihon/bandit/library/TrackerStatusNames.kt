package mihon.bandit.library

import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.data.track.Tracker
import tachiyomi.i18n.MR

/**
 * Maps a tracker's status, by the name it shows for it, to a [ReadingStatus]. Every tracker numbers its statuses
 * differently but names them from the same strings, so this covers them all without a table per tracker.
 */
object TrackerStatusNames {

    private val statuses: Map<StringResource, ReadingStatus> = mapOf(
        MR.strings.reading to ReadingStatus.Reading,
        MR.strings.reading_list to ReadingStatus.Reading,
        MR.strings.repeating to ReadingStatus.Reading,
        MR.strings.plan_to_read to ReadingStatus.PlanToRead,
        MR.strings.wish_list to ReadingStatus.PlanToRead,
        MR.strings.considering to ReadingStatus.PlanToRead,
        MR.strings.completed to ReadingStatus.Completed,
        MR.strings.complete_list to ReadingStatus.Completed,
        MR.strings.on_hold to ReadingStatus.OnHold,
        MR.strings.on_hold_list to ReadingStatus.OnHold,
        MR.strings.paused to ReadingStatus.OnHold,
        MR.strings.dropped to ReadingStatus.Dropped,
        MR.strings.unfinished_list to ReadingStatus.Dropped,
    )

    fun statusFor(statusName: StringResource?): ReadingStatus? = statuses[statusName]

    /** The number [tracker] gives [status], or null if it has no such status. */
    fun numberFor(tracker: Tracker, status: ReadingStatus): Long? {
        return tracker.getStatusList().firstOrNull { statusFor(tracker.getStatus(it)) == status }
    }
}

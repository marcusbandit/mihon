package mihon.bandit.updates

import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.updates.model.UpdatesWithRelations
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class UpdateRowsTest {

    @Test
    fun `puts a series' new chapters of a day in one row, in reading order`() {
        rows(update(1, "Chapter 90"), update(2, "Chapter 5"), update(1, "Chapter 89")) shouldBe
            listOf("day", "series Chapter 89, Chapter 90", "series Chapter 5")
        rows(update(1, "Epilogue"), update(1, "Finale")) shouldBe listOf("day", "series Finale, Epilogue")
    }

    @Test
    fun `keeps days apart`() {
        rows(update(1, "Chapter 2"), update(1, "Chapter 1", daysAgo = 3)) shouldBe
            listOf("day", "series Chapter 2", "day", "series Chapter 1")
    }

    @Test
    fun `folds what's read at the end of its day, unless a filter picks what shows`() {
        val updates = arrayOf(update(1, "Chapter 2", read = true), update(2, "Chapter 7"))

        rows(*updates) shouldBe listOf("day", "series Chapter 7", "read Chapter 2")
        rows(*updates, foldRead = false) shouldBe listOf("day", "series Chapter 2", "series Chapter 7")
    }

    @Test
    fun `lists the chapters of an expanded row below it`() {
        val updates = listOf(update(1, "Chapter 2"), update(1, "Chapter 1"), update(2, "Chapter 7", read = true))
        val keys = updates.toUpdateRows(emptySet(), foldRead = true).map { it.key }.toSet()

        updates.toUpdateRows(keys, foldRead = true).describe() shouldBe listOf(
            "day",
            "series Chapter 1, Chapter 2",
            "chapter Chapter 1",
            "chapter Chapter 2",
            "read Chapter 7",
            "chapter Chapter 7",
        )
    }

    @Test
    fun `selects from the nearest selected row to the pressed one, without what's folded away`() {
        val rows = listOf(
            update(1, "Chapter 1", selected = true),
            update(2, "Chapter 2"),
            update(3, "Chapter 3", read = true),
            update(4, "Chapter 4", daysAgo = 3),
        ).toUpdateRows(emptySet(), foldRead = true)

        rows.itemsToSelect(rows.lastIndex).map { it.update.chapterName } shouldBe
            listOf("Chapter 1", "Chapter 2", "Chapter 4")
    }

    @Test
    fun `selects only the pressed row when nothing is selected`() {
        val rows = listOf(update(1, "Chapter 1"), update(2, "Chapter 2")).toUpdateRows(emptySet(), foldRead = true)

        rows.itemsToSelect(2).map { it.update.chapterName } shouldBe listOf("Chapter 2")
    }

    @Test
    fun `selects only what's in between among the chapters of an expanded row`() {
        val updates = listOf(
            update(1, "Chapter 9"),
            update(1, "Chapter 8"),
            update(1, "Chapter 7", selected = true),
            update(1, "Chapter 6"),
            update(1, "Chapter 5"),
        )
        val keys = updates.toUpdateRows(emptySet(), foldRead = true).map { it.key }.toSet()
        val rows = updates.toUpdateRows(keys, foldRead = true)

        rows.itemsToSelect(2).map { it.update.chapterName } shouldBe listOf("Chapter 5", "Chapter 6", "Chapter 7")
        rows.itemsToSelect(1).size shouldBe 5
    }

    @Test
    fun `a row is downloaded once all its chapters are`() {
        combinedDownloadState(listOf(Download.State.DOWNLOADED, Download.State.DOWNLOADED)) shouldBe
            Download.State.DOWNLOADED
        combinedDownloadState(listOf(Download.State.DOWNLOADED, Download.State.NOT_DOWNLOADED)) shouldBe
            Download.State.NOT_DOWNLOADED
        combinedDownloadState(listOf(Download.State.QUEUE, Download.State.DOWNLOADING)) shouldBe
            Download.State.DOWNLOADING
    }

    private fun rows(vararg updates: UpdatesItem, foldRead: Boolean = true): List<String> {
        return updates.toList().toUpdateRows(emptySet(), foldRead).describe()
    }

    private fun List<UpdateRow>.describe() = map { row ->
        val names = row.items.joinToString { it.update.chapterName }
        when (row) {
            is UpdateRow.Day -> "day"
            is UpdateRow.Series -> "series $names"
            is UpdateRow.ReadFold -> "read $names"
            is UpdateRow.Chapter -> "chapter $names"
        }
    }

    private fun update(
        mangaId: Long,
        name: String,
        read: Boolean = false,
        daysAgo: Int = 0,
        selected: Boolean = false,
    ) = UpdatesItem(
        update = UpdatesWithRelations(
            mangaId = mangaId,
            mangaTitle = "Series $mangaId",
            chapterId = "$mangaId $name".hashCode().toLong(),
            chapterName = name,
            scanlator = null,
            chapterUrl = "",
            read = read,
            bookmark = false,
            lastPageRead = 0,
            sourceId = 0,
            dateFetch = Instant.fromEpochSeconds(1_700_000_000) - daysAgo.days,
            coverData = MangaCover(mangaId, 0, true, null, null),
        ),
        downloadStateProvider = { Download.State.NOT_DOWNLOADED },
        downloadProgressProvider = { 0 },
        selected = selected,
    )
}

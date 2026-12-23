package mihon.bandit.library

import eu.kanade.tachiyomi.data.track.model.TrackSearch
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SetReadingStatusTest {

    @Test
    fun `matches the one result with the title, whatever its case and punctuation`() {
        val results = listOf(result(1, "Paper Moons: Side Story"), result(2, "paper moons!"))

        SetReadingStatus.findMatch("Paper Moons", results)?.remote_id shouldBe 2
    }

    @Test
    fun `matches nothing when results share the title or none has it`() {
        val sharedTitle = listOf(result(1, "Paper Moons"), result(2, "Paper Moons"))

        SetReadingStatus.findMatch("Paper Moons", sharedTitle) shouldBe null
        SetReadingStatus.findMatch("Paper", sharedTitle) shouldBe null
        SetReadingStatus.findMatch("!?", listOf(result(1, "..."))) shouldBe null
    }

    private fun result(remoteId: Long, name: String) = TrackSearch.create(serviceId = 0).apply {
        remote_id = remoteId
        title = name
    }
}

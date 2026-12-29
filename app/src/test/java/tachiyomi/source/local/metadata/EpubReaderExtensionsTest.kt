package tachiyomi.source.local.metadata

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.datetime.TimeZoneContext
import mihon.core.archive.EpubReader
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.time.Instant

class EpubReaderExtensionsTest {

    private val fileDate = Instant.parse("2020-02-02T02:02:02Z")

    @ParameterizedTest
    @CsvSource(
        "2019-05-01T02:30:00+0530, 2019-04-30T21:00:00Z",
        "2019-05-01T02:30:00+05:30, 2019-04-30T21:00:00Z",
        "2019-05-01T00:00:00-05:00, 2019-05-01T05:00:00Z",
        "2019-05-01T00:00:00Z, 2019-05-01T00:00:00Z",
        "2019-05-01T02:30:00.5Z, 2019-05-01T02:30:00.5Z",
        // The start of the user's day
        "2019-05-01, 2019-05-01T00:00:00+12:00",
    )
    fun `a full date replaces the file's date`(date: String, expected: String) {
        readDate(date) shouldBe Instant.parse(expected)
    }

    private fun readDate(date: String): Instant {
        val xml = "<package><metadata><dc:date>$date</dc:date></metadata></package>"
        val reader = mockk<EpubReader> {
            every { getPackageHref() } returns "content.opf"
            every { getPackageDocument(any()) } returns Jsoup.parse(xml, "", Parser.xmlParser())
        }
        val chapter = SChapter.create().apply { date_upload = fileDate.toEpochMilliseconds() }

        reader.fillMetadata(SManga.create(), chapter, TimeZoneContext.System.get("Pacific/Auckland"))

        return Instant.fromEpochMilliseconds(chapter.date_upload)
    }
}

package tachiyomi.source.local.metadata

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.alternativeParsing
import mihon.core.archive.EpubReader

/**
 * Fills manga and chapter metadata using this epub file's metadata.
 */
fun EpubReader.fillMetadata(manga: SManga, chapter: SChapter, timeZone: TimeZone) {
    val ref = getPackageHref()
    val doc = getPackageDocument(ref)

    val title = doc.getElementsByTag("dc:title").first()
    val creator = doc.getElementsByTag("dc:creator").first()
    val description = doc.getElementsByTag("dc:description").first()
    var date = doc.getElementsByTag("dc:date").first()
    if (date == null) {
        date = doc.select("meta[property=dcterms:modified]").first()
    }

    creator?.text()?.let { manga.author = it }
    description?.text()?.let { manga.description = it }

    title?.text()?.let { chapter.name = it }

    doc.getElementsByTag("dc:publisher").eachText()
        .ifEmpty { listOfNotNull(creator?.text()) }
        .takeIf { it.isNotEmpty() }
        ?.let { chapter.scanlators = it }

    date?.text()?.let { text ->
        val instant = try {
            DATE_FORMAT.parse(text).toInstantUsingOffset()
        } catch (_: IllegalArgumentException) {
            LocalDate.Formats.ISO.parseOrNull(text)?.atStartOfDayIn(timeZone)
        }
        instant?.let { chapter.date_upload = it.toEpochMilliseconds() }
    }
}

private val DATE_FORMAT = DateTimeComponents.Format {
    dateTime(LocalDateTime.Formats.ISO)
    alternativeParsing({ offset(UtcOffset.Formats.FOUR_DIGITS) }) {
        offset(UtcOffset.Formats.ISO)
    }
}

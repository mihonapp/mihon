package tachiyomi.core.metadata.comicinfo

import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.serialization.XmlElement
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import nl.adaptivity.xmlutil.serialization.XmlValue
import java.util.Locale
import kotlin.math.roundToInt

const val COMIC_INFO_FILE = "ComicInfo.xml"

fun SManga.getComicInfo() = ComicInfo(
    series = ComicInfo.Series(title),
    summary = description?.let { ComicInfo.Summary(it) },
    writer = author?.let { ComicInfo.Writer(it) },
    penciller = artist?.let { ComicInfo.Penciller(it) },
    genre = genres.joinToString().ifEmpty { null }?.let { ComicInfo.Genre(it) },
    publishingStatus = ComicInfo.PublishingStatusTachiyomi(
        ComicInfoPublishingStatus.toComicInfoValue(status.toLong()),
    ),
    title = null,
    number = null,
    volume = null,
    web = null,
    languageISO = language?.let { ComicInfo.LanguageISO(it) },
    manga = readingMode?.toComicInfoManga(),
    ageRating = contentRating?.toComicInfoAgeRating(),
    communityRating = rating?.toComicInfoCommunityRating(),
    alternativeTitles = altTitles.toComicInfoAlternativeTitles(),
    localizedSeries = null,
    note = null,
    translator = null,
    inker = null,
    colorist = null,
    letterer = null,
    coverArtist = null,
    tags = null,
    year = null,
    month = null,
    day = null,
    categories = null,
    source = null,
)

fun SManga.copyFromComicInfo(comicInfo: ComicInfo) {
    comicInfo.series?.let { title = it.value }
    comicInfo.writer?.let { author = it.value }
    comicInfo.summary?.let { description = it.value }

    listOfNotNull(
        comicInfo.genre?.value,
        comicInfo.tags?.value,
        comicInfo.categories?.value,
    )
        .flatMap { it.split(", ") }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.let { genres = it }

    listOfNotNull(
        comicInfo.penciller?.value,
        comicInfo.inker?.value,
        comicInfo.colorist?.value,
        comicInfo.letterer?.value,
        comicInfo.coverArtist?.value,
    )
        .flatMap { it.split(", ") }
        .distinct()
        .joinToString(", ") { it.trim() }
        .takeIf { it.isNotEmpty() }
        ?.let { artist = it }

    comicInfo.languageISO?.value?.trim()?.takeIf { it.isNotEmpty() }?.let { language = it }
    comicInfo.manga?.toReadingMode()?.let { readingMode = it }
    comicInfo.ageRating?.toContentRating()?.let { contentRating = it }
    comicInfo.communityRating?.toRating()?.let { rating = it }

    listOfNotNull(comicInfo.localizedSeries?.value)
        .plus(comicInfo.alternativeTitles?.value?.lines().orEmpty())
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != title }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.let { altTitles = it }

    status = ComicInfoPublishingStatus.toSMangaValue(comicInfo.publishingStatus?.value)
}

/** Only right to left has a value of its own; "Yes" says the entry is manga without telling its direction. */
fun ComicInfo.Manga.toReadingMode(): SManga.ReadingMode? =
    SManga.ReadingMode.RightToLeft.takeIf { value == COMIC_INFO_MANGA_RIGHT_TO_LEFT }

fun SManga.ReadingMode.toComicInfoManga(): ComicInfo.Manga? =
    ComicInfo.Manga(COMIC_INFO_MANGA_RIGHT_TO_LEFT).takeIf { this == SManga.ReadingMode.RightToLeft }

private const val COMIC_INFO_MANGA_RIGHT_TO_LEFT = "YesAndRightToLeft"

fun SManga.ContentRating.toComicInfoAgeRating(): ComicInfo.AgeRating = ComicInfo.AgeRating(
    when (this) {
        SManga.ContentRating.Everyone -> "Everyone"
        SManga.ContentRating.Teen -> "Teen"
        SManga.ContentRating.Mature -> "Mature 17+"
        SManga.ContentRating.Adults -> "Adults Only 18+"
    },
)

fun ComicInfo.AgeRating.toContentRating(): SManga.ContentRating? = when (value.trim()) {
    "Early Childhood", "Everyone", "Everyone 10+", "G", "Kids to Adults", "PG" -> SManga.ContentRating.Everyone
    "Teen" -> SManga.ContentRating.Teen
    "M", "MA15+", "Mature 17+" -> SManga.ContentRating.Mature
    "Adults Only 18+", "R18+", "X18+" -> SManga.ContentRating.Adults
    else -> null
}

/** ComicInfo rates from 0 to 5, sources from 0 to 100. */
fun SManga.Rating.toComicInfoCommunityRating(): ComicInfo.CommunityRating =
    ComicInfo.CommunityRating(String.format(Locale.ROOT, "%.1f", score / 20.0))

fun ComicInfo.CommunityRating.toRating(): SManga.Rating? = value.trim().toDoubleOrNull()
    ?.takeIf { it in 0.0..5.0 }
    ?.let { SManga.Rating((it * 20).roundToInt()) }

fun List<String>.toComicInfoAlternativeTitles(): ComicInfo.AlternativeTitlesMihon? =
    takeIf { it.isNotEmpty() }?.let { ComicInfo.AlternativeTitlesMihon(it.joinToString("\n")) }

fun ComicInfo.Translator.toScanlators(): List<String> =
    value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

// https://anansi-project.github.io/docs/comicinfo/schemas/v2.0
@Suppress("UNUSED")
@Serializable
@XmlSerialName("ComicInfo", "", "")
data class ComicInfo(
    val title: Title?,
    val series: Series?,
    val number: Number?,
    val volume: Volume?,
    val summary: Summary?,
    val writer: Writer?,
    val penciller: Penciller?,
    val inker: Inker?,
    val colorist: Colorist?,
    val letterer: Letterer?,
    val coverArtist: CoverArtist?,
    val translator: Translator?,
    val genre: Genre?,
    val tags: Tags?,
    val web: Web?,
    val languageISO: LanguageISO?,
    val manga: Manga?,
    val ageRating: AgeRating?,
    val communityRating: CommunityRating?,
    val localizedSeries: LocalizedSeries?,
    val year: Year?,
    val month: Month?,
    val day: Day?,
    val publishingStatus: PublishingStatusTachiyomi?,
    val categories: CategoriesTachiyomi?,
    val source: SourceMihon?,
    val alternativeTitles: AlternativeTitlesMihon?,
    val note: NoteMihon?,
) {
    @XmlElement(false)
    @XmlSerialName("xmlns:xsd", "", "")
    val xmlSchema: String = "http://www.w3.org/2001/XMLSchema"

    @XmlElement(false)
    @XmlSerialName("xmlns:xsi", "", "")
    val xmlSchemaInstance: String = "http://www.w3.org/2001/XMLSchema-instance"

    @Serializable
    @XmlSerialName("Title", "", "")
    data class Title(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Series", "", "")
    data class Series(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Number", "", "")
    data class Number(@XmlValue(true) val value: String = "")

    // An integer in the spec, read as text so a volume like 1.5 doesn't fail the whole file
    @Serializable
    @XmlSerialName("Volume", "", "")
    data class Volume(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Summary", "", "")
    data class Summary(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Writer", "", "")
    data class Writer(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Penciller", "", "")
    data class Penciller(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Inker", "", "")
    data class Inker(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Colorist", "", "")
    data class Colorist(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Letterer", "", "")
    data class Letterer(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("CoverArtist", "", "")
    data class CoverArtist(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Translator", "", "")
    data class Translator(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Genre", "", "")
    data class Genre(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Tags", "", "")
    data class Tags(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Web", "", "")
    data class Web(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("LanguageISO", "", "")
    data class LanguageISO(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Manga", "", "")
    data class Manga(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("AgeRating", "", "")
    data class AgeRating(@XmlValue(true) val value: String = "")

    // A decimal in the spec, read as text so a malformed value doesn't fail the whole file
    @Serializable
    @XmlSerialName("CommunityRating", "", "")
    data class CommunityRating(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("LocalizedSeries", "", "")
    data class LocalizedSeries(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Year", "", "")
    data class Year(@XmlValue(true) val value: Int = -1)

    @Serializable
    @XmlSerialName("Month", "", "")
    data class Month(@XmlValue(true) val value: Int = -1)

    @Serializable
    @XmlSerialName("Day", "", "")
    data class Day(@XmlValue(true) val value: Int = -1)

    // The spec doesn't have a good field for this
    @Serializable
    @XmlSerialName("PublishingStatusTachiyomi", "http://www.w3.org/2001/XMLSchema", "ty")
    data class PublishingStatusTachiyomi(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Categories", "http://www.w3.org/2001/XMLSchema", "ty")
    data class CategoriesTachiyomi(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("SourceMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class SourceMihon(@XmlValue(true) val value: String = "")

    /** One title a line. */
    @Serializable
    @XmlSerialName("AlternativeTitlesMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class AlternativeTitlesMihon(@XmlValue(true) val value: String = "")

    // Taggers write their own text to the spec's Notes, which would show as the chapter's note
    @Serializable
    @XmlSerialName("NoteMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class NoteMihon(@XmlValue(true) val value: String = "")
}

enum class ComicInfoPublishingStatus(
    val comicInfoValue: String,
    val sMangaModelValue: Int,
) {
    ONGOING("Ongoing", SManga.ONGOING),
    COMPLETED("Completed", SManga.COMPLETED),
    LICENSED("Licensed", SManga.LICENSED),
    PUBLISHING_FINISHED("Publishing finished", SManga.PUBLISHING_FINISHED),
    CANCELLED("Cancelled", SManga.CANCELLED),
    ON_HIATUS("On hiatus", SManga.ON_HIATUS),
    DROPPED("Dropped", SManga.DROPPED),
    UPCOMING("Upcoming", SManga.UPCOMING),
    UNKNOWN("Unknown", SManga.UNKNOWN),
    ;

    companion object {
        fun toComicInfoValue(value: Long): String {
            return entries.firstOrNull { it.sMangaModelValue == value.toInt() }?.comicInfoValue
                ?: UNKNOWN.comicInfoValue
        }

        fun toSMangaValue(value: String?): Int {
            return entries.firstOrNull { it.comicInfoValue == value }?.sMangaModelValue
                ?: UNKNOWN.sMangaModelValue
        }
    }
}

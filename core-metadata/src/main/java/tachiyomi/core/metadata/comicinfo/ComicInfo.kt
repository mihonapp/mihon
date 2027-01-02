package tachiyomi.core.metadata.comicinfo

import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.serialization.XmlElement
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import nl.adaptivity.xmlutil.serialization.XmlValue
import kotlin.math.roundToInt

const val COMIC_INFO_FILE = "ComicInfo.xml"

fun SManga.getComicInfo() = ComicInfo(
    series = ComicInfo.Series(title),
    summary = description?.let { ComicInfo.Summary(it) },
    writer = author?.let { ComicInfo.Writer(it) },
    penciller = artist?.let { ComicInfo.Penciller(it) },
    genre = genres.joinToString().ifEmpty { null }?.let { ComicInfo.Genre(it) },
    languageISO = language?.let { ComicInfo.LanguageISO(it) },
    manga = readingMode?.toComicInfoManga(),
    ageRating = contentRating?.toComicInfoAgeRating(),
    communityRating = rating?.toComicInfoCommunityRating(),
    publishingStatus = ComicInfo.PublishingStatusTachiyomi(
        ComicInfoPublishingStatus.toComicInfoValue(status.toLong()),
    ),
    banner = banner?.let { ComicInfo.BannerMihon(it) },
    alternativeTitles = altTitles.map { ComicInfo.AlternativeTitleMihon(it) },
    originalLanguage = originalLanguage?.let { ComicInfo.OriginalLanguageMihon(it) },
    rating = rating?.let { ComicInfo.RatingMihon(it.score, it.votes) },
    stats = stats.takeIf { it != SManga.Stats() }?.let { ComicInfo.StatsMihon(it.views, it.likes, it.followers) },
    readingMode = readingMode?.let { ComicInfo.ReadingModeMihon(it.name) },
    links = externalLinks.map { ComicInfo.LinkMihon(it.label, it.language, it.url) },
    extraInfo = extraInfo.map { ComicInfo.ExtraInfoMihon(it.label, it.value) },
    trackers = trackers.map { (tracker, id) -> ComicInfo.TrackerMihon(tracker.name, id) },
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
    comicInfo.ageRating?.toContentRating()?.let { contentRating = it }
    (SManga.ReadingMode.entries.find { it.name == comicInfo.readingMode?.value } ?: comicInfo.manga?.toReadingMode())
        ?.let { readingMode = it }
    (comicInfo.rating?.let { SManga.Rating(it.score, it.votes) } ?: comicInfo.communityRating?.toRating())
        ?.let { rating = it }

    banner = comicInfo.banner?.value
    altTitles = comicInfo.alternativeTitles.map { it.value }
    originalLanguage = comicInfo.originalLanguage?.value
    comicInfo.stats?.let { stats = SManga.Stats(it.views, it.likes, it.followers) }
    externalLinks = comicInfo.links.map { SManga.ExternalLink(it.label, it.url, it.language) }
    extraInfo = comicInfo.extraInfo.map { SManga.ExtraInfo(it.label, it.value) }
    trackers = comicInfo.trackers
        .mapNotNull { saved -> SManga.Tracker.entries.find { it.name == saved.name }?.let { it to saved.id } }
        .toMap()

    status = ComicInfoPublishingStatus.toSMangaValue(comicInfo.publishingStatus?.value)
}

/** Only right to left has a value of its own; "Yes" says the entry is manga without telling its direction. */
private fun ComicInfo.Manga.toReadingMode(): SManga.ReadingMode? =
    SManga.ReadingMode.RightToLeft.takeIf { value == COMIC_INFO_MANGA_RIGHT_TO_LEFT }

private fun SManga.ReadingMode.toComicInfoManga(): ComicInfo.Manga? =
    ComicInfo.Manga(COMIC_INFO_MANGA_RIGHT_TO_LEFT).takeIf { this == SManga.ReadingMode.RightToLeft }

private const val COMIC_INFO_MANGA_RIGHT_TO_LEFT = "YesAndRightToLeft"

private fun SManga.ContentRating.toComicInfoAgeRating(): ComicInfo.AgeRating = ComicInfo.AgeRating(
    when (this) {
        SManga.ContentRating.Everyone -> "Everyone"
        SManga.ContentRating.Teen -> "Teen"
        SManga.ContentRating.Mature -> "Mature 17+"
        SManga.ContentRating.Adults -> "Adults Only 18+"
    },
)

private fun ComicInfo.AgeRating.toContentRating(): SManga.ContentRating? = when (value.trim()) {
    "Early Childhood", "Everyone", "Everyone 10+", "G", "Kids to Adults", "PG" -> SManga.ContentRating.Everyone
    "Teen" -> SManga.ContentRating.Teen
    "M", "MA15+", "Mature 17+" -> SManga.ContentRating.Mature
    "Adults Only 18+", "R18+", "X18+" -> SManga.ContentRating.Adults
    else -> null
}

// From 0.0 to 5.0 with one decimal, the exact score is in RatingMihon
private fun SManga.Rating.toComicInfoCommunityRating(): ComicInfo.CommunityRating =
    ComicInfo.CommunityRating(((score / 2.0).roundToInt() / 10.0).toString())

private fun ComicInfo.CommunityRating.toRating(): SManga.Rating? =
    value.trim().toDoubleOrNull()?.takeIf { it in 0.0..5.0 }?.let { SManga.Rating((it * 20).roundToInt()) }

fun ComicInfo.Translator.toScanlators(): List<String> =
    value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

// https://github.com/anansi-project/comicinfo/blob/main/drafts/v2.1/ComicInfo.xsd
// The schema is a sequence, so its elements have to stay in this order
@Suppress("UNUSED")
@Serializable
@XmlSerialName("ComicInfo", "", "")
data class ComicInfo(
    val title: Title? = null,
    val series: Series? = null,
    val number: Number? = null,
    val volume: Volume? = null,
    val summary: Summary? = null,
    val notes: Notes? = null,
    val year: Year? = null,
    val month: Month? = null,
    val day: Day? = null,
    val writer: Writer? = null,
    val penciller: Penciller? = null,
    val inker: Inker? = null,
    val colorist: Colorist? = null,
    val letterer: Letterer? = null,
    val coverArtist: CoverArtist? = null,
    val translator: Translator? = null,
    val genre: Genre? = null,
    val tags: Tags? = null,
    val web: Web? = null,
    val pageCount: PageCount? = null,
    val languageISO: LanguageISO? = null,
    val manga: Manga? = null,
    val seriesGroup: SeriesGroup? = null,
    val ageRating: AgeRating? = null,
    val communityRating: CommunityRating? = null,
    val publishingStatus: PublishingStatusTachiyomi? = null,
    val categories: CategoriesTachiyomi? = null,
    val source: SourceMihon? = null,
    val exactVolume: VolumeMihon? = null,
    val note: NoteMihon? = null,
    val chapterThumbnail: ChapterThumbnailMihon? = null,
    val chapterStats: ChapterStatsMihon? = null,
    val cover: CoverMihon? = null,
    val banner: BannerMihon? = null,
    val alternativeTitles: List<AlternativeTitleMihon> = emptyList(),
    val originalLanguage: OriginalLanguageMihon? = null,
    val rating: RatingMihon? = null,
    val stats: StatsMihon? = null,
    val readingMode: ReadingModeMihon? = null,
    val links: List<LinkMihon> = emptyList(),
    val extraInfo: List<ExtraInfoMihon> = emptyList(),
    val trackers: List<TrackerMihon> = emptyList(),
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
    @XmlSerialName("Notes", "", "")
    data class Notes(@XmlValue(true) val value: String = "")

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
    @XmlSerialName("PageCount", "", "")
    data class PageCount(@XmlValue(true) val value: Int = 0)

    @Serializable
    @XmlSerialName("LanguageISO", "", "")
    data class LanguageISO(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("SeriesGroup", "", "")
    data class SeriesGroup(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("AgeRating", "", "")
    data class AgeRating(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Manga", "", "")
    data class Manga(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("Year", "", "")
    data class Year(@XmlValue(true) val value: Int = -1)

    @Serializable
    @XmlSerialName("Month", "", "")
    data class Month(@XmlValue(true) val value: Int = -1)

    @Serializable
    @XmlSerialName("Day", "", "")
    data class Day(@XmlValue(true) val value: Int = -1)

    // A decimal in the spec, read as text so a malformed one doesn't fail the whole file
    @Serializable
    @XmlSerialName("CommunityRating", "", "")
    data class CommunityRating(@XmlValue(true) val value: String = "")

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

    @Serializable
    @XmlSerialName("VolumeMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class VolumeMihon(@XmlValue(true) val value: String = "")

    // Notes is "usually used to store information about the application that created the ComicInfo.xml file"
    // https://anansi-project.github.io/docs/comicinfo/documentation#notes
    @Serializable
    @XmlSerialName("NoteMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class NoteMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("ChapterThumbnailMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class ChapterThumbnailMihon(
        @XmlElement(false) val aspectRatio: Double = 1.0,
        @XmlValue(true) val url: String = "",
    )

    @Serializable
    @XmlSerialName("ChapterStatsMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class ChapterStatsMihon(
        @XmlElement(false) val views: Long? = null,
        @XmlElement(false) val likes: Long? = null,
    )

    @Serializable
    @XmlSerialName("CoverMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class CoverMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("BannerMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class BannerMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("AlternativeTitleMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class AlternativeTitleMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("OriginalLanguageMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class OriginalLanguageMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("RatingMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class RatingMihon(
        @XmlValue(true) val score: Int,
        @XmlElement(false) val votes: Int? = null,
    )

    @Serializable
    @XmlSerialName("StatsMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class StatsMihon(
        @XmlElement(false) val views: Long? = null,
        @XmlElement(false) val likes: Long? = null,
        @XmlElement(false) val followers: Long? = null,
    )

    @Serializable
    @XmlSerialName("ReadingModeMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class ReadingModeMihon(@XmlValue(true) val value: String = "")

    @Serializable
    @XmlSerialName("LinkMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class LinkMihon(
        @XmlElement(false) val label: String = "",
        @XmlElement(false) val language: String? = null,
        @XmlValue(true) val url: String = "",
    )

    @Serializable
    @XmlSerialName("ExtraInfoMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class ExtraInfoMihon(
        @XmlElement(false) val label: String = "",
        @XmlValue(true) val value: String = "",
    )

    @Serializable
    @XmlSerialName("TrackerMihon", "http://www.w3.org/2001/XMLSchema", "mh")
    data class TrackerMihon(
        @XmlElement(false) val name: String = "",
        @XmlValue(true) val id: String = "",
    )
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

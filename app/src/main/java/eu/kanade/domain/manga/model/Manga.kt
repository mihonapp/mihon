package eu.kanade.domain.manga.model

import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import mihon.domain.manga.model.toSManga
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.core.metadata.comicinfo.ComicInfoPublishingStatus
import tachiyomi.core.metadata.comicinfo.toComicInfoAgeRating
import tachiyomi.core.metadata.comicinfo.toComicInfoAlternativeTitles
import tachiyomi.core.metadata.comicinfo.toComicInfoCommunityRating
import tachiyomi.core.metadata.comicinfo.toComicInfoManga
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

// TODO: move these into the domain model
val Manga.readingMode: Long
    get() = viewerFlags and ReadingMode.MASK.toLong()

val Manga.readerOrientation: Long
    get() = viewerFlags and ReaderOrientation.MASK.toLong()

fun Manga.downloadedFilter(downloadedOnly: Boolean): TriState {
    if (downloadedOnly) return TriState.ENABLED_IS
    return when (downloadedFilterRaw) {
        Manga.CHAPTER_SHOW_DOWNLOADED -> TriState.ENABLED_IS
        Manga.CHAPTER_SHOW_NOT_DOWNLOADED -> TriState.ENABLED_NOT
        else -> TriState.DISABLED
    }
}

fun Manga.chaptersFiltered(downloadedOnly: Boolean): Boolean {
    return unreadFilter != TriState.DISABLED ||
        downloadedFilter(downloadedOnly) != TriState.DISABLED ||
        bookmarkedFilter != TriState.DISABLED ||
        lockedFilter != TriState.DISABLED
}

fun Manga.toSManga(): SManga = SManga.create().also {
    it.url = url
    it.title = title
    it.altTitles = altTitles
    it.artist = artist
    it.author = author
    it.description = description
    it.genres = genre.orEmpty()
    it.status = status.code
    it.thumbnail_url = thumbnailUrl
    it.banner = banner
    it.language = language
    it.contentRating = contentRating?.toSManga()
    it.rating = rating?.toSManga()
    it.originalLanguage = originalLanguage
    it.externalLinks = externalLinks.toSManga()
    it.extraInfo = extraInfo.toSManga()
    it.trackers = trackers.toSManga()
    it.stats = stats.toSManga()
    it.readingMode = preferredReadingMode?.toSManga()
    it.initialized = initialized
    it.memo = memo
}

fun Manga.hasCustomCover(coverCache: CoverCache): Boolean {
    return coverCache.hasCustomCover(id)
}

/**
 * Creates a ComicInfo instance based on the manga and chapter metadata.
 */
fun getComicInfo(
    manga: Manga,
    chapter: Chapter,
    urls: List<String>,
    categories: List<String>?,
    sourceName: String,
): ComicInfo {
    val date = chapter.dateUpload?.toLocalDateTime(TimeZone.currentSystemDefault())

    return ComicInfo(
        title = ComicInfo.Title(chapter.name),
        series = ComicInfo.Series(manga.title),
        number = chapter.number?.takeIf { chapter.isRecognizedNumber }?.let { ComicInfo.Number(it) },
        volume = chapter.volume?.takeIf { it.toIntOrNull() != null }?.let { ComicInfo.Volume(it) },
        web = ComicInfo.Web(urls.joinToString(" ")),
        languageISO = chapter.language?.let { ComicInfo.LanguageISO(it) },
        manga = manga.preferredReadingMode?.toSManga()?.toComicInfoManga(),
        ageRating = manga.contentRating?.toSManga()?.toComicInfoAgeRating(),
        communityRating = manga.rating?.toSManga()?.toComicInfoCommunityRating(),
        alternativeTitles = manga.altTitles.toComicInfoAlternativeTitles(),
        localizedSeries = null,
        note = chapter.note?.let { ComicInfo.NoteMihon(it) },
        summary = manga.description?.let { ComicInfo.Summary(it) },
        writer = manga.author?.let { ComicInfo.Writer(it) },
        penciller = manga.artist?.let { ComicInfo.Penciller(it) },
        translator = chapter.scanlators.joinToString().ifEmpty { null }?.let { ComicInfo.Translator(it) },
        genre = manga.genre?.let { ComicInfo.Genre(it.joinToString()) },
        publishingStatus = ComicInfo.PublishingStatusTachiyomi(
            ComicInfoPublishingStatus.toComicInfoValue(manga.status.code.toLong()),
        ),
        categories = categories?.let { ComicInfo.CategoriesTachiyomi(it.joinToString()) },
        source = ComicInfo.SourceMihon(sourceName),
        inker = null,
        colorist = null,
        letterer = null,
        coverArtist = null,
        tags = null,
        year = date?.year?.let { ComicInfo.Year(it) },
        month = date?.month?.number?.let { ComicInfo.Month(it) },
        day = date?.day?.let { ComicInfo.Day(it) },
    )
}

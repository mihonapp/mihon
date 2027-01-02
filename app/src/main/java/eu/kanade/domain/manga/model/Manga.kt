package eu.kanade.domain.manga.model

import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import mihon.domain.manga.model.toSManga
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.core.metadata.comicinfo.getComicInfo
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterStats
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
        removedFilter != TriState.DISABLED ||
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
    it.update_strategy = updateStrategy
    it.initialized = initialized
    it.memo = memo
}

fun Manga.hasCustomCover(coverCache: CoverCache): Boolean {
    return coverCache.hasCustomCover(id)
}

fun Manga.getComicInfo(urls: List<String>, categories: List<String>?, sourceName: String): ComicInfo {
    return toSManga().getComicInfo().copy(
        web = urls.toComicInfoWeb(),
        seriesGroup = categories?.let { ComicInfo.SeriesGroup(it.joinToString()) },
        categories = categories?.let { ComicInfo.CategoriesTachiyomi(it.joinToString()) },
        source = ComicInfo.SourceMihon(sourceName),
        cover = thumbnailUrl?.let { ComicInfo.CoverMihon(it) },
    )
}

fun ComicInfo.forChapter(chapter: Chapter, urls: List<String>, pageCount: Int): ComicInfo {
    val date = chapter.dateUpload?.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    val volume = chapter.volume?.toString()

    return copy(
        title = ComicInfo.Title(chapter.name),
        number = chapter.number?.let { ComicInfo.Number(it.toString()) },
        volume = volume?.takeIf { it.toIntOrNull() != null }?.let { ComicInfo.Volume(it) },
        notes = chapter.note?.let { ComicInfo.Notes(it) },
        year = date?.year?.let { ComicInfo.Year(it) },
        month = date?.month?.number?.let { ComicInfo.Month(it) },
        day = date?.day?.let { ComicInfo.Day(it) },
        translator = chapter.scanlator?.let { ComicInfo.Translator(it) },
        web = urls.toComicInfoWeb(),
        pageCount = ComicInfo.PageCount(pageCount),
        languageISO = chapter.language?.let { ComicInfo.LanguageISO(it) } ?: languageISO,
        exactVolume = volume?.takeIf { it.toIntOrNull() == null }?.let { ComicInfo.VolumeMihon(it) },
        note = chapter.note?.let { ComicInfo.NoteMihon(it) },
        chapterThumbnail = chapter.thumbnail?.let { ComicInfo.ChapterThumbnailMihon(it.aspectRatio, it.url) },
        chapterStats = chapter.stats.takeIf { it != ChapterStats() }
            ?.let { ComicInfo.ChapterStatsMihon(it.views, it.likes) },
    )
}

private fun List<String>.toComicInfoWeb(): ComicInfo.Web {
    return ComicInfo.Web(distinct().joinToString(" ") { it.replace(" ", "%20") })
}

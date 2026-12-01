package mihon.domain.manga.model

import eu.kanade.tachiyomi.source.model.SManga
import tachiyomi.domain.manga.model.ExternalLink
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRating
import tachiyomi.domain.manga.model.PreferredReadingMode

fun SManga.toDomainManga(sourceId: Long): Manga {
    return Manga.create().copy(
        url = url,
        title = title,
        altTitles = altTitles,
        artist = artist,
        author = author,
        description = description,
        genre = genres.ifEmpty { null },
        status = status.toLong(),
        thumbnailUrl = thumbnail_url,
        banner = banner,
        language = language?.ifEmpty { null }?.lowercase(),
        originalLanguage = originalLanguage?.ifEmpty { null }?.lowercase(),
        rating = rating?.toDomain(),
        preferredReadingMode = readingMode?.toDomain(),
        externalLinks = externalLinks.toDomain(),
        updateStrategy = update_strategy,
        initialized = initialized,
        memo = memo,
        source = sourceId,
    )
}

fun SManga.Rating.toDomain(): MangaRating = MangaRating(score.coerceIn(0, 100), votes?.takeIf { it >= 0 })

fun MangaRating.toSManga(): SManga.Rating = SManga.Rating(score, votes)

@JvmName("externalLinksToDomain")
fun List<SManga.ExternalLink>.toDomain(): List<ExternalLink> = filter { it.url.isNotBlank() }
    .map { ExternalLink(it.label, it.url, it.language?.lowercase()) }

@JvmName("externalLinksToSManga")
fun List<ExternalLink>.toSManga(): List<SManga.ExternalLink> = map {
    SManga.ExternalLink(it.label, it.url, it.language)
}

fun SManga.ReadingMode.toDomain(): PreferredReadingMode = when (this) {
    SManga.ReadingMode.RightToLeft -> PreferredReadingMode.RightToLeft
    SManga.ReadingMode.LeftToRight -> PreferredReadingMode.LeftToRight
    SManga.ReadingMode.LongStrip -> PreferredReadingMode.LongStrip
}

fun PreferredReadingMode.toSManga(): SManga.ReadingMode = when (this) {
    PreferredReadingMode.RightToLeft -> SManga.ReadingMode.RightToLeft
    PreferredReadingMode.LeftToRight -> SManga.ReadingMode.LeftToRight
    PreferredReadingMode.LongStrip -> SManga.ReadingMode.LongStrip
}

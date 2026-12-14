package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import mihon.core.common.extensions.JsonObjectEmptyBytes
import mihon.core.common.extensions.toInstantOrNull
import mihon.core.common.extensions.toJsonObject
import tachiyomi.domain.manga.model.ContentRating
import tachiyomi.domain.manga.model.ExternalLink
import tachiyomi.domain.manga.model.ExtraInfo
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaRating
import tachiyomi.domain.manga.model.MangaStats
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.manga.model.PreferredReadingMode
import kotlin.time.Instant

@Suppress("DEPRECATION")
@Serializable
class BackupManga(
    // in 1.x some of these values have different names
    @ProtoNumber(1) var source: Long,
    // url is called key in 1.x
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var title: String = "",
    @ProtoNumber(4) var artist: String? = null,
    @ProtoNumber(5) var author: String? = null,
    @ProtoNumber(6) var description: String? = null,
    @ProtoNumber(7) var genre: List<String> = emptyList(),
    @ProtoNumber(8) var status: Int = 0,
    // thumbnailUrl is called cover in 1.x
    @ProtoNumber(9) var thumbnailUrl: String? = null,
    // @ProtoNumber(10) val customCover: String = "", 1.x value, not used in 0.x
    // @ProtoNumber(11) val lastUpdate: Long = 0, 1.x value, not used in 0.x
    // @ProtoNumber(12) val lastInit: Long = 0, 1.x value, not used in 0.x
    @ProtoNumber(13) var dateAdded: Long = 0,
    @ProtoNumber(14) var viewer: Int = 0, // Replaced by viewer_flags
    // @ProtoNumber(15) val flags: Int = 0, 1.x value, not used in 0.x
    @ProtoNumber(16) var chapters: List<BackupChapter> = emptyList(),
    @ProtoNumber(17) var categories: List<Long> = emptyList(),
    @ProtoNumber(18) var tracking: List<BackupTracking> = emptyList(),
    // Bump by 100 for values that are not saved/implemented in 1.x but are used in 0.x
    @ProtoNumber(100) var favorite: Boolean = true,
    @ProtoNumber(101) var chapterFlags: Int = 0,
    // @ProtoNumber(102) var brokenHistory, legacy history model with non-compliant proto number
    @ProtoNumber(103) var viewer_flags: Int? = null,
    @ProtoNumber(104) var history: List<BackupHistory> = emptyList(),
    @ProtoNumber(105) var updateStrategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE,
    // @ProtoNumber(106) var lastModifiedAt: Long, artifact of the abandoned sync attempt
    @ProtoNumber(107) var favoriteModifiedAt: Long? = null,
    // Mihon values start here
    @ProtoNumber(108) var excludedScanlators: List<String> = emptyList(),
    // @ProtoNumber(109) var version: Long, artifact of the abandoned sync attempt
    @ProtoNumber(110) var notes: String = "",
    @ProtoNumber(111) var initialized: Boolean = false,
    @ProtoNumber(112) var memo: ByteArray = JsonObjectEmptyBytes,
    @ProtoNumber(113) var nextUpdate: Long = 0,
    @ProtoNumber(114) var altTitles: List<String> = emptyList(),
    @ProtoNumber(115) var banner: String? = null,
    @ProtoNumber(116) var language: String? = null,
    @ProtoNumber(117) var contentRating: Int? = null,
    @ProtoNumber(118) var score: Int? = null,
    @ProtoNumber(119) var readingMode: Int? = null,
    @ProtoNumber(120) var votes: Long? = null,
    @ProtoNumber(121) var originalLanguage: String? = null,
    @ProtoNumber(122) var externalLinks: List<BackupExternalLink> = emptyList(),
    @ProtoNumber(123) var trackers: Map<String, String> = emptyMap(),
    @ProtoNumber(124) var views: Long? = null,
    @ProtoNumber(125) var likes: Long? = null,
    @ProtoNumber(126) var followers: Long? = null,
    @ProtoNumber(127) var extraInfo: List<BackupExtraInfo> = emptyList(),
    @ProtoNumber(128) var customTitle: String? = null,
    @ProtoNumber(129) var customAuthor: String? = null,
    @ProtoNumber(130) var customArtist: String? = null,
    @ProtoNumber(131) var customDescription: String? = null,
    @ProtoNumber(132) var customGenre: List<String> = emptyList(),
    @ProtoNumber(133) var customStatus: Int? = null,
) {
    fun getMangaImpl(): Manga {
        return Manga.create().copy(
            url = this@BackupManga.url,
            title = this@BackupManga.title,
            artist = this@BackupManga.artist,
            author = this@BackupManga.author,
            description = this@BackupManga.description,
            genre = this@BackupManga.genre,
            status = MangaStatus.fromCode(this@BackupManga.status),
            thumbnailUrl = this@BackupManga.thumbnailUrl,
            altTitles = this@BackupManga.altTitles,
            banner = this@BackupManga.banner,
            language = this@BackupManga.language,
            contentRating = this@BackupManga.contentRating?.let(ContentRating::fromCode),
            rating = this@BackupManga.score?.let {
                MangaRating(it.coerceIn(0, 100), this@BackupManga.votes?.takeIf { votes -> votes >= 0 })
            },
            preferredReadingMode = this@BackupManga.readingMode?.let(PreferredReadingMode::fromCode),
            originalLanguage = this@BackupManga.originalLanguage?.lowercase(),
            externalLinks = this@BackupManga.externalLinks.map {
                ExternalLink(it.label, it.url, it.language?.lowercase())
            },
            extraInfo = this@BackupManga.extraInfo.map { ExtraInfo(it.label, it.value) },
            trackers = this@BackupManga.trackers
                .mapNotNull { (key, id) -> MangaTracker.fromKey(key)?.let { it to id } }
                .toMap(),
            stats = MangaStats(
                views = this@BackupManga.views?.takeIf { it >= 0 },
                likes = this@BackupManga.likes?.takeIf { it >= 0 },
                followers = this@BackupManga.followers?.takeIf { it >= 0 },
            ),
            source = this@BackupManga.source,
            // For libraries older than dateAdded, the favorite timestamp is the only record of when
            // an entry was added. It was written by a trigger in seconds, unlike dateAdded.
            favoriteAt = if (this@BackupManga.favorite) {
                this@BackupManga.dateAdded.toInstantOrNull()
                    ?: this@BackupManga.favoriteModifiedAt?.let { Instant.fromEpochSeconds(it) }
                    ?: Manga.UNKNOWN_FAVORITE_AT
            } else {
                null
            },
            viewerFlags = (this@BackupManga.viewer_flags ?: this@BackupManga.viewer).toLong(),
            chapterFlags = this@BackupManga.chapterFlags.toLong(),
            updateStrategy = this@BackupManga.updateStrategy,
            notes = this@BackupManga.notes,
            customTitle = this@BackupManga.customTitle,
            customAuthor = this@BackupManga.customAuthor,
            customArtist = this@BackupManga.customArtist,
            customDescription = this@BackupManga.customDescription,
            customGenre = this@BackupManga.customGenre.takeIf { it.isNotEmpty() },
            customStatus = this@BackupManga.customStatus?.let { MangaStatus.fromCode(it) },
            initialized = this@BackupManga.initialized,
            memo = this@BackupManga.memo.toJsonObject(),
            nextUpdate = this@BackupManga.nextUpdate.toInstantOrNull(),
        )
    }
}

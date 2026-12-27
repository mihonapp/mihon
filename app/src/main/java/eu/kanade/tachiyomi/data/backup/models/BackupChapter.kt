package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import mihon.core.common.extensions.JsonObjectEmptyBytes
import mihon.core.common.extensions.toByteArray
import mihon.core.common.extensions.toEpochMillisOrZero
import mihon.core.common.extensions.toInstantOrNull
import mihon.core.common.extensions.toJsonObject
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterStats
import tachiyomi.domain.chapter.model.ChapterThumbnail
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.chapter.service.ChapterRecognition
import kotlin.time.Instant

@Serializable
class BackupChapter(
    // in 1.x some of these values have different names
    // url is called key in 1.x
    @ProtoNumber(1) var url: String,
    @ProtoNumber(2) var name: String,
    @ProtoNumber(3) var scanlator: String? = null,
    @ProtoNumber(4) var read: Boolean = false,
    @ProtoNumber(5) var bookmark: Boolean = false,
    // lastPageRead is called progress in 1.x
    @ProtoNumber(6) var lastPageRead: Long = 0,
    @ProtoNumber(7) var dateFetch: Long = 0,
    @ProtoNumber(8) var dateUpload: Long = 0,
    // chapterNumber is called number is 1.x
    @ProtoNumber(9) var chapterNumber: Float = 0F,
    @ProtoNumber(10) var sourceOrder: Long = 0,
    // @ProtoNumber(11) var lastModifiedAt: Long, artifact of the abandoned sync attempt
    // @ProtoNumber(12) var version: Long, artifact of the abandoned sync attempt
    @ProtoNumber(13) var memo: ByteArray = JsonObjectEmptyBytes,
    @ProtoNumber(14) var volume: String? = null,
    @ProtoNumber(15) var number: String? = null,
    @ProtoNumber(16) var scanlators: List<String> = emptyList(),
    @ProtoNumber(17) var language: String? = null,
    @ProtoNumber(18) var contentAccess: Int = 0,
    @ProtoNumber(19) var note: String? = null,
    @ProtoNumber(20) var unlockAt: Long? = null,
    @ProtoNumber(21) var thumbnailUrl: String? = null,
    @ProtoNumber(22) var thumbnailAspectRatio: Double = 1.0,
    @ProtoNumber(23) var views: Long? = null,
    @ProtoNumber(24) var likes: Long? = null,
    @ProtoNumber(25) var hasMusic: Boolean = false,
    /**
     * When the reading state was decided on the device that wrote this, in seconds, so a correction
     * (marking chapters unread, or going back to an earlier one) can reach the other devices. Only
     * the sync writes it. Numbered far from the upstream fields so it can never collide with one
     * added there.
     */
    @ProtoNumber(500) var readModifiedAt: Long = 0,
) {
    fun toChapterImpl(): Chapter {
        return Chapter.create().copy(
            url = this@BackupChapter.url,
            name = this@BackupChapter.name,
            volume = this@BackupChapter.volume?.takeIf(Chapter.numberPattern::matches),
            number = this@BackupChapter.number?.takeIf(Chapter.numberPattern::matches)
                ?: ChapterRecognition.fromDouble(this@BackupChapter.chapterNumber.toDouble()),
            scanlators = this@BackupChapter.scanlators.ifEmpty { listOfNotNull(this@BackupChapter.scanlator) }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct(),
            language = this@BackupChapter.language,
            contentAccess = ContentAccess.of(
                this@BackupChapter.contentAccess,
                this@BackupChapter.unlockAt?.let(Instant::fromEpochMilliseconds),
            ),
            note = this@BackupChapter.note,
            thumbnail = ChapterThumbnail.of(this@BackupChapter.thumbnailUrl, this@BackupChapter.thumbnailAspectRatio),
            stats = ChapterStats(
                views = this@BackupChapter.views?.takeIf { it >= 0 },
                likes = this@BackupChapter.likes?.takeIf { it >= 0 },
            ),
            hasMusic = this@BackupChapter.hasMusic,
            read = this@BackupChapter.read,
            bookmark = this@BackupChapter.bookmark,
            // Only untrusted source of this value, and a truncating narrow can land negative
            lastPageRead = this@BackupChapter.lastPageRead.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            dateFetch = Instant.fromEpochMilliseconds(this@BackupChapter.dateFetch),
            dateUpload = this@BackupChapter.dateUpload.toInstantOrNull(),
            sourceOrder = this@BackupChapter.sourceOrder,
            memo = this@BackupChapter.memo.toJsonObject(),
        )
    }
}

fun Chapter.toBackupChapter() = BackupChapter(
    url = url,
    name = name,
    chapterNumber = chapterNumber.toFloat(),
    scanlator = scanlator,
    volume = volume,
    number = number,
    scanlators = scanlators,
    language = language,
    contentAccess = contentAccess.code,
    unlockAt = (contentAccess as? ContentAccess.Scheduled)?.unlockAt?.toEpochMilliseconds(),
    note = note,
    thumbnailUrl = thumbnail?.url,
    thumbnailAspectRatio = thumbnail?.aspectRatio ?: 1.0,
    views = stats.views,
    likes = stats.likes,
    hasMusic = hasMusic,
    read = read,
    bookmark = bookmark,
    lastPageRead = lastPageRead.toLong(),
    dateFetch = dateFetch.toEpochMilliseconds(),
    dateUpload = dateUpload.toEpochMillisOrZero(),
    sourceOrder = sourceOrder,
    memo = memo.toByteArray(),
)

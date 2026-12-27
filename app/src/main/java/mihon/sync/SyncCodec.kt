package mihon.sync

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import kotlinx.serialization.protobuf.ProtoBuf
import okio.buffer
import okio.gzip
import okio.sink
import okio.source
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Reads and writes the documents the sync keeps on Drive.
 *
 * Everything is an ordinary gzipped Mihon backup, so any file the sync produces can also be fed to
 * the normal restore screen if the sync is ever abandoned.
 */
@Inject
@SingleIn(AppScope::class)
class SyncCodec(
    private val protoBuf: ProtoBuf,
) {

    fun encode(backup: Backup): ByteArray {
        val raw = protoBuf.encodeToByteArray(Backup.serializer(), backup)
        val out = ByteArrayOutputStream()
        out.sink().gzip().buffer().use { it.write(raw) }
        return out.toByteArray()
    }

    fun decode(payload: ByteArray): Backup {
        val raw = payload.inputStream().source().gzip().buffer().use { it.readByteArray() }
        return protoBuf.decodeFromByteArray(Backup.serializer(), raw)
    }

    /**
     * Identifies a shard by what the user decided, ignoring everything else it carries.
     *
     * This digest is what decides whether a device publishes an entry, so two devices that agree on
     * every decision must arrive at the same one — otherwise each keeps handing the entry back to the
     * other on every round, for ever. The rule that keeps that true: a field the merge may decline to
     * take from the incoming side must not count here, because nothing could ever settle a
     * difference in it. Three kinds of field fall under that rule:
     *
     * - Bookkeeping particular to the device that wrote the shard. A merge rewrites the rows it
     *   touches, so modification times and version counters move on the receiving device, and the
     *   dates an entry was added or a chapter fetched were never shared to begin with.
     * - What the source or the tracker provides: titles, covers, descriptions, chapter names and
     *   numbering, a tracker's status and score. Each device refreshes those itself, and the merge
     *   keeps its own copy, so a refresh on one device used to ping-pong until the other refreshed
     *   too — and never stopped when the other lacked the extension.
     * - Order. Nothing imposes one on these rows, neither the queries that read them nor the restore
     *   that writes them.
     *
     * The fields are still published, and a device that does not have the entry yet still receives
     * every one of them: they are only left out of the comparison.
     */
    fun identityDigest(payload: ByteArray): String {
        val identity = Backup(backupManga = decode(payload).backupManga.map { it.toIdentity() })
        return digest(protoBuf.encodeToByteArray(Backup.serializer(), identity))
    }

    /**
     * Identifies a document by its content alone, whatever compressed it.
     *
     * Comparing the gzipped files instead made two devices whose zlib builds differ see a change
     * where there was none, and upload the same list again on every round.
     */
    fun contentDigest(backup: Backup): String = digest(protoBuf.encodeToByteArray(Backup.serializer(), backup))

    fun textDigest(text: String): String = digest(text.toByteArray())

    /**
     * The checksum Drive reports for a file with this content, to recognise it without a download.
     */
    fun md5(payload: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(payload).joinToString("") { "%02x".format(it) }

    /**
     * Built from the fields that count rather than by blanking the others, so a field the backup gains
     * later stays out until it is listed here.
     */
    private fun BackupManga.toIdentity() = BackupManga(
        source = source,
        url = url,
        favorite = favorite,
        favoriteModifiedAt = favoriteModifiedAt,
        viewer_flags = viewer_flags,
        chapterFlags = chapterFlags,
        notes = notes,
        categories = categories.sorted(),
        excludedScanlators = excludedScanlators.sorted(),
        history = history.sortedBy { it.url },
        tracking = tracking
            .map { it.toIdentity() }
            .sortedWith(compareBy({ it.syncId }, { it.mediaId })),
        chapters = chapters
            .map { it.toIdentity() }
            .sortedBy { it.url },
    )

    private fun BackupChapter.toIdentity() = BackupChapter(
        url = url,
        name = "",
        read = read,
        bookmark = bookmark,
        lastPageRead = lastPageRead,
        readModifiedAt = readModifiedAt,
    )

    /**
     * The binding and the furthest chapter read, the only parts of a track the merge takes from the
     * other side.
     */
    private fun BackupTracking.toIdentity() = BackupTracking(
        syncId = syncId,
        libraryId = libraryId,
        mediaId = mediaId,
        lastChapterRead = lastChapterRead,
    )

    private fun digest(payload: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
}

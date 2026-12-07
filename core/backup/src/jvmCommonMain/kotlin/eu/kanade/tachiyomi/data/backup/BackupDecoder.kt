package eu.kanade.tachiyomi.data.backup

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.protobuf.ProtoBuf
import okio.BufferedSource
import okio.IOException
import okio.buffer
import okio.gzip
import tachiyomi.core.common.storage.PlatformFile
import tachiyomi.i18n.MR

@Inject
class BackupDecoder(
    private val parser: ProtoBuf,
    private val stringProvider: BackupStringProvider,
) {
    /**
     * Decode everything but the entries of a potentially-gzipped backup, counting the entries without decoding them.
     */
    fun decodeMetadata(file: PlatformFile): Metadata {
        return decodeMetadata { file.openSource().buffer() }
    }

    /**
     * Decode everything but the entries of a potentially-gzipped backup, counting the entries without decoding them.
     */
    fun decodeMetadata(openSource: () -> BufferedSource): Metadata {
        return read(openSource) { reader ->
            orInvalid {
                var entryCount = 0
                while (reader.nextEntry()) {
                    reader.skipEntry()
                    entryCount++
                }
                Metadata(entryCount, reader.readMetadata())
            }
        }
    }

    /**
     * Like [decodeMetadata], but hands each entry to [onEntry] decoded as [entry], which can declare only the fields
     * it needs so the rest are skipped.
     */
    fun <T> decodeMetadata(
        file: PlatformFile,
        entry: DeserializationStrategy<T>,
        onEntry: (T) -> Unit,
    ): Metadata {
        return decodeMetadata({ file.openSource().buffer() }, entry, onEntry)
    }

    /**
     * Like [decodeMetadata], but hands each entry to [onEntry] decoded as [entry], which can declare only the fields
     * it needs so the rest are skipped.
     */
    fun <T> decodeMetadata(
        openSource: () -> BufferedSource,
        entry: DeserializationStrategy<T>,
        onEntry: (T) -> Unit,
    ): Metadata {
        return read(openSource) { reader ->
            var entryCount = 0
            while (orInvalid { reader.nextEntry() }) {
                onEntry(orInvalid { reader.readEntry(entry) })
                entryCount++
            }
            Metadata(entryCount, orInvalid { reader.readMetadata() })
        }
    }

    /**
     * Decode the entries of a potentially-gzipped backup one at a time.
     */
    fun decodeEntries(file: PlatformFile): Flow<BackupManga> {
        return decodeEntries { file.openSource().buffer() }
    }

    /**
     * Decode the entries of a potentially-gzipped backup one at a time.
     */
    fun decodeEntries(openSource: () -> BufferedSource): Flow<BackupManga> = flow {
        read(openSource) { reader ->
            while (orInvalid { reader.nextEntry() }) {
                emit(orInvalid { reader.readEntry() })
            }
        }
    }

    private inline fun <T> read(openSource: () -> BufferedSource, block: (BackupReader) -> T): T {
        return openSource().use { source ->
            val id1id2 = orInvalid {
                val peeked = source.peek().apply {
                    require(2)
                }
                peeked.readShort()
            }
            val backupSource: BufferedSource = when (id1id2.toInt()) {
                0x1f8b -> source.gzip().buffer() // 0x1f8b is gzip magic bytes
                MAGIC_JSON_SIGNATURE1, MAGIC_JSON_SIGNATURE2, MAGIC_JSON_SIGNATURE3 -> {
                    throw IOException(stringProvider.getString(MR.strings.invalid_backup_file_json))
                }
                else -> source
            }

            backupSource.use { block(BackupReader(it, parser)) }
        }
    }

    // Only around reading, so the JSON error above and anything thrown downstream of emit keep their own messages
    private inline fun <T> orInvalid(block: () -> T): T {
        return try {
            block()
        } catch (e: IOException) {
            throw IOException(stringProvider.getString(MR.strings.invalid_backup_file_unknown), e)
        }
    }

    data class Metadata(
        val entryCount: Int,
        val backup: Backup,
    )

    companion object {
        private const val MAGIC_JSON_SIGNATURE1 = 0x7b7d // `{}`
        private const val MAGIC_JSON_SIGNATURE2 = 0x7b22 // `{"`
        private const val MAGIC_JSON_SIGNATURE3 = 0x7b0a // `{\n`
    }
}

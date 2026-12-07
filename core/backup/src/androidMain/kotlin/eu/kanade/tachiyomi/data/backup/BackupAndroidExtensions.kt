package eu.kanade.tachiyomi.data.backup

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.DeserializationStrategy
import okio.BufferedSource
import okio.buffer
import okio.source

private fun openUriSource(context: Context, uri: Uri): () -> BufferedSource = {
    requireNotNull(context.contentResolver.openInputStream(uri)) {
        "Unable to open backup stream for $uri"
    }.source().buffer()
}

fun BackupDecoder.decodeMetadata(context: Context, uri: Uri): BackupDecoder.Metadata =
    decodeMetadata(openUriSource(context, uri))

fun <T> BackupDecoder.decodeMetadata(
    context: Context,
    uri: Uri,
    entry: DeserializationStrategy<T>,
    onEntry: (T) -> Unit,
): BackupDecoder.Metadata = decodeMetadata(openUriSource(context, uri), entry, onEntry)

fun BackupDecoder.decodeEntries(context: Context, uri: Uri): Flow<BackupManga> =
    decodeEntries(openUriSource(context, uri))

suspend fun BackupFileValidator.validate(context: Context, uri: Uri): BackupFileValidator.Results =
    validate(openUriSource(context, uri))

suspend fun BackupRestorer.restore(context: Context, uri: Uri, options: RestoreOptions) =
    restore(openUriSource(context, uri), options)

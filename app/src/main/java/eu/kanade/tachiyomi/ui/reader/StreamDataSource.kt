package eu.kanade.tachiyomi.ui.reader

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.EOFException
import java.io.InputStream

/** Plays what [openStream] gives, such as an entry of a downloaded archive, without extracting it. */
@UnstableApi
class StreamDataSource(private val openStream: () -> InputStream) : BaseDataSource(false) {

    private var stream: InputStream? = null
    private var uri: Uri? = null
    private var bytesRemaining = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        // Archive entries can only be read from the start, so a seek reopens the entry and skips to it
        val opened = openStream()
        stream = opened
        var toSkip = dataSpec.position
        while (toSkip > 0) {
            val skipped = opened.skip(toSkip)
            if (skipped <= 0) {
                if (opened.read() == -1) throw EOFException()
                toSkip--
            } else {
                toSkip -= skipped
            }
        }
        bytesRemaining = dataSpec.length
        transferStarted(dataSpec)
        return dataSpec.length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val lengthKnown = bytesRemaining != C.LENGTH_UNSET.toLong()
        val toRead = if (lengthKnown) minOf(length.toLong(), bytesRemaining).toInt() else length
        val read = stream!!.read(buffer, offset, toRead)
        if (read == -1) {
            if (lengthKnown) throw EOFException()
            return C.RESULT_END_OF_INPUT
        }
        if (lengthKnown) bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        stream?.close()
        stream = null
        transferEnded()
    }

    class Factory(private val openStream: () -> InputStream) : DataSource.Factory {
        override fun createDataSource(): DataSource = StreamDataSource(openStream)
    }
}

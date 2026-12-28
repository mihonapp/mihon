package mihon.core.translation

import java.io.File
import java.io.IOException

/**
 * A language model with several writers, which each continue a text of their own. It takes little longer to write a piece
 * of every text than a piece of one, as most of the time goes to fetching the model from memory.
 */
internal class LanguageModel(file: File, contextSize: Int, threadCount: Int, writerCount: Int) : AutoCloseable {

    private val handle = load(file.path.encodeToByteArray(), contextSize, threadCount, writerCount)

    init {
        if (handle == 0L) throw IOException("Unable to load ${file.name}")
    }

    /** Has all writers start with [opening] from now on, which takes no time if they already did. */
    fun readOpening(opening: String) {
        check(readOpening(handle, opening.encodeToByteArray())) { "Unable to read the text" }
    }

    /** Has [writer] continue a new text, which is [text] after the opening. */
    fun start(writer: Int, text: String) = start(handle, writer, text.encodeToByteArray())

    fun stop(writer: Int) = stop(handle, writer)

    /** Whether [writer] hasn't got to the end of its line yet. */
    fun isWriting(writer: Int): Boolean = isWriting(handle, writer)

    /** Has each writer that isn't done write a piece. */
    fun write() = check(write(handle)) { "Unable to read the text" }

    /** Returns the last piece of [writer], which may split a character. */
    fun lastWritten(writer: Int): ByteArray = lastWritten(handle, writer)

    override fun close() = free(handle)

    // JNI's own strings can't hold every character

    private external fun load(path: ByteArray, contextSize: Int, threadCount: Int, writerCount: Int): Long

    private external fun readOpening(handle: Long, text: ByteArray): Boolean

    private external fun start(handle: Long, writer: Int, text: ByteArray)

    private external fun stop(handle: Long, writer: Int)

    private external fun isWriting(handle: Long, writer: Int): Boolean

    private external fun write(handle: Long): Boolean

    private external fun lastWritten(handle: Long, writer: Int): ByteArray

    private external fun free(handle: Long)

    companion object {
        /** Whether the engine that runs models is built for this device. */
        val isSupported: Boolean by lazy {
            try {
                System.loadLibrary("languagemodel")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }
    }
}

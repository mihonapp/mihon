package mihon.core.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.StructStat
import com.hippo.unifile.UniFile
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.channels.ReadableByteChannel

class ZipWriter private constructor(
    val context: Context,
    private val pfd: ParcelFileDescriptor?,
    output: ((ByteBuffer) -> Unit)?,
) : Closeable {
    constructor(context: Context, file: UniFile) : this(context, file.openFileDescriptor(context, "wt"), null)

    /** [output] must consume each block before returning. */
    constructor(context: Context, output: (ByteBuffer) -> Unit) : this(context, null, output)

    private val archive = Archive.writeNew()
    private val entry = ArchiveEntry.new2(archive)
    private val buffer = ByteBuffer.allocateDirect(8192)

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.writeSetFormatZip(archive)
            Archive.writeZipSetCompressionStore(archive)
            if (pfd != null) {
                Archive.writeOpenFd(archive, pfd.fd)
            } else {
                Archive.writeSetBytesInLastBlock(archive, 1)
                Archive.writeOpen(archive, requireNotNull(output), null, { _, write, block -> write(block) }, null)
            }
        } catch (e: ArchiveException) {
            free()
            throw e
        }
    }

    fun write(file: UniFile) {
        file.openFileDescriptor(context, "r").use {
            val fd = it.fileDescriptor
            ArchiveEntry.clear(entry)
            ArchiveEntry.setPathnameUtf8(entry, file.name)
            val stat = Os.fstat(fd)
            ArchiveEntry.setStat(entry, stat.toArchiveStat())
            Archive.writeHeader(archive, entry)
            while (true) {
                buffer.clear()
                Os.read(fd, buffer)
                if (buffer.position() == 0) break
                buffer.flip()
                Archive.writeData(archive, buffer)
            }
            Archive.writeFinishEntry(archive)
        }
    }

    fun write(name: String, size: Long, source: ReadableByteChannel) {
        ArchiveEntry.clear(entry)
        ArchiveEntry.setPathnameUtf8(entry, name)
        ArchiveEntry.setSize(entry, size)
        ArchiveEntry.setFiletype(entry, ArchiveEntry.AE_IFREG)
        ArchiveEntry.setPerm(entry, READ_WRITE_PERM)
        Archive.writeHeader(archive, entry)
        var remaining = size
        while (remaining > 0) {
            buffer.clear()
            buffer.limit(minOf(buffer.capacity().toLong(), remaining).toInt())
            val count = source.read(buffer)
            check(count > 0) { "Incomplete ZIP entry: $name" }
            buffer.flip()
            Archive.writeData(archive, buffer)
            check(!buffer.hasRemaining()) { "Incomplete ZIP write: $name" }
            remaining -= count
        }
        Archive.writeFinishEntry(archive)
    }

    override fun close() {
        try {
            Archive.writeClose(archive)
        } finally {
            free()
        }
    }

    private fun free() {
        ArchiveEntry.free(entry)
        try {
            Archive.writeFree(archive)
        } finally {
            pfd?.close()
        }
    }
}

private const val READ_WRITE_PERM = 420 // 0644

private fun StructStat.toArchiveStat() = ArchiveEntry.StructStat().apply {
    stDev = st_dev
    stMode = st_mode
    stNlink = st_nlink.toInt()
    stUid = st_uid
    stGid = st_gid
    stRdev = st_rdev
    stSize = st_size
    stBlksize = st_blksize
    stBlocks = st_blocks
    stAtim = st_atime.toTimespec()
    stMtim = st_mtime.toTimespec()
    stCtim = st_ctime.toTimespec()
    stIno = st_ino
}

private fun Long.toTimespec() = ArchiveEntry.StructTimespec().also { it.tvSec = this }

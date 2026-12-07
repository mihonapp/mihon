package tachiyomi.core.common.storage

import okio.Sink
import okio.Source

interface PlatformFile {
    val name: String?
    val uriString: String
    val isDirectory: Boolean
    val isFile: Boolean

    fun exists(): Boolean
    fun listFiles(): List<PlatformFile>
    fun findFile(name: String): PlatformFile?
    fun createDirectory(name: String): PlatformFile?
    fun createFile(name: String): PlatformFile?
    fun delete(): Boolean
    fun renameTo(name: String): Boolean
    fun openSource(): Source
    fun openSink(): Sink
    fun lastModified(): Long
}

interface PlatformFileFactory {
    fun fromUri(uri: String): PlatformFile?
}

val PlatformFile.extension: String?
    get() = name?.substringAfterLast('.')

val PlatformFile.nameWithoutExtension: String?
    get() = name?.substringBeforeLast('.')

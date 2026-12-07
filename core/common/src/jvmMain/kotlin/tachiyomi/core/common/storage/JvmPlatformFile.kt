package tachiyomi.core.common.storage

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import okio.Sink
import okio.Source
import java.net.URI
import java.nio.file.Paths

class JvmPlatformFile(
    path: Path,
    val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PlatformFile {

    var path: Path = path
        private set

    override val name: String?
        get() = path.name.ifEmpty { null }

    override val uriString: String
        get() = path.toFile().toURI().toString()

    override val isDirectory: Boolean
        get() = fileSystem.metadataOrNull(path)?.isDirectory == true

    override val isFile: Boolean
        get() = fileSystem.metadataOrNull(path)?.isRegularFile == true

    override fun exists(): Boolean = fileSystem.exists(path)

    override fun listFiles(): List<PlatformFile> {
        if (!isDirectory) return emptyList()
        return try {
            fileSystem.list(path).map { JvmPlatformFile(it, fileSystem) }
        } catch (_: IOException) {
            emptyList()
        }
    }

    override fun findFile(name: String): PlatformFile? {
        if (!isDirectory) return null
        val child = path / name
        return if (fileSystem.exists(child)) JvmPlatformFile(child, fileSystem) else null
    }

    override fun createDirectory(name: String): PlatformFile? {
        val target = path / name
        return try {
            fileSystem.createDirectories(target)
            JvmPlatformFile(target, fileSystem)
        } catch (_: IOException) {
            null
        }
    }

    override fun createFile(name: String): PlatformFile? {
        val target = path / name
        return try {
            fileSystem.createDirectories(path)
            if (!fileSystem.exists(target)) {
                fileSystem.sink(target).close()
            }
            JvmPlatformFile(target, fileSystem)
        } catch (_: IOException) {
            null
        }
    }

    override fun delete(): Boolean {
        return try {
            if (!fileSystem.exists(path)) return false
            fileSystem.deleteRecursively(path)
            !fileSystem.exists(path)
        } catch (_: IOException) {
            false
        }
    }

    override fun renameTo(name: String): Boolean {
        val parent = path.parent ?: return false
        val target = parent / name
        if (!fileSystem.exists(path)) return false
        return try {
            fileSystem.atomicMove(path, target)
            path = target
            true
        } catch (_: IOException) {
            false
        }
    }

    override fun openSource(): Source = fileSystem.source(path)

    override fun openSink(): Sink {
        path.parent?.let { fileSystem.createDirectories(it) }
        return fileSystem.sink(path)
    }

    override fun lastModified(): Long = fileSystem.metadataOrNull(path)?.lastModifiedAtMillis ?: 0L
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class JvmPlatformFileFactory(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PlatformFileFactory {

    @Inject
    constructor() : this(FileSystem.SYSTEM)

    override fun fromUri(uri: String): PlatformFile? {
        return try {
            val resolved = if (uri.startsWith("file:")) {
                Paths.get(URI(uri)).toOkioPath()
            } else {
                uri.toPath()
            }
            JvmPlatformFile(resolved, fileSystem)
        } catch (_: Exception) {
            null
        }
    }
}

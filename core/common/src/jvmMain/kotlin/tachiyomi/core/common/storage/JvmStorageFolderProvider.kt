package tachiyomi.core.common.storage

import java.io.File

class JvmStorageFolderProvider(
    private val baseDir: File,
) : FolderProvider {

    override fun directory(): File = baseDir

    override fun path(): String = baseDir.toURI().toString()
}

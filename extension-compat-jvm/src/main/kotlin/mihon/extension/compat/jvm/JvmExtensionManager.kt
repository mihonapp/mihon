package mihon.extension.compat.jvm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class JvmExtensionManager(
    private val extensionsDir: File,
    private val loader: JvmExtensionLoader,
) : AutoCloseable {

    private val lock = Any()
    private val activeClassLoaders = LinkedHashMap<String, URLClassLoader>()

    private val _installedExtensions = MutableStateFlow<List<DesktopExtension>>(emptyList())
    val installedExtensions: StateFlow<List<DesktopExtension>> = _installedExtensions.asStateFlow()

    init {
        extensionsDir.mkdirs()
        reload()
    }

    fun installExtension(file: File): DesktopExtension = synchronized(lock) {
        require(file.isFile) { "Extension file does not exist: ${file.absolutePath}" }
        val ext = file.extension.lowercase()
        require(ext == "apk" || ext == "jar") { "Unsupported extension file: ${file.name}" }

        extensionsDir.mkdirs()
        val pkgName = loader.inspectPackageName(file)

        // Release any previous classloader and file for this package before overwriting.
        activeClassLoaders.remove(pkgName)?.let(::closeQuietly)
        _installedExtensions.value
            .filter { it.pkgName == pkgName }
            .forEach { oldExt -> oldExt.file.delete() }

        val targetFile = File(extensionsDir, "$pkgName.$ext")
        if (file.canonicalFile != targetFile.canonicalFile) {
            Files.copy(file.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }

        val result = loader.loadExtensionInternal(targetFile)
        result.classLoader?.let { activeClassLoaders[result.extension.pkgName] = it }

        val updated = _installedExtensions.value
            .filterNot { it.pkgName == result.extension.pkgName } + result.extension
        _installedExtensions.value = updated.sortedBy { it.name.lowercase() }
        result.extension
    }

    fun uninstallExtension(pkgName: String): Boolean = synchronized(lock) {
        val existing = _installedExtensions.value.firstOrNull { it.pkgName == pkgName }
            ?: return false

        activeClassLoaders.remove(pkgName)?.let(::closeQuietly)
        existing.file.delete()

        _installedExtensions.value = _installedExtensions.value.filterNot { it.pkgName == pkgName }
        true
    }

    fun reload() = synchronized(lock) {
        closeActiveClassLoaders()
        extensionsDir.mkdirs()

        val files = extensionsDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in setOf("apk", "jar") }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()

        val loaded = mutableListOf<DesktopExtension>()
        for (file in files) {
            val result = loader.loadExtensionInternal(file)
            result.classLoader?.let { activeClassLoaders[result.extension.pkgName] = it }
            loaded.add(result.extension)
        }

        _installedExtensions.value = loaded.sortedBy { it.name.lowercase() }
    }

    override fun close() = synchronized(lock) {
        closeActiveClassLoaders()
    }

    private fun closeActiveClassLoaders() {
        activeClassLoaders.values.forEach(::closeQuietly)
        activeClassLoaders.clear()
    }

    private fun closeQuietly(classLoader: URLClassLoader) {
        try {
            classLoader.close()
        } catch (_: Throwable) {
            // Best-effort cleanup
        }
    }
}

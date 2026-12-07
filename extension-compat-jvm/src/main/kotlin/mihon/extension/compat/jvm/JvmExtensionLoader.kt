package mihon.extension.compat.jvm

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import java.io.File
import java.net.URLClassLoader
import java.util.Properties
import java.util.zip.ZipFile

data class DesktopExtension(
    val pkgName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val isNsfw: Boolean,
    val libVersion: Double,
    val file: File,
    val sources: List<Source>,
    val loadError: Throwable? = null,
)

internal data class LoadedExtensionResult(
    val extension: DesktopExtension,
    val classLoader: URLClassLoader?,
)

class JvmExtensionLoader(
    private val dexToJarConverter: DexToJarConverter,
    private val parentClassLoader: ClassLoader = JvmExtensionLoader::class.java.classLoader,
) {

    fun loadExtension(file: File): DesktopExtension {
        return loadExtensionInternal(file).extension
    }

    internal fun loadExtensionInternal(file: File): LoadedExtensionResult {
        return when (file.extension.lowercase()) {
            "apk" -> loadApk(file)
            "jar" -> loadJar(file)
            else -> LoadedExtensionResult(
                extension = DesktopExtension(
                    pkgName = file.nameWithoutExtension,
                    name = file.nameWithoutExtension,
                    versionName = "",
                    versionCode = 0L,
                    isNsfw = false,
                    libVersion = 0.0,
                    file = file,
                    sources = emptyList(),
                    loadError = IllegalArgumentException("Unsupported extension file type: ${file.name}"),
                ),
                classLoader = null,
            )
        }
    }

    fun inspectPackageName(file: File): String {
        return when (file.extension.lowercase()) {
            "apk" -> ApkManifestReader.readFromApk(file).pkgName
            "jar" -> readJarProperties(file).getProperty("pkgName")?.takeIf { it.isNotBlank() }
                ?: file.nameWithoutExtension
            else -> file.nameWithoutExtension
        }
    }

    private fun loadApk(apkFile: File): LoadedExtensionResult {
        var metadata: ApkExtensionMetadata? = null
        var classLoader: URLClassLoader? = null
        return try {
            metadata = ApkManifestReader.readFromApk(apkFile)
            val jarFile = dexToJarConverter.convertApkToJar(apkFile)
            classLoader = URLClassLoader(arrayOf(jarFile.toURI().toURL()), parentClassLoader)
            val sources = instantiateSources(classLoader, metadata.sourceClassNames)
            LoadedExtensionResult(
                extension = DesktopExtension(
                    pkgName = metadata.pkgName,
                    name = metadata.label,
                    versionName = metadata.versionName,
                    versionCode = metadata.versionCode,
                    isNsfw = metadata.isNsfw,
                    libVersion = metadata.libVersion,
                    file = apkFile,
                    sources = sources,
                ),
                classLoader = classLoader,
            )
        } catch (e: Throwable) {
            closeQuietly(classLoader)
            LoadedExtensionResult(
                extension = DesktopExtension(
                    pkgName = metadata?.pkgName ?: apkFile.nameWithoutExtension,
                    name = metadata?.label ?: apkFile.nameWithoutExtension,
                    versionName = metadata?.versionName.orEmpty(),
                    versionCode = metadata?.versionCode ?: 0L,
                    isNsfw = metadata?.isNsfw ?: false,
                    libVersion = metadata?.libVersion ?: 0.0,
                    file = apkFile,
                    sources = emptyList(),
                    loadError = e,
                ),
                classLoader = null,
            )
        }
    }

    private fun loadJar(jarFile: File): LoadedExtensionResult {
        var pkgName = jarFile.nameWithoutExtension
        var name = jarFile.nameWithoutExtension
        var versionName = "1.0"
        var versionCode = 1L
        var isNsfw = false
        var libVersion = 1.4
        var classLoader: URLClassLoader? = null
        return try {
            val props = readJarProperties(jarFile)
            pkgName = props.getProperty("pkgName")?.takeIf { it.isNotBlank() } ?: pkgName
            name = props.getProperty("name")?.takeIf { it.isNotBlank() } ?: pkgName
            versionName = props.getProperty("versionName")?.takeIf { it.isNotBlank() } ?: versionName
            versionCode = props.getProperty("versionCode")?.toLongOrNull() ?: versionCode
            isNsfw = props.getProperty("isNsfw")?.lowercase() in setOf("1", "true")
            libVersion = props.getProperty("libVersion")?.toDoubleOrNull() ?: libVersion

            val sourceClassProp = props.getProperty("sourceClass")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException(
                    "JAR is missing 'sourceClass' in $JAR_PROPERTIES_PATH: ${jarFile.name}",
                )
            val classNames = sourceClassProp
                .split(';', ',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { if (it.startsWith(".")) "$pkgName$it" else it }

            classLoader = URLClassLoader(arrayOf(jarFile.toURI().toURL()), parentClassLoader)
            val sources = instantiateSources(classLoader, classNames)
            LoadedExtensionResult(
                extension = DesktopExtension(
                    pkgName = pkgName,
                    name = name,
                    versionName = versionName,
                    versionCode = versionCode,
                    isNsfw = isNsfw,
                    libVersion = libVersion,
                    file = jarFile,
                    sources = sources,
                ),
                classLoader = classLoader,
            )
        } catch (e: Throwable) {
            closeQuietly(classLoader)
            LoadedExtensionResult(
                extension = DesktopExtension(
                    pkgName = pkgName,
                    name = name,
                    versionName = versionName,
                    versionCode = versionCode,
                    isNsfw = isNsfw,
                    libVersion = libVersion,
                    file = jarFile,
                    sources = emptyList(),
                    loadError = e,
                ),
                classLoader = null,
            )
        }
    }

    private fun readJarProperties(jarFile: File): Properties {
        val props = Properties()
        ZipFile(jarFile).use { zip ->
            val entry = zip.getEntry(JAR_PROPERTIES_PATH)
                ?: throw IllegalArgumentException("JAR does not contain $JAR_PROPERTIES_PATH: ${jarFile.name}")
            zip.getInputStream(entry).use { props.load(it) }
        }
        return props
    }

    private fun instantiateSources(
        classLoader: ClassLoader,
        classNames: List<String>,
    ): List<Source> {
        return classNames.flatMap { className ->
            val clazz = Class.forName(className, false, classLoader)
            val instance = clazz.getDeclaredConstructor().newInstance()
            when (instance) {
                is Source -> listOf(instance)
                is SourceFactory -> instance.createSources()
                else -> throw IllegalArgumentException(
                    "Extension class $className does not implement Source or SourceFactory",
                )
            }
        }
    }

    private fun closeQuietly(classLoader: URLClassLoader?) {
        try {
            classLoader?.close()
        } catch (_: Throwable) {
            // Best-effort cleanup
        }
    }

    companion object {
        const val JAR_PROPERTIES_PATH: String = "META-INF/mihon-extension.properties"
    }
}

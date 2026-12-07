package mihon.extension.compat.jvm

import java.io.File
import java.util.zip.ZipFile

data class ApkExtensionMetadata(
    val pkgName: String,
    val versionCode: Long,
    val versionName: String,
    val label: String,
    val sourceClassNames: List<String>,
    val isNsfw: Boolean,
    val libVersion: Double,
)

object ApkManifestReader {

    private const val META_EXTENSION_CLASS = "tachiyomi.extension.class"
    private const val META_EXTENSION_FACTORY = "tachiyomi.extension.factory"
    private const val META_EXTENSION_NSFW = "tachiyomi.extension.nsfw"

    fun readFromApk(apkFile: File): ApkExtensionMetadata {
        ZipFile(apkFile).use { zip ->
            val manifestEntry = zip.getEntry("AndroidManifest.xml")
                ?: throw IllegalArgumentException("APK does not contain AndroidManifest.xml: ${apkFile.name}")
            val bytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
            return parseManifestXml(bytes)
        }
    }

    fun parseManifestXml(axmlBytes: ByteArray): ApkExtensionMetadata {
        val manifest = BinaryXmlParser.parse(axmlBytes)
        if (manifest.name != "manifest") {
            throw IllegalArgumentException("Expected <manifest> root element, found <${manifest.name}>")
        }

        val pkgName = manifest.attributes["package"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Manifest is missing 'package' attribute")
        val versionCode = manifest.attributes["versionCode"]?.toLongOrNull() ?: 1L
        val versionName = manifest.attributes["versionName"].orEmpty()

        val application = manifest.children.firstOrNull { it.name == "application" }
        val rawLabel = application?.attributes?.get("label")
        val label = rawLabel
            ?.takeIf { it.isNotBlank() && !it.startsWith("@") }
            ?: pkgName.substringAfterLast('.')

        val metaData = application?.children
            ?.filter { it.name == "meta-data" }
            ?.associate { elem ->
                elem.attributes["name"].orEmpty() to elem.attributes["value"].orEmpty()
            }
            .orEmpty()

        val rawClasses = buildList {
            metaData[META_EXTENSION_CLASS]?.let { add(it) }
            metaData[META_EXTENSION_FACTORY]?.let { add(it) }
        }
            .flatMap { it.split(';', ',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { className ->
                if (className.startsWith(".")) "$pkgName$className" else className
            }
            .distinct()

        val nsfwValue = metaData[META_EXTENSION_NSFW]?.trim()?.lowercase()
        val isNsfw = nsfwValue == "1" || nsfwValue == "true"

        val libVersion = parseLibVersion(versionName)

        return ApkExtensionMetadata(
            pkgName = pkgName,
            versionCode = versionCode,
            versionName = versionName,
            label = label,
            sourceClassNames = rawClasses,
            isNsfw = isNsfw,
            libVersion = libVersion,
        )
    }

    private fun parseLibVersion(versionName: String): Double {
        val parts = versionName.split('.')
        if (parts.size >= 2) {
            "${parts[0]}.${parts[1]}".toDoubleOrNull()?.let { return it }
        }
        return versionName.toDoubleOrNull() ?: 1.4
    }
}

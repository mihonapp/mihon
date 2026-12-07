package mihon.extension.compat.jvm

import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.MultiDexFileReader
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Translates DEX bytecode inside an Android extension `.apk` into a JVM `.jar` cached by SHA-256 hash.
 */
class DexToJarConverter(
    cacheDir: File,
) {
    private val jarCacheDir: File = File(cacheDir, "ext-jars")

    fun convertApkToJar(apkFile: File): File {
        require(apkFile.isFile) { "APK file does not exist: ${apkFile.absolutePath}" }
        jarCacheDir.mkdirs()

        val hash = sha256Hex(apkFile)
        val cachedJar = File(jarCacheDir, "$hash-v8.jar")
        if (cachedJar.isFile && cachedJar.length() > 0L) {
            return cachedJar
        }

        // Verify the APK contains at least one classes*.dex entry before invoking dex2jar.
        val hasDex = ZipFile(apkFile).use { zip ->
            zip.entries().asSequence().any { entry ->
                !entry.isDirectory && entry.name.startsWith("classes") && entry.name.endsWith(".dex")
            }
        }
        require(hasDex) { "APK contains no classes*.dex entries: ${apkFile.name}" }

        val tempJar = File(jarCacheDir, "$hash.${System.nanoTime()}.tmp.jar")
        try {
            val reader = R8ConstructorRepair.wrap(MultiDexFileReader.open(apkFile.readBytes()))
            // dontSanitizeNames preserves Kotlin value-class mangled method names (e.g. getZERO-UwyO8pc).
            Dex2jar.from(reader)
                .skipDebug(true)
                .dontSanitizeNames(true)
                .to(tempJar.toPath())
            Files.move(
                tempJar.toPath(),
                cachedJar.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
            return cachedJar
        } catch (e: Throwable) {
            tempJar.delete()
            throw e
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

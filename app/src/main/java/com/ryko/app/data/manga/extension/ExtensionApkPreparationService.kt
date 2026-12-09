package com.ryko.app.data.manga.extension

import com.ryko.app.data.manga.MangaDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Downloads a catalogue-listed extension into app-private staging and verifies it.
 *
 * This class deliberately does not install, load, or execute APK code. A later
 * installation/runtime stage must consume only the returned verified file.
 */
class ExtensionApkPreparationService(
    private val dao: MangaDao,
    private val stagingDirectory: File,
    private val inspector: ExtensionApkInspector,
    private val client: OkHttpClient = defaultClient
) {
    suspend fun downloadAndVerify(
        repositoryId: String,
        extension: AvailableMangaExtension
    ): File = withContext(Dispatchers.IO) {
        require(extension.explicitlySafe) {
            "Only extensions explicitly marked SAFE by the catalogue parser can be prepared."
        }
        require(extension.packageName.matches(PACKAGE_NAME)) {
            "Extension package name is invalid."
        }
        require(extension.versionCode > 0L) {
            "Extension version code is invalid."
        }
        require(extension.apkUrl.startsWith("https://", ignoreCase = true)) {
            "Extension APK downloads must use HTTPS."
        }

        val repository = dao.getExtensionRepository(repositoryId)
            ?: throw IllegalStateException("Extension repository was not found.")
        require(repository.enabled && repository.isTrusted) {
            "Enable and trust this repository before downloading its extensions."
        }
        val fingerprint = repository.signingKeyFingerprint
            ?: throw IllegalStateException("Trusted repository signing fingerprint is missing.")
        val catalogueEntry = dao.getExtensionCatalogEntry(repositoryId, extension.packageName)
            ?: throw IllegalStateException("Extension is not present in the latest trusted catalogue.")
        require(catalogueEntry.explicitlySafe && extension.explicitlySafe) {
            "Only explicitly SAFE catalogue entries can be prepared."
        }
        require(catalogueEntry.versionCode == extension.versionCode &&
            catalogueEntry.versionName == extension.versionName &&
            catalogueEntry.extensionLib == extension.extensionLib &&
            catalogueEntry.apkUrl == extension.apkUrl
        ) {
            "Extension details do not match the latest trusted catalogue."
        }
        require(extension.sources.isNotEmpty()) {
            "This extension has no eligible SAFE sources."
        }
        val storedSources = dao.getSourcesForRepository(repositoryId)
        val storedSafeSources = storedSources.filter {
            it.packageName == extension.packageName && !it.isNsfw
        }.map { it.id }.toSet()
        require(extension.sources.all { it.id in storedSafeSources }) {
            "One or more extension sources are not in the latest SAFE catalogue."
        }

        if (!stagingDirectory.exists() && !stagingDirectory.mkdirs()) {
            throw IOException("Could not create the private extension staging directory.")
        }
        val fileStem = "${extension.packageName}_${extension.versionCode}"
        val target = File(stagingDirectory, "$fileStem.apk")
        val temporary = File(stagingDirectory, "$fileStem.apk.part")
        temporary.delete()

        try {
            val request = Request.Builder()
                .url(extension.apkUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                .header("User-Agent", "Ryko-Android/1.0 (verified extension download)")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Extension download failed (HTTP ${response.code}).")
                }
                if (!response.request.url.isHttps) {
                    throw IOException("Extension download redirected to a non-HTTPS URL.")
                }
                val body = response.body
                    ?: throw IOException("Extension download returned an empty response.")
                val declaredLength = body.contentLength()
                if (declaredLength == 0L || declaredLength > MAX_APK_BYTES) {
                    throw IOException("Extension APK is empty or exceeds the download size limit.")
                }
                body.byteStream().use { input ->
                    temporary.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_APK_BYTES) {
                                throw IOException("Extension APK exceeds the download size limit.")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }

            if (!temporary.isFile || temporary.length() <= 0L) {
                throw IOException("Extension APK download was empty.")
            }
            val inspected = inspector.inspect(temporary)
                ?: throw IOException("Downloaded file is not a readable Android extension APK.")
            when (val result = ExtensionApkVerifier.verify(
                actual = inspected,
                expected = ExpectedExtensionApk(
                    packageName = extension.packageName,
                    versionCode = extension.versionCode,
                    extensionLib = extension.extensionLib,
                    repositorySigningFingerprint = fingerprint,
                    explicitlySafe = extension.explicitlySafe
                )
            )) {
                is ExtensionApkVerification.Accepted -> Unit
                is ExtensionApkVerification.Rejected -> throw SecurityException(result.reason)
            }

            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace the previous staged extension APK.")
            }
            if (!temporary.renameTo(target)) {
                throw IOException("Could not finalize the verified extension APK.")
            }
            target
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    companion object {
        private const val MAX_APK_BYTES = 100L * 1024L * 1024L
        private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        private val defaultClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(2, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }
}

package com.ryko.app.data.manga.extension

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.ryko.app.data.manga.MangaDao
import java.security.MessageDigest

data class InstalledMangaExtension(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val extensionLib: String,
    val signingFingerprints: Set<String>,
    val lastUpdatedAt: Long,
    val sourceCount: Int,
    val updateAvailable: Boolean,
    val repositoryName: String
)

/**
 * Reconciles Android's installed-package inventory with Ryko's explicitly SAFE,
 * trusted repository catalogue. It never loads extension code.
 */
class InstalledExtensionRegistry(
    context: Context,
    private val dao: MangaDao
) {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager

    suspend fun scanAndSync(): List<InstalledMangaExtension> {
        val repositories = dao.getAllExtensionRepositories()
            .filter { it.enabled && it.isTrusted && it.pendingSigningKeyFingerprint == null }
            .associateBy { it.id }
        val catalogue = dao.getAllExtensionCatalogEntries()
            .filter { it.explicitlySafe && it.repositoryId in repositories }
            .groupBy { it.packageName }

        val discovered = queryInstalledPackages()
            .mapNotNull(::readExtensionPackage)
            .mapNotNull { installed ->
                val trustedEntry = catalogue[installed.packageName]
                    ?.firstOrNull { entry ->
                        val repository = repositories[entry.repositoryId] ?: return@firstOrNull false
                        val expected = normalizeFingerprint(repository.signingKeyFingerprint)
                        expected != null && installed.signingFingerprints.contains(expected) &&
                            entry.extensionLib == installed.extensionLib
                    } ?: return@mapNotNull null

                val sourceCount = dao.getSourcesForRepository(trustedEntry.repositoryId)
                    .count { it.packageName == installed.packageName && !it.isNsfw }
                InstalledMangaExtension(
                    packageName = installed.packageName,
                    name = trustedEntry.name.ifBlank { installed.name },
                    versionName = installed.versionName,
                    versionCode = installed.versionCode,
                    extensionLib = installed.extensionLib,
                    signingFingerprints = installed.signingFingerprints,
                    lastUpdatedAt = installed.lastUpdatedAt,
                    sourceCount = sourceCount,
                    updateAvailable = installed.versionCode < trustedEntry.versionCode,
                    repositoryName = repositories[trustedEntry.repositoryId]?.name.orEmpty()
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase() }

        val installedNames = discovered.map { it.packageName }.toSet()
        dao.clearInstalledSourceFlags()
        installedNames.forEach { dao.setPackageInstalled(it, true) }
        return discovered
    }

    private fun queryInstalledPackages(): List<PackageInfo> {
        val flags = PackageManager.GET_META_DATA or PackageManager.GET_CONFIGURATIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledPackages(flags)
        }
    }

    private fun readExtensionPackage(info: PackageInfo): PackageIdentity? {
        if (info.reqFeatures.orEmpty().none { it.name == EXTENSION_FEATURE }) return null
        val appInfo = info.applicationInfo ?: return null
        val metadata = appInfo.metaData ?: return null
        val versionName = info.versionName?.takeIf { it.isNotBlank() } ?: return null
        val libVersion = metadata.get(METADATA_EXTENSION_LIB)?.toString()?.toDoubleOrNull()
            ?: versionName.substringBeforeLast('.').toDoubleOrNull()
            ?: return null
        if (libVersion !in MIN_EXTENSION_LIB..MAX_EXTENSION_LIB) return null
        if (metadata.getString(METADATA_SOURCE_CLASS).isNullOrBlank()) return null
        val warning = metadata.get(METADATA_CONTENT_WARNING)?.toString()?.toIntOrNull() ?: 0
        val legacyNsfw = metadata.get(METADATA_NSFW)?.toString()?.toIntOrNull() == 1
        if (warning > 0 || legacyNsfw) return null
        val fingerprints = signingFingerprints(info)
        if (fingerprints.isEmpty()) return null
        val label = runCatching { packageManager.getApplicationLabel(appInfo).toString() }
            .getOrDefault(info.packageName)
            .substringAfter(": ")
            .ifBlank { info.packageName }
        return PackageIdentity(
            packageName = info.packageName,
            name = metadata.getString(METADATA_NAME)?.takeIf { it.isNotBlank() } ?: label,
            versionName = versionName,
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            extensionLib = libVersion.toString(),
            signingFingerprints = fingerprints,
            lastUpdatedAt = info.lastUpdateTime
        )
    }

    @Suppress("DEPRECATION")
    private fun signingFingerprints(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        } else {
            info.signatures
        }
        return signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun normalizeFingerprint(value: String?): String? = value
        ?.filterNot { it == ':' || it == ' ' }
        ?.lowercase()
        ?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }

    private data class PackageIdentity(
        val packageName: String,
        val name: String,
        val versionName: String,
        val versionCode: Long,
        val extensionLib: String,
        val signingFingerprints: Set<String>,
        val lastUpdatedAt: Long
    )

    companion object {
        private const val EXTENSION_FEATURE = "tachiyomi.extension"
        private const val METADATA_SOURCE_CLASS = "tachiyomi.extension.class"
        private const val METADATA_NAME = "tachiyomix.name"
        private const val METADATA_EXTENSION_LIB = "tachiyomix.extensionLib"
        private const val METADATA_CONTENT_WARNING = "tachiyomix.contentWarning"
        private const val METADATA_NSFW = "tachiyomi.extension.nsfw"
        private const val MIN_EXTENSION_LIB = 1.3
        private const val MAX_EXTENSION_LIB = 1.6
    }
}

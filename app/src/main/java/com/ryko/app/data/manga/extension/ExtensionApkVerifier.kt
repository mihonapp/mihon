package com.ryko.app.data.manga.extension

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

data class ExpectedExtensionApk(
    val packageName: String,
    val versionCode: Long,
    val extensionLib: String,
    val repositorySigningFingerprint: String,
    val explicitlySafe: Boolean
)

data class InspectedExtensionApk(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val extensionLib: String,
    val hasExtensionFeature: Boolean,
    val hasSourceClass: Boolean,
    val isNsfw: Boolean,
    val signatureFingerprints: Set<String>
)

sealed interface ExtensionApkVerification {
    data class Accepted(val identity: InspectedExtensionApk) : ExtensionApkVerification
    data class Rejected(val reason: String) : ExtensionApkVerification
}

/**
 * Reads APK package metadata without installing or executing its code.
 * The caller must still require an explicitly SAFE catalogue entry.
 */
class ExtensionApkInspector(private val packageManager: PackageManager) {
    fun inspect(apk: File): InspectedExtensionApk? {
        if (!apk.isFile || apk.length() <= 0L) return null
        val flags = PackageManager.GET_META_DATA or PackageManager.GET_CONFIGURATIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
        val info = getArchiveInfo(apk, flags) ?: return null
        val appInfo = info.applicationInfo ?: return null
        val metadata = appInfo.metaData
        val signatures = signingCertificates(info)
        val libVersion = metadata?.get("tachiyomix.extensionLib")?.toString()?.toDoubleOrNull()
            ?: info.versionName?.substringBeforeLast('.')?.toDoubleOrNull()
            ?: return null
        val contentWarning = metadata?.get("tachiyomix.contentWarning")?.toString()?.toIntOrNull() ?: 0
        val legacyNsfw = metadata?.get("tachiyomi.extension.nsfw")?.toString()?.toIntOrNull() == 1
        return InspectedExtensionApk(
            packageName = info.packageName,
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            versionName = info.versionName.orEmpty(),
            extensionLib = libVersion.toString(),
            hasExtensionFeature = info.reqFeatures.orEmpty().any { it.name == "tachiyomi.extension" },
            hasSourceClass = !metadata?.getString("tachiyomi.extension.class").isNullOrBlank(),
            isNsfw = contentWarning > 0 || legacyNsfw,
            signatureFingerprints = signatures
        )
    }

    @Suppress("DEPRECATION")
    private fun getArchiveInfo(file: File, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else {
            packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }

    @Suppress("DEPRECATION")
    private fun signingCertificates(info: PackageInfo): Set<String> {
        val certificates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) signing.apkContentsSigners
            else signing.signingCertificateHistory
        } else {
            info.signatures
        }
        return certificates.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }.toSet()
    }
}

object ExtensionApkVerifier {
    fun verify(
        actual: InspectedExtensionApk,
        expected: ExpectedExtensionApk
    ): ExtensionApkVerification {
        if (!expected.explicitlySafe) return ExtensionApkVerification.Rejected("Only explicitly SAFE catalogue entries can be installed.")
        if (actual.packageName != expected.packageName) return ExtensionApkVerification.Rejected("APK package name does not match the catalogue.")
        if (actual.versionCode != expected.versionCode) return ExtensionApkVerification.Rejected("APK version code does not match the catalogue.")
        if (!actual.hasExtensionFeature || !actual.hasSourceClass) return ExtensionApkVerification.Rejected("APK is missing required extension metadata.")
        if (actual.isNsfw) return ExtensionApkVerification.Rejected("NSFW or content-warning extensions are blocked.")
        if (!isCompatibleLibrary(actual.extensionLib) || !isCompatibleLibrary(expected.extensionLib) ||
            actual.extensionLib != expected.extensionLib
        ) return ExtensionApkVerification.Rejected("Extension library version is unsupported or does not match the catalogue.")
        val expectedFingerprint = normalizeFingerprint(expected.repositorySigningFingerprint)
            ?: return ExtensionApkVerification.Rejected("Repository signing fingerprint is malformed.")
        if (actual.signatureFingerprints.none { normalizeFingerprint(it) == expectedFingerprint }) {
            return ExtensionApkVerification.Rejected("APK signing certificate does not match the trusted repository.")
        }
        return ExtensionApkVerification.Accepted(actual)
    }

    private fun isCompatibleLibrary(value: String): Boolean {
        val match = Regex("""^(\d+)\.(\d+)(?:\.\d+)?$""").matchEntire(value.trim()) ?: return false
        return match.groupValues[1].toIntOrNull() == 1 &&
            (match.groupValues[2].toIntOrNull() ?: return false) in 3..6
    }

    private fun normalizeFingerprint(value: String): String? {
        val normalized = value.filterNot { it == ':' || it == ' ' }.lowercase()
        return normalized.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }
    }
}

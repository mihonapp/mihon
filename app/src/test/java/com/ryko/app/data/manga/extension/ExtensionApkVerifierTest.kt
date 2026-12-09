package com.ryko.app.data.manga.extension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionApkVerifierTest {
    private val fingerprint = "a".repeat(64)

    private val expected = ExpectedExtensionApk(
        packageName = "org.example.safe",
        versionCode = 17L,
        extensionLib = "1.6",
        repositorySigningFingerprint = fingerprint,
        explicitlySafe = true
    )

    private val actual = InspectedExtensionApk(
        packageName = "org.example.safe",
        versionCode = 17L,
        versionName = "1.6.0",
        extensionLib = "1.6",
        hasExtensionFeature = true,
        hasSourceClass = true,
        isNsfw = false,
        signatureFingerprints = setOf(fingerprint)
    )

    @Test
    fun acceptsMatchingSafeSignedExtension() {
        assertTrue(ExtensionApkVerifier.verify(actual, expected) is ExtensionApkVerification.Accepted)
    }

    @Test
    fun rejectsNonSafeCatalogueEntry() {
        val result = ExtensionApkVerifier.verify(actual, expected.copy(explicitlySafe = false))
        assertEquals("Only explicitly SAFE catalogue entries can be installed.", (result as ExtensionApkVerification.Rejected).reason)
    }

    @Test
    fun rejectsWrongPackage() {
        val result = ExtensionApkVerifier.verify(actual.copy(packageName = "org.example.other"), expected)
        assertTrue(result is ExtensionApkVerification.Rejected)
    }

    @Test
    fun rejectsWrongSigningCertificate() {
        val result = ExtensionApkVerifier.verify(actual.copy(signatureFingerprints = setOf("b".repeat(64))), expected)
        assertTrue(result is ExtensionApkVerification.Rejected)
    }

    @Test
    fun rejectsNsfwMetadata() {
        val result = ExtensionApkVerifier.verify(actual.copy(isNsfw = true), expected)
        assertTrue(result is ExtensionApkVerification.Rejected)
    }

    @Test
    fun rejectsUnsupportedLibraryVersion() {
        val result = ExtensionApkVerifier.verify(actual.copy(extensionLib = "1.2"), expected)
        assertTrue(result is ExtensionApkVerification.Rejected)
    }

    @Test
    fun acceptsColonSeparatedFingerprintFormat() {
        val colonSeparated = fingerprint.chunked(2).joinToString(":")
        val result = ExtensionApkVerifier.verify(actual, expected.copy(repositorySigningFingerprint = colonSeparated))
        assertTrue(result is ExtensionApkVerification.Accepted)
    }
}

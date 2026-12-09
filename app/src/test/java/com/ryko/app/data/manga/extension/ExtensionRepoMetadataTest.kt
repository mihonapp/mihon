package com.ryko.app.data.manga.extension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ExtensionRepoMetadataTest {
    @Test
    fun normalizesDirectIndexUrlToRepositoryBase() {
        assertEquals(
            "https://raw.githubusercontent.com/example/extensions/repo",
            ExtensionRepoUrl.normalize(" https://raw.githubusercontent.com/example/extensions/repo/index.pb ")
        )
    }

    @Test
    fun rejectsNonHttpsRepository() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoUrl.normalize("http://example.org/repo")
        }
    }

    @Test
    fun rejectsCredentialsAndQueryParameters() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoUrl.normalize("https://user:pass@example.org/repo")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoUrl.normalize("https://example.org/repo?token=secret")
        }
    }

    @Test
    fun rejectsLocalAddresses() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoUrl.normalize("https://localhost/repo")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoUrl.normalize("https://192.168.1.20/repo")
        }
    }

    @Test
    fun parsesYokaiCompatibleRepoJson() {
        val payload = """
            {
              "index_v2": "index.pb",
              "meta": {
                "name": "Sample Repository",
                "shortName": "Sample",
                "website": "https://example.org",
                "signingKeyFingerprint": "${"A".repeat(64)}"
              }
            }
        """.trimIndent()

        val result = ExtensionRepoMetadataParser.parse(payload, "https://example.org/extensions/index.pb")
        assertEquals("Sample Repository", result.name)
        assertEquals("Sample", result.shortName)
        assertEquals("https://example.org/extensions", result.baseUrl)
        assertEquals("https://example.org/extensions/index.pb", result.resolvedIndexUrl())
    }

    @Test
    fun optionalShortNameAndIndexAreAllowed() {
        val payload = """
            {
              "meta": {
                "name": "Sample Repository",
                "website": "https://example.org",
                "signingKeyFingerprint": "${"B".repeat(64)}"
              }
            }
        """.trimIndent()

        val result = ExtensionRepoMetadataParser.parse(payload, "https://example.org/extensions")
        assertNull(result.shortName)
        assertEquals("https://example.org/extensions/index.pb", result.resolvedIndexUrl())
    }

    @Test
    fun rejectsMissingSigningFingerprint() {
        val payload = """{"meta":{"name":"Sample","website":"https://example.org"}}"""
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoMetadataParser.parse(payload, "https://example.org/extensions")
        }
    }

    @Test
    fun rejectsTraversalInIndexPath() {
        val payload = """
            {
              "index_v2": "../outside/index.pb",
              "meta": {
                "name": "Sample",
                "website": "https://example.org",
                "signingKeyFingerprint": "${"C".repeat(64)}"
              }
            }
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionRepoMetadataParser.parse(payload, "https://example.org/extensions")
        }
    }
}

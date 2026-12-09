package com.ryko.app.data.manga.extension

import java.net.URI
import java.util.Locale

/**
 * Canonicalizes a user-entered extension repository URL.
 *
 * Only public HTTPS endpoints are accepted. Extension APKs are not installed or executed here;
 * this is only the repository metadata boundary.
 */
object ExtensionRepoUrl {
    private val indexFiles = setOf("index.pb", "index.json", "index.min.json")

    fun normalize(input: String): String {
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "Repository URL cannot be empty." }
        val parsed = try {
            URI(trimmed).normalize()
        } catch (_: Exception) {
            throw IllegalArgumentException("Enter a valid repository URL.")
        }

        require(parsed.scheme.equals("https", ignoreCase = true)) {
            "Repository URLs must use HTTPS."
        }
        require(parsed.rawUserInfo == null && parsed.rawQuery == null && parsed.rawFragment == null) {
            "Repository URL cannot contain credentials, query parameters, or fragments."
        }

        val host = parsed.host?.lowercase(Locale.ROOT)
            ?: throw IllegalArgumentException("Repository URL must include a valid host.")
        require(host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local")) {
            "Local network repository addresses are not supported."
        }
        require(!host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) {
            "Use a public domain name for the repository."
        }

        val segments = parsed.path.orEmpty().split('/').filter { it.isNotBlank() }
        val baseSegments = if (segments.lastOrNull()?.lowercase(Locale.ROOT) in indexFiles) {
            segments.dropLast(1)
        } else {
            segments
        }
        val basePath = if (baseSegments.isEmpty()) "" else "/" + baseSegments.joinToString("/")
        return URI("https", null, host, parsed.port, basePath, null, null).toASCIIString()
            .trimEnd('/')
    }

    fun metadataUrl(baseUrl: String): String = "${normalize(baseUrl)}/repo.json"
}

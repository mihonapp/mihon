package com.ryko.app.data.anilist

import java.net.URI

/**
 * Provider rules are deliberately allow-listed and narrowly scoped.
 *
 * A provider is eligible only when:
 * - its official host matches exactly (no lookalike/subdomain suffix matching),
 * - its canonical entry path matches the documented entry route,
 * - its AniList external-link label is recognized,
 * - and the rule's documented catalogue scope is exclusive to one category.
 *
 * Do not add a provider based only on its popularity, region, or common audience.
 */
internal data class ExclusiveProviderRule(
    val id: String,
    val displayName: String,
    val allowedHosts: Set<String>,
    val pathPrefixes: List<String>,
    val acceptedSiteLabels: Set<String>,
    val type: MangaType,
    val scopeNote: String,
    val documentationUrl: String
)

internal data class ProviderTypeEvidence(
    val ruleId: String,
    val providerName: String,
    val type: MangaType,
    val entryUrl: String,
    val scopeNote: String,
    val documentationUrl: String
)

internal object ExclusiveProviderRegistry {
    // MANGA Plus FAQ: the service's comics are limited to works published by
    // Shueisha. The Creators service is a separate product and is not included.
    // Only canonical /titles/{id} entry links on the official service are eligible.
    private val rules = listOf(
        ExclusiveProviderRule(
            id = "manga_plus_shueisha",
            displayName = "MANGA Plus by SHUEISHA",
            allowedHosts = setOf("mangaplus.shueisha.co.jp"),
            pathPrefixes = listOf("/titles/"),
            acceptedSiteLabels = setOf("manga plus", "manga plus by shueisha", "mangaplus"),
            type = MangaType.MANGA,
            scopeNote = "Official MANGA Plus FAQ limits service comics to titles published by Shueisha.",
            documentationUrl = "https://mangaplus.shueisha.co.jp/faq/eng/"
        )
    )

    fun classify(links: List<AniExternalLink>): List<ProviderTypeEvidence> =
        links.mapNotNull { link ->
            val uri = runCatching { URI(link.url.trim()) }.getOrNull() ?: return@mapNotNull null
            if (!uri.scheme.equals("https", ignoreCase = true)) return@mapNotNull null
            val host = uri.host?.lowercase() ?: return@mapNotNull null
            val path = uri.path.orEmpty()
            val label = normalizeLabel(link.site)

            val match = rules.firstOrNull { rule ->
                host in rule.allowedHosts &&
                    rule.pathPrefixes.any { prefix -> path.startsWith(prefix, ignoreCase = true) } &&
                    label in rule.acceptedSiteLabels
            } ?: return@mapNotNull null

            ProviderTypeEvidence(
                ruleId = match.id,
                providerName = match.displayName,
                type = match.type,
                entryUrl = uri.toASCIIString(),
                scopeNote = match.scopeNote,
                documentationUrl = match.documentationUrl
            )
        }.distinctBy { it.ruleId to it.entryUrl }

    private fun normalizeLabel(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")
}

package com.ryko.app.data.manga.extension

import com.ryko.app.data.manga.MangaDao
import com.ryko.app.data.manga.MangaEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Fan-out search across every currently enabled, installed and repository-trusted SAFE source.
 *
 * This is the orchestration layer used by the Read flow. It deliberately delegates the
 * source-specific work to MangaExtensionSourceClient through ExtensionSourceAdapter; it
 * does not pretend that an extension is searchable until a compatible runtime is supplied.
 */
class MangaGlobalSearch(
    private val dao: MangaDao,
    private val sourceAdapter: ExtensionSourceAdapter,
    private val maxConcurrentSources: Int = DEFAULT_MAX_CONCURRENT_SOURCES
) {
    init {
        require(maxConcurrentSources in 1..MAX_ALLOWED_CONCURRENCY) {
            "Search concurrency must be between 1 and $MAX_ALLOWED_CONCURRENCY."
        }
    }

    suspend fun search(query: String): MangaGlobalSearchResult {
        val normalizedQuery = query.trim().replace(WHITESPACE, " ")
        require(normalizedQuery.length >= MIN_QUERY_LENGTH) {
            "Enter at least $MIN_QUERY_LENGTH characters to search manga sources."
        }

        val enabledSources = dao.observeEnabledSources().first()
            .asSequence()
            .filter { it.isInstalled && !it.isNsfw }
            .distinctBy { it.id }
            .sortedWith(compareBy({ it.language.lowercase() }, { it.name.lowercase() }))
            .toList()

        if (enabledSources.isEmpty()) {
            return MangaGlobalSearchResult(
                query = normalizedQuery,
                results = emptyList(),
                sourceCount = 0,
                successfulSourceCount = 0,
                failedSources = emptyList()
            )
        }

        val semaphore = Semaphore(maxConcurrentSources)
        val outcomes = coroutineScope {
            enabledSources.map { source ->
                async {
                    semaphore.withPermit {
                        runCatching {
                            sourceAdapter.search(source.id, normalizedQuery, page = 1)
                        }.fold(
                            onSuccess = { SourceSearchOutcome.Success(source, it) },
                            onFailure = { error ->
                                SourceSearchOutcome.Failure(
                                    source = source,
                                    message = error.message?.take(180)
                                        ?: "Source search failed."
                                )
                            }
                        )
                    }
                }
            }.awaitAll()
        }

        val successful = outcomes.filterIsInstance<SourceSearchOutcome.Success>()
        val failures = outcomes.filterIsInstance<SourceSearchOutcome.Failure>()
        val results = successful.flatMap { outcome ->
            outcome.manga.map { manga ->
                MangaGlobalSearchItem(
                    manga = manga,
                    sourceName = outcome.source.name,
                    language = outcome.source.language
                )
            }
        }.distinctBy { item ->
            "${item.manga.sourceId}|${item.manga.sourceUrl}"
        }.sortedWith(
            compareByDescending<MangaGlobalSearchItem> { relevance(it.manga.title, normalizedQuery) }
                .thenBy { it.sourceName.lowercase() }
        )

        return MangaGlobalSearchResult(
            query = normalizedQuery,
            results = results,
            sourceCount = enabledSources.size,
            successfulSourceCount = successful.size,
            failedSources = failures.map {
                MangaGlobalSearchFailure(it.source.id, it.source.name, it.message)
            }
        )
    }

    private fun relevance(title: String, query: String): Int {
        val normalizedTitle = normalize(title)
        val normalizedQuery = normalize(query)
        return when {
            normalizedTitle == normalizedQuery -> 4
            normalizedTitle.startsWith(normalizedQuery) -> 3
            normalizedTitle.contains(normalizedQuery) -> 2
            normalizedQuery.split(' ').all(normalizedTitle::contains) -> 1
            else -> 0
        }
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(NON_ALPHANUMERIC, " ").trim().replace(WHITESPACE, " ")

    private sealed interface SourceSearchOutcome {
        data class Success(
            val source: com.ryko.app.data.manga.MangaSourceEntity,
            val manga: List<MangaEntity>
        ) : SourceSearchOutcome

        data class Failure(
            val source: com.ryko.app.data.manga.MangaSourceEntity,
            val message: String
        ) : SourceSearchOutcome
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENT_SOURCES = 5
        private const val MAX_ALLOWED_CONCURRENCY = 10
        private const val MIN_QUERY_LENGTH = 2
        private val WHITESPACE = Regex("\\s+")
        private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
    }
}

data class MangaGlobalSearchItem(
    val manga: MangaEntity,
    val sourceName: String,
    val language: String
)

data class MangaGlobalSearchFailure(
    val sourceId: String,
    val sourceName: String,
    val message: String
)

data class MangaGlobalSearchResult(
    val query: String,
    val results: List<MangaGlobalSearchItem>,
    val sourceCount: Int,
    val successfulSourceCount: Int,
    val failedSources: List<MangaGlobalSearchFailure>
)

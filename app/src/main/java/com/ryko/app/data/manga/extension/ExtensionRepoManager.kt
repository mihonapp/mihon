package com.ryko.app.data.manga.extension

import com.ryko.app.data.manga.MangaDao
import com.ryko.app.data.manga.MangaExtensionCatalogEntryEntity
import com.ryko.app.data.manga.MangaExtensionRepositoryEntity

sealed interface ExtensionRepoRefreshResult {
    data class Added(val repository: MangaExtensionRepositoryEntity) : ExtensionRepoRefreshResult
    data class Updated(val repository: MangaExtensionRepositoryEntity) : ExtensionRepoRefreshResult
    data class SigningKeyChanged(val repository: MangaExtensionRepositoryEntity) : ExtensionRepoRefreshResult
}

/**
 * Persists repository metadata while keeping signing-key trust an explicit user decision.
 * A changed key is staged as pending and never silently accepted.
 */
class ExtensionRepoManager(
    private val dao: MangaDao,
    private val service: ExtensionRepoService = ExtensionRepoService()
) {
    suspend fun addOrRefresh(inputUrl: String): ExtensionRepoRefreshResult {
        val metadata = service.fetchMetadata(inputUrl)
        val existing = dao.getExtensionRepositoryByUrl(metadata.baseUrl)
        val now = System.currentTimeMillis()

        val updated = when {
            existing == null -> MangaExtensionRepositoryEntity(
                id = metadata.baseUrl,
                name = metadata.name,
                url = metadata.baseUrl,
                signingKeyFingerprint = metadata.signingKeyFingerprint,
                enabled = true,
                lastRefreshAt = now,
                website = metadata.website,
                shortName = metadata.shortName,
                indexUrl = metadata.resolvedIndexUrl(),
                isTrusted = false
            )
            existing.signingKeyFingerprint.equals(metadata.signingKeyFingerprint, ignoreCase = true) -> existing.copy(
                name = metadata.name,
                website = metadata.website,
                shortName = metadata.shortName,
                indexUrl = metadata.resolvedIndexUrl(),
                lastRefreshAt = now,
                lastError = null,
                pendingSigningKeyFingerprint = null
            )
            else -> existing.copy(
                name = metadata.name,
                website = metadata.website,
                shortName = metadata.shortName,
                indexUrl = metadata.resolvedIndexUrl(),
                lastRefreshAt = now,
                lastError = "Repository signing key changed. Review and trust the new key before using this repository.",
                pendingSigningKeyFingerprint = metadata.signingKeyFingerprint,
                isTrusted = false
            )
        }

        dao.upsertExtensionRepository(updated)
        return when {
            existing == null -> ExtensionRepoRefreshResult.Added(updated)
            updated.pendingSigningKeyFingerprint != null -> ExtensionRepoRefreshResult.SigningKeyChanged(updated)
            else -> ExtensionRepoRefreshResult.Updated(updated)
        }
    }

    suspend fun refreshCatalog(repositoryId: String): ParsedExtensionCatalog {
        val repository = dao.getExtensionRepository(repositoryId)
            ?: throw IllegalArgumentException("Repository was not found.")
        require(repository.enabled) { "This repository is disabled." }
        require(repository.isTrusted) { "Trust this repository's signing key before refreshing its catalogue." }
        val indexUrl = repository.indexUrl
            ?: throw IllegalStateException("Repository index URL is not available.")
        val bytes = service.fetchIndex(indexUrl)
        val catalog = ExtensionIndexParser.parse(bytes, repository.id)
        dao.replaceRepositorySources(repository.id, catalog.sources)
        dao.replaceExtensionCatalogEntries(
            repository.id,
            catalog.extensions.map { extension ->
                MangaExtensionCatalogEntryEntity(
                    repositoryId = repository.id,
                    packageName = extension.packageName,
                    name = extension.name,
                    extensionLib = extension.extensionLib,
                    versionName = extension.versionName,
                    versionCode = extension.versionCode,
                    apkUrl = extension.apkUrl,
                    explicitlySafe = extension.explicitlySafe
                )
            }
        )
        dao.upsertExtensionRepository(repository.copy(lastRefreshAt = System.currentTimeMillis(), lastError = null))
        return catalog
    }

    suspend fun trustCurrentSigningKey(repositoryId: String): Boolean {
        val repository = dao.getExtensionRepository(repositoryId) ?: return false
        val fingerprint = repository.pendingSigningKeyFingerprint
            ?: repository.signingKeyFingerprint
            ?: return false
        dao.trustExtensionRepository(repositoryId, fingerprint)
        return true
    }

    suspend fun setEnabled(repositoryId: String, enabled: Boolean) {
        dao.setExtensionRepositoryEnabled(repositoryId, enabled)
    }

    suspend fun remove(repositoryId: String) {
        dao.deleteExtensionCatalogEntries(repositoryId)
        dao.deleteSourcesForRepository(repositoryId)
        dao.deleteExtensionRepository(repositoryId)
    }
}

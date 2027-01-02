package mihon.domain.extension.model

import eu.kanade.tachiyomi.extension.model.Extension

/**
 * @property failedSigningKeys signing keys of the stores whose listing failed or came back empty.
 */
data class ExtensionStoreListings(
    val extensions: List<Extension.Available>,
    val failedSigningKeys: Set<String>,
)

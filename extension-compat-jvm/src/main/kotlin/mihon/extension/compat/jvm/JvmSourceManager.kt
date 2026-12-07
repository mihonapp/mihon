package mihon.extension.compat.jvm

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.repository.StubSourceRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.LocalSource
import java.util.concurrent.ConcurrentHashMap

class JvmSourceManager(
    private val scope: CoroutineScope,
    private val extensionManager: JvmExtensionManager,
    private val stubSourceRepository: StubSourceRepository,
    private val localSource: LocalSource,
) : SourceManager {

    private val stubSourcesMap = ConcurrentHashMap<Long, StubSource>()

    override val sources: Flow<List<Source>> = extensionManager.installedExtensions
        .map { extensions -> buildSourcesMap(extensions).values.toList() }

    init {
        scope.launch {
            extensionManager.installedExtensions.collectLatest { extensions ->
                extensions.forEach { extension ->
                    extension.sources.forEach { source ->
                        registerStubSource(StubSource.from(source))
                    }
                }
            }
        }

        scope.launch {
            stubSourceRepository.subscribeAll().collectLatest { stubs ->
                stubs.forEach { stub ->
                    stubSourcesMap[stub.id] = stub
                }
            }
        }
    }

    private fun currentSourcesMap(): Map<Long, Source> {
        return buildSourcesMap(extensionManager.installedExtensions.value)
    }

    private fun buildSourcesMap(extensions: List<DesktopExtension>): Map<Long, Source> {
        val map = LinkedHashMap<Long, Source>()
        map[LocalSource.ID] = localSource
        extensions.forEach { extension ->
            extension.sources.forEach { source ->
                map[source.id] = source
            }
        }
        return map
    }

    override suspend fun get(sourceKey: Long): Source? {
        return currentSourcesMap()[sourceKey]
    }

    override suspend fun getOrStub(sourceKey: Long): Source {
        return currentSourcesMap()[sourceKey] ?: stubSourcesMap.getOrPut(sourceKey) {
            stubSourceRepository.getStubSource(sourceKey)
                ?: StubSource(id = sourceKey, lang = "", name = "")
        }
    }

    override suspend fun getAll(): List<Source> {
        return currentSourcesMap().values.toList()
    }

    override suspend fun getOnlineSources(): List<CatalogueSource> {
        return currentSourcesMap().values.filterIsInstance<HttpSource>()
    }

    override suspend fun getStubSources(): List<StubSource> {
        val onlineSourceIds = getOnlineSources().mapTo(HashSet()) { it.id }
        return stubSourcesMap.values.filterNot { it.id in onlineSourceIds }
    }

    private fun registerStubSource(source: StubSource) {
        scope.launch {
            val dbSource = stubSourceRepository.getStubSource(source.id)
            if (dbSource == source) return@launch
            stubSourceRepository.upsertStubSource(source.id, source.lang, source.name)
            stubSourcesMap[source.id] = source
        }
    }
}

package mihon.desktop.ui.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.util.FileDialogs
import mihon.domain.discover.ContentFilterConfig
import mihon.domain.discover.hideHentaiPreference
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import mihon.extension.compat.jvm.DesktopExtension
import tachiyomi.source.local.LocalSource
import java.io.File

@Composable
fun BrowseScreen(
    container: DesktopAppContainer,
    initialTab: Int = 0,
    onOpenSource: (Long) -> Unit,
    onGlobalSearch: (String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val tabs = listOf("Fontes", "Extensões")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Navegar",
            style = MaterialTheme.typography.headlineMedium,
        )

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title) },
                )
            }
        }

        when (selectedTab) {
            0 -> SourcesTab(
                container = container,
                onOpenSource = onOpenSource,
                onGlobalSearch = onGlobalSearch,
                onOpenExtensionsTab = { selectedTab = 1 },
            )

            1 -> ExtensionsTab(
                container = container,
                onShowMessage = onShowMessage,
            )
        }
    }
}

@Composable
private fun SourcesTab(
    container: DesktopAppContainer,
    onOpenSource: (Long) -> Unit,
    onGlobalSearch: (String) -> Unit,
    onOpenExtensionsTab: () -> Unit,
) {
    val sources by container.sourceManager.sources.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }

    val filteredSources = remember(sources, query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            sources
        } else {
            sources.filter { source ->
                source.name.contains(trimmed, ignoreCase = true) ||
                    source.lang.contains(trimmed, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Digite o nome do mangá ou filtre fontes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                            query.isNotBlank()
                        ) {
                            onGlobalSearch(query.trim())
                            true
                        } else {
                            false
                        }
                    },
            )

            Button(
                enabled = query.isNotBlank(),
                onClick = { onGlobalSearch(query.trim()) },
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Buscar nas fontes")
            }
        }

        if (query.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(onClick = { onGlobalSearch(query.trim()) }) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pesquisar \"${query.trim()}\" em todas as fontes")
                    }
                    OutlinedButton(onClick = onOpenExtensionsTab) {
                        Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pesquisar nos repositórios")
                    }
                }
            }
        }

        if (filteredSources.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (query.isBlank()) {
                            "Nenhuma fonte carregada."
                        } else {
                            "Nenhuma fonte chamada \"${query.trim()}\"."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (query.isNotBlank()) {
                            Button(onClick = { onGlobalSearch(query.trim()) }) {
                                Text("Buscar \"${query.trim()}\" nas fontes")
                            }
                        }
                        OutlinedButton(onClick = onOpenExtensionsTab) {
                            Text("Pesquisar nos repositórios")
                        }
                    }
                }
            }
            return
        }

        val sourcesListState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = sourcesListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
            ) {
                items(filteredSources, key = { it.id }) { source ->
                    SourceRow(
                        source = source,
                        onClick = { onOpenSource(source.id) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }

            DesktopVerticalScrollbar(
                listState = sourcesListState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SourceRow(
    source: Source,
    onClick: () -> Unit,
) {
    val isLocal = source.id == LocalSource.ID
    val subtitle = buildList {
        if (isLocal) {
            add("Arquivos locais (CBZ / ZIP / pastas)")
        } else {
            if (source.lang.isNotBlank()) add(source.lang.uppercase())
            if (source.supportsLatest) add("Recentes")
        }
    }.joinToString(" • ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = if (isLocal) Icons.Default.Folder else Icons.Default.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = source.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FilledTonalButton(onClick = onClick) {
            Text("Abrir")
        }
    }
}

@Composable
private fun ExtensionsTab(
    container: DesktopAppContainer,
    onShowMessage: (String) -> Unit,
) {
    val installedExtensions by container.extensionManager.installedExtensions.collectAsState()
    val reposFlow = remember { container.extensionStoreRepository.getAllAsFlow() }
    val repos by reposFlow.collectAsState(initial = emptyList())
    val hideHentaiPref = remember(container) { hideHentaiPreference(container.preferenceStore) }
    val hideHentai by hideHentaiPref.changes().collectAsState(initial = hideHentaiPref.get())
    val contentFilter = remember(hideHentai) {
        ContentFilterConfig(hideHentai = hideHentai, hideViolence = false)
    }

    val extensionsListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var isLoadingCatalog by remember { mutableStateOf(false) }
    var installingPkgName by remember { mutableStateOf<String?>(null) }
    var availableExtensions by remember { mutableStateOf<List<Extension.Available>>(emptyList()) }
    var catalogQuery by remember { mutableStateOf("") }
    var showAddRepoDialog by remember { mutableStateOf(false) }
    var repoUrlInput by remember { mutableStateOf("") }

    val installedPkgNames = remember(installedExtensions) {
        installedExtensions.map { it.pkgName }.toSet()
    }

    val refreshCatalog: () -> Unit = {
        scope.launch {
            isLoadingCatalog = true
            try {
                availableExtensions = withContext(Dispatchers.IO) {
                    container.extensionStoreRepository.fetchExtensions()
                }
            } catch (e: Exception) {
                onShowMessage("Erro ao carregar catálogo de extensões: ${e.message ?: e::class.simpleName}")
            } finally {
                isLoadingCatalog = false
            }
        }
    }

    LaunchedEffect(repos) {
        if (repos.isEmpty()) {
            availableExtensions = emptyList()
        } else {
            refreshCatalog()
        }
    }

    val safeAvailableExtensions = remember(availableExtensions, contentFilter) {
        availableExtensions.filterNot { ext ->
            contentFilter.shouldHideExtension(
                isNsfw = ext.contentWarning == ContentWarning.NSFW,
                name = ext.name,
            )
        }
    }

    val filteredAvailable = remember(safeAvailableExtensions, catalogQuery) {
        val query = catalogQuery.trim()
        val list = if (query.isEmpty()) {
            safeAvailableExtensions
        } else {
            safeAvailableExtensions.filter { ext ->
                ext.name.contains(query, ignoreCase = true) ||
                    ext.pkgName.contains(query, ignoreCase = true) ||
                    ext.lang.contains(query, ignoreCase = true)
            }
        }
        list.take(100)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = extensionsListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                val selected = FileDialogs.chooseOpenFile(
                                    title = "Selecionar Extensão (.apk ou .jar)",
                                    extensions = listOf("apk", "jar"),
                                ) ?: return@launch

                                isBusy = true
                                try {
                                    val installed = withContext(Dispatchers.IO) {
                                        container.extensionManager.installExtension(selected)
                                    }
                                    if (installed.loadError != null) {
                                        onShowMessage(
                                            "Extensão instalada com erro ao carregar: ${installed.loadError?.message}",
                                        )
                                    } else {
                                        onShowMessage(
                                            "Extensão \"${installed.name}\" instalada (${installed.sources.size} fonte(s))",
                                        )
                                    }
                                } catch (e: Exception) {
                                    onShowMessage("Falha ao instalar extensão: ${e.message ?: e::class.simpleName}")
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Instalar APK / JAR...")
                    }

                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                isBusy = true
                                try {
                                    withContext(Dispatchers.IO) {
                                        container.extensionManager.reload()
                                    }
                                    onShowMessage("Extensões recarregadas")
                                } catch (e: Exception) {
                                    onShowMessage("Erro ao recarregar: ${e.message ?: e::class.simpleName}")
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Recarregar")
                    }
                }
            }

            item(key = "installed_header") {
                Text(
                    text = "Extensões instaladas (${installedExtensions.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (installedExtensions.isEmpty()) {
                item(key = "no_extensions") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Nenhuma extensão instalada. Use \"Instalar APK / JAR...\" " +
                                    "para carregar extensões compatíveis.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(installedExtensions, key = { it.pkgName }) { extension ->
                    ExtensionRow(
                        extension = extension,
                        enabled = !isBusy,
                        onUninstall = {
                            scope.launch {
                                isBusy = true
                                try {
                                    val removed = withContext(Dispatchers.IO) {
                                        container.extensionManager.uninstallExtension(extension.pkgName)
                                    }
                                    if (removed) {
                                        onShowMessage("Extensão \"${extension.name}\" desinstalada")
                                    }
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                    )
                }
            }

            item(key = "repos_header") {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Repositórios (${repos.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FilledTonalButton(onClick = { showAddRepoDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Adicionar Repositório")
                    }
                }
            }

            if (repos.isEmpty()) {
                item(key = "no_repos") {
                    Text(
                        text = "Nenhum repositório de extensões configurado.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(repos, key = { it.indexUrl }) { repo ->
                    ExtensionRepoRow(
                        repo = repo,
                        onRemove = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    container.extensionStoreRepository.remove(repo.indexUrl)
                                }
                                onShowMessage("Repositório removido")
                            }
                        },
                    )
                }

                item(key = "available_header") {
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Disponíveis nos repositórios (${safeAvailableExtensions.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = !hideHentai,
                                onClick = { hideHentaiPref.set(!hideHentai) },
                                label = { Text("+18") },
                            )
                            OutlinedButton(
                                enabled = !isLoadingCatalog,
                                onClick = refreshCatalog,
                            ) {
                                if (isLoadingCatalog) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Atualizar catálogo")
                            }
                        }
                    }
                }

                item(key = "available_search") {
                    OutlinedTextField(
                        value = catalogQuery,
                        onValueChange = { catalogQuery = it },
                        singleLine = true,
                        placeholder = { Text("Buscar por nome, idioma (ex.: pt-BR, en) ou pacote...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (isLoadingCatalog && availableExtensions.isEmpty()) {
                    item(key = "available_loading") {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Carregando extensões dos repositórios...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (filteredAvailable.isEmpty()) {
                    item(key = "available_empty") {
                        Text(
                            text = if (catalogQuery.isBlank()) {
                                "Nenhuma extensão disponível retornada pelos repositórios."
                            } else {
                                "Nenhuma extensão encontrada para \"$catalogQuery\"."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(
                        items = filteredAvailable,
                        key = { "${it.store.indexUrl}:${it.pkgName}:${it.versionCode}" },
                    ) { available ->
                        val isInstalled = available.pkgName in installedPkgNames
                        val isInstallingThis = installingPkgName == available.pkgName
                        AvailableExtensionRow(
                            extension = available,
                            isInstalled = isInstalled,
                            isInstalling = isInstallingThis,
                            enabled = !isBusy && installingPkgName == null,
                            onInstall = {
                                scope.launch {
                                    installingPkgName = available.pkgName
                                    try {
                                        val installed = withContext(Dispatchers.IO) {
                                            val tmpApk = File.createTempFile(
                                                "kybio_ext_${available.pkgName.replace('.', '_')}_",
                                                ".apk",
                                                container.paths.cacheDir,
                                            )
                                            try {
                                                container.networkHelper.client
                                                    .newCall(GET(available.apkUrl))
                                                    .awaitSuccess()
                                                    .use { response ->
                                                        tmpApk.outputStream().use { out ->
                                                            response.body.byteStream().copyTo(out)
                                                        }
                                                    }
                                                container.extensionManager.installExtension(tmpApk)
                                            } finally {
                                                tmpApk.delete()
                                            }
                                        }
                                        if (installed.loadError != null) {
                                            onShowMessage(
                                                "\"${available.name}\" baixada com erro ao carregar: " +
                                                    "${installed.loadError?.message}",
                                            )
                                        } else {
                                            onShowMessage(
                                                "Extensão \"${installed.name}\" instalada (${installed.sources.size} fonte(s))",
                                            )
                                        }
                                    } catch (e: Exception) {
                                        onShowMessage(
                                            "Falha ao instalar \"${available.name}\": ${e.message ?: e::class.simpleName}",
                                        )
                                    } finally {
                                        installingPkgName = null
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        DesktopVerticalScrollbar(
            listState = extensionsListState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(),
        )
    }

    if (showAddRepoDialog) {
        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            title = { Text("Adicionar Repositório") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Informe a URL de índice do repositório " +
                            "(ex.: https://raw.githubusercontent.com/.../index.min.json). " +
                            "Links do GitHub com /blob/ são convertidos automaticamente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = repoUrlInput,
                        onValueChange = { repoUrlInput = it },
                        singleLine = true,
                        label = { Text("URL do repositório") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = repoUrlInput.isNotBlank() && !isBusy,
                    onClick = {
                        val url = normalizeExtensionRepoUrl(repoUrlInput)
                        scope.launch {
                            isBusy = true
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    container.extensionStoreRepository.insert(url)
                                }
                                result.onSuccess {
                                    repoUrlInput = ""
                                    showAddRepoDialog = false
                                    onShowMessage("Repositório adicionado")
                                }.onFailure { error ->
                                    onShowMessage("Erro ao adicionar repositório: ${error.message}")
                                }
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                ) {
                    Text("Adicionar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRepoDialog = false }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

@Composable
private fun ExtensionRow(
    extension: DesktopExtension,
    enabled: Boolean,
    onUninstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (extension.loadError != null) Icons.Default.Warning else Icons.Default.Extension,
                contentDescription = null,
                tint = if (extension.loadError != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = extension.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    add(extension.pkgName)
                    if (extension.versionName.isNotBlank()) add("v${extension.versionName}")
                    add("${extension.sources.size} fonte(s)")
                    if (extension.isNsfw) add("18+")
                }.joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                extension.loadError?.let { error ->
                    Text(
                        text = "Erro ao carregar: ${error.message ?: error::class.simpleName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            OutlinedButton(
                onClick = onUninstall,
                enabled = enabled,
            ) {
                Text("Desinstalar")
            }
        }
    }
}

@Composable
private fun ExtensionRepoRow(
    repo: ExtensionStore,
    onRemove: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = repo.name.ifBlank { repo.indexUrl },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = repo.indexUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Remover repositório",
                )
            }
        }
    }
}

@Composable
private fun AvailableExtensionRow(
    extension: Extension.Available,
    isInstalled: Boolean,
    isInstalling: Boolean,
    enabled: Boolean,
    onInstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Extension,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = extension.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (extension.lang.isNotBlank()) add(extension.lang.uppercase())
                    if (extension.versionName.isNotBlank()) add("v${extension.versionName}")
                    add(extension.pkgName)
                }.joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isInstalled) {
                OutlinedButton(onClick = onInstall, enabled = enabled) {
                    Text("Reinstalar")
                }
            } else {
                FilledTonalButton(onClick = onInstall, enabled = enabled) {
                    if (isInstalling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isInstalling) "Instalando..." else "Instalar")
                }
            }
        }
    }
}

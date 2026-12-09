package com.ryko.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.FileProvider
import com.ryko.app.data.manga.MangaDatabase
import com.ryko.app.data.manga.MangaExtensionCatalogEntryEntity
import com.ryko.app.data.manga.MangaExtensionRepositoryEntity
import com.ryko.app.data.manga.extension.AvailableMangaExtension
import com.ryko.app.data.manga.extension.ExtensionApkInspector
import com.ryko.app.data.manga.extension.ExtensionApkPreparationService
import com.ryko.app.data.manga.extension.ExtensionRepoManager
import com.ryko.app.data.manga.extension.ExtensionRepoRefreshResult
import com.ryko.app.data.manga.extension.InstalledExtensionRegistry
import com.ryko.app.data.manga.extension.InstalledMangaExtension
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MangaExtensionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember(context) { MangaDatabase.get(context).mangaDao() }
    val manager = remember(dao) { ExtensionRepoManager(dao) }
    val installedRegistry = remember(context, dao) { InstalledExtensionRegistry(context, dao) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val repositories by dao.observeExtensionRepositories().collectAsState(initial = emptyList())
    val sources by dao.observeSources(null).collectAsState(initial = emptyList())
    val catalogue by dao.observeExtensionCatalogEntries().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var repositoryUrl by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf("Available") }
    var installedExtensions by remember { mutableStateOf<List<InstalledMangaExtension>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var trustTarget by remember { mutableStateOf<MangaExtensionRepositoryEntity?>(null) }
    val stagedApks = remember { mutableStateMapOf<String, File>() }

    DisposableEffect(lifecycleOwner, installedRegistry) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    installedExtensions = runCatching { installedRegistry.scanAndSync() }.getOrDefault(emptyList())
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun launchTask(task: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            message = null
            try {
                task()
            } catch (error: Exception) {
                message = error.message ?: "Something went wrong. Please try again."
            } finally {
                busy = false
            }
        }
    }

    fun openAndroidInstaller(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(settingsIntent)
            message = "APK verified. Allow Ryko to request extension installs, return here, then tap Install again."
            return
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.extensionfiles",
            file
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        message = "Android's installer opened. Review the package details and confirm installation there."
    }

    val installedPackages = installedExtensions.map { it.packageName }.toSet()
    val visibleCatalogue = catalogue.filter { entry ->
        val repository = repositories.firstOrNull { it.id == entry.repositoryId }
        val sourceNames = sources.filter { it.repositoryId == entry.repositoryId && it.packageName == entry.packageName }
            .joinToString(" ") { "${it.name} ${it.language}" }
        val matches = entry.name.contains(searchQuery, true) ||
            entry.packageName.contains(searchQuery, true) ||
            sourceNames.contains(searchQuery, true)
        entry.explicitlySafe && repository?.enabled == true && repository.isTrusted && entry.packageName !in installedPackages && matches
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(44.dp)
                ) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Manga extensions", style = MaterialTheme.typography.headlineSmall)
                    Text("Discover and manage trusted SAFE sources", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Add extension repository", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Add a compatible repository, review its signing key, then refresh its SAFE extension catalogue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = repositoryUrl,
                        onValueChange = { repositoryUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Repository URL") },
                        placeholder = { Text("https://example.org/repo/") }
                    )
                    Button(
                        onClick = {
                            val input = repositoryUrl.trim()
                            launchTask {
                                require(input.isNotBlank()) { "Enter a repository URL first." }
                                when (val result = manager.addOrRefresh(input)) {
                                    is ExtensionRepoRefreshResult.Added ->
                                        message = "Repository added. Review its signing key before trusting it."
                                    is ExtensionRepoRefreshResult.Updated -> {
                                        if (result.repository.isTrusted) {
                                            val catalog = manager.refreshCatalog(result.repository.id)
                                            message = "Repository refreshed: ${catalog.extensions.size} SAFE extensions found."
                                        } else message = "Repository details updated. Trust its signing key to load the catalogue."
                                    }
                                    is ExtensionRepoRefreshResult.SigningKeyChanged ->
                                        message = "Signing key changed. The repository was paused until you review the new key."
                                }
                                repositoryUrl = ""
                            }
                        },
                        enabled = !busy && repositoryUrl.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Extension, contentDescription = null)
                        Text(if (busy) "Working…" else "Add repository")
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("Available", "Installed").forEach { section ->
                    val selected = selectedSection == section
                    Surface(
                        onClick = { selectedSection = section },
                        shape = RoundedCornerShape(24.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            if (section == "Installed") "Installed (" + installedExtensions.size + ")" else "Available",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Text(if (selectedSection == "Installed") "Installed extensions" else "Available extensions",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 14.dp))
            if (selectedSection == "Installed") {
                TextButton(onClick = {
                    launchTask {
                        installedExtensions = installedRegistry.scanAndSync()
                        message = "Installed package scan completed."
                    }
                }, enabled = !busy) { Text("Refresh installed list") }
            }
            Text(
                if (selectedSection == "Installed") {
                    installedExtensions.count { it.verifiedSafe }.toString() + " verified · " +
                        installedExtensions.count { !it.verifiedSafe }.toString() + " need review"
                } else {
                    visibleCatalogue.size.toString() + " SAFE extensions · " + sources.count { !it.isNsfw } + " SAFE sources indexed"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                singleLine = true,
                label = { Text("Search extensions or sources") }
            )
            if (selectedSection == "Installed") {
                val filteredInstalled = installedExtensions.filter {
                    it.name.contains(searchQuery, true) || it.packageName.contains(searchQuery, true)
                }
                if (filteredInstalled.isEmpty()) {
                    Card(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("No verified extensions detected", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Ryko checks installed packages, extension API metadata, SAFE status and the trusted repository signing certificate whenever this screen resumes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = {
                                launchTask {
                                    installedExtensions = installedRegistry.scanAndSync()
                                    message = "Installed extension list refreshed."
                                }
                            }, enabled = !busy) { Text("Refresh installed list") }
                        }
                    }
                } else {
                    filteredInstalled.forEach { installed ->
                        val sourceCount = sources.count { it.packageName == installed.packageName && it.isInstalled && !it.isNsfw }
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(installed.name, style = MaterialTheme.typography.titleMedium)
                                        Text(installed.packageName, style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text(if (installed.verifiedSafe) "VERIFIED" else "UNVERIFIED",
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                                Text("v" + installed.versionName + " (" + installed.versionCode + ") · API " + installed.extensionLib,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(installed.status,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (installed.verifiedSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                Text(sourceCount.toString() + " SAFE sources indexed" +
                                    if (installed.repositoryName.isNotBlank()) " · " + installed.repositoryName else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (installed.updateAvailable) {
                                    Text("A newer trusted catalogue version is available.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:" + installed.packageName)))
                                    }) { Text("App info") }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = {
                                        context.startActivity(Intent(Intent.ACTION_DELETE,
                                            Uri.parse("package:" + installed.packageName)))
                                        message = "Android will ask you to confirm uninstalling this extension."
                                    }) { Text("Uninstall", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            } else if (visibleCatalogue.isEmpty()) {
                Card(Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No available extensions", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Trust and enable a repository, then refresh it. Only explicitly SAFE catalogue entries are listed here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (selectedSection == "Available") {
                visibleCatalogue.forEach { entry ->
                    val extensionSources = sources.filter {
                        it.repositoryId == entry.repositoryId &&
                            it.packageName == entry.packageName &&
                            !it.isNsfw
                    }
                    val languages = extensionSources.map { it.language }.distinct().sorted().joinToString(", ")
                    val staged = stagedApks[entry.packageName]
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                                    Text(entry.packageName, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Text("SAFE", modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                            Text(
                                "${extensionSources.size} sources · ${languages.ifBlank { "Language unavailable" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Version ${entry.versionName} (${entry.versionCode}) · Extension API ${entry.extensionLib}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (staged?.exists() == true) {
                                Text("Verified APK ready for Android installation",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Button(
                                onClick = {
                                    launchTask {
                                        val extension = AvailableMangaExtension(
                                            name = entry.name,
                                            packageName = entry.packageName,
                                            extensionLib = entry.extensionLib,
                                            versionName = entry.versionName,
                                            versionCode = entry.versionCode,
                                            apkUrl = entry.apkUrl,
                                            sources = extensionSources,
                                            explicitlySafe = entry.explicitlySafe
                                        )
                                        val apk = stagedApks[entry.packageName]?.takeIf { it.exists() }
                                            ?: ExtensionApkPreparationService(
                                                dao = dao,
                                                stagingDirectory = File(context.cacheDir, "verified-extensions"),
                                                inspector = ExtensionApkInspector(context.packageManager)
                                            ).downloadAndVerify(entry.repositoryId, extension).also {
                                                stagedApks[entry.packageName] = it
                                            }
                                        openAndroidInstaller(apk)
                                    }
                                },
                                enabled = !busy && extensionSources.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Filled.Extension, contentDescription = null)
                                Text(if (staged?.exists() == true) "Install verified APK" else "Download & verify")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Text("Your repositories", style = MaterialTheme.typography.titleLarge)
            Text("${repositories.size} repositories · ${sources.count { !it.isNsfw }} SAFE sources",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            message?.let {
                Text(it, modifier = Modifier.padding(vertical = 8.dp),
                    color = if (it.contains("failed", true) || it.contains("error", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall)
            }
            repositories.forEach { repository ->
                val safeSourceCount = sources.count { it.repositoryId == repository.id && !it.isNsfw }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(repository.name, style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(repository.shortName ?: repository.url, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(
                                checked = repository.enabled,
                                onCheckedChange = { enabled -> launchTask { manager.setEnabled(repository.id, enabled) } },
                                enabled = !busy
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (repository.isTrusted) "Trusted" else "Not trusted",
                                color = if (repository.isTrusted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelMedium)
                            Text("· $safeSourceCount SAFE sources", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!repository.signingKeyFingerprint.isNullOrBlank()) {
                            Text("Signing key: ${repository.pendingSigningKeyFingerprint ?: repository.signingKeyFingerprint}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (repository.lastError != null) {
                            Text(repository.lastError, color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!repository.isTrusted || repository.pendingSigningKeyFingerprint != null) {
                                Button(onClick = { trustTarget = repository }, enabled = !busy) {
                                    Text("Review & trust key")
                                }
                            } else {
                                TextButton(
                                    onClick = {
                                        launchTask {
                                            val result = manager.addOrRefresh(repository.url)
                                            val current = when (result) {
                                                is ExtensionRepoRefreshResult.Added -> result.repository
                                                is ExtensionRepoRefreshResult.Updated -> result.repository
                                                is ExtensionRepoRefreshResult.SigningKeyChanged -> result.repository
                                            }
                                            require(current.isTrusted && current.pendingSigningKeyFingerprint == null) {
                                                "The signing key changed. Review it before refreshing."
                                            }
                                            val catalog = manager.refreshCatalog(repository.id)
                                            message = "Updated ${catalog.extensions.size} SAFE extensions."
                                        }
                                    },
                                    enabled = !busy && repository.enabled
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Text("Refresh")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = { launchTask {
                                    manager.remove(repository.id)
                                    message = "Repository removed."
                                } },
                                enabled = !busy
                            ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    trustTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { trustTarget = null },
            title = { Text("Trust repository signing key?") },
            text = {
                Text("Only continue if you recognise and trust this repository. Trusting its key allows Ryko to accept matching SAFE extension packages from it. Key: ${target.pendingSigningKeyFingerprint ?: target.signingKeyFingerprint ?: "Unavailable"}")
            },
            confirmButton = {
                TextButton(onClick = {
                    val selected = target
                    trustTarget = null
                    launchTask {
                        check(manager.trustCurrentSigningKey(selected.id)) { "Could not save repository trust." }
                        val catalog = manager.refreshCatalog(selected.id)
                        message = "Repository trusted. ${catalog.extensions.size} SAFE extensions are available."
                    }
                }) { Text("Trust key") }
            },
            dismissButton = { TextButton(onClick = { trustTarget = null }) { Text("Cancel") } }
        )
    }
}

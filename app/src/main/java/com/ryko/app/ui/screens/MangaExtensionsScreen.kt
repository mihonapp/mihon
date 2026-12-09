package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryko.app.data.manga.MangaDatabase
import com.ryko.app.data.manga.MangaExtensionRepositoryEntity
import com.ryko.app.data.manga.extension.ExtensionRepoManager
import com.ryko.app.data.manga.extension.ExtensionRepoRefreshResult
import kotlinx.coroutines.launch

@Composable
fun MangaExtensionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember(context) { MangaDatabase.get(context).mangaDao() }
    val manager = remember(dao) { ExtensionRepoManager(dao) }
    val repositories by dao.observeExtensionRepositories().collectAsState(initial = emptyList())
    val sources by dao.observeSources(null).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var repositoryUrl by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var trustTarget by remember { mutableStateOf<MangaExtensionRepositoryEntity?>(null) }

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

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(horizontal = 18.dp)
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
                    Text("Manage trusted source repositories", style = MaterialTheme.typography.bodySmall,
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
                        "Paste a repository URL. Ryko will read its catalogue, but it will not trust a new signing key automatically.",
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
                                    is ExtensionRepoRefreshResult.Added -> message = "Repository added. Review its signing key before trusting it."
                                    is ExtensionRepoRefreshResult.Updated -> {
                                        if (result.repository.isTrusted) {
                                            val catalog = manager.refreshCatalog(result.repository.id)
                                            message = "Repository refreshed: ${catalog.extensions.size} SAFE extensions found."
                                        } else message = "Repository details updated. Trust its signing key to load the catalogue."
                                    }
                                    is ExtensionRepoRefreshResult.SigningKeyChanged -> message = "Signing key changed. The repository was paused until you review the new key."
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

            Spacer(Modifier.height(14.dp))
            Text("Your repositories", style = MaterialTheme.typography.titleLarge)
            Text("${repositories.size} repositories · ${sources.count { !it.isNsfw }} SAFE sources",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            message?.let {
                Text(it, modifier = Modifier.padding(vertical = 8.dp), color = if (it.contains("failed", true) || it.contains("error", true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (repositories.isEmpty()) {
                Card(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No repositories yet", style = MaterialTheme.typography.titleMedium)
                        Text("Add a repository above to discover compatible SAFE manga sources.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(repositories, key = { it.id }) { repository ->
                        val safeSourceCount = sources.count { it.repositoryId == repository.id && !it.isNsfw }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(repository.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(repository.shortName ?: repository.url, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                    Text(repository.lastError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!repository.isTrusted || repository.pendingSigningKeyFingerprint != null) {
                                        Button(onClick = { trustTarget = repository }, enabled = !busy) { Text("Review & trust key") }
                                    } else {
                                        TextButton(
                                            onClick = { launchTask {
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
                                            } },
                                            enabled = !busy && repository.enabled
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null)
                                            Text("Refresh")
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { launchTask {
                                        manager.remove(repository.id)
                                        message = "Repository removed."
                                    } }, enabled = !busy) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }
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

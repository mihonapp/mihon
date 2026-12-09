package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryko.app.data.manga.MangaDatabase
import com.ryko.app.data.manga.extension.InstalledExtensionRegistry
import com.ryko.app.data.manga.extension.InstalledMangaExtension

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaReadEntryScreen(
    mediaId: Int,
    title: String,
    onBack: () -> Unit,
    onManageExtensions: () -> Unit,
) {
    val context = LocalContext.current
    val dao = remember(context) { MangaDatabase.get(context).mangaDao() }
    val registry = remember(context, dao) { InstalledExtensionRegistry(context, dao) }
    var installedExtensions by remember { mutableStateOf<List<InstalledMangaExtension>>(emptyList()) }
    var scanMessage by remember { mutableStateOf("Checking installed extensions…") }

    LaunchedEffect(registry) {
        runCatching { registry.scanAndSync() }
            .onSuccess { extensions ->
                installedExtensions = extensions.filter { it.verifiedSafe }
                scanMessage = if (installedExtensions.isEmpty()) {
                    "No verified SAFE extensions were found on this device."
                } else {
                    "${installedExtensions.size} verified SAFE extension(s) installed"
                }
            }
            .onFailure {
                scanMessage = "Could not check installed extensions."
            }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Read manga") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Installed SAFE extensions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(scanMessage, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (installedExtensions.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Text(
                        "Install and verify an extension to make its sources available here.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(installedExtensions, key = { it.packageName }) { extension ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row {
                                    Text(
                                        extension.name,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "VERIFIED SAFE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(extension.packageName, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "v${extension.versionName} · Extension API ${extension.extensionLib}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "${extension.sourceCount} SAFE sources indexed · ${extension.repositoryName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

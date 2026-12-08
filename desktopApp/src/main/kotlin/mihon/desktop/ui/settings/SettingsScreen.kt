package mihon.desktop.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.backup.BackupProgressListener
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.language.LanguagePriorityEditor
import mihon.desktop.ui.util.FileDialogs
import mihon.domain.discover.hideHentaiPreference
import mihon.domain.discover.hideViolencePreference
import okio.Path.Companion.toOkioPath
import tachiyomi.core.common.storage.JvmPlatformFile
import java.io.File

@Composable
fun SettingsScreen(
    container: DesktopAppContainer,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    var isBackupBusy by remember { mutableStateOf(false) }
    var restoreProgress by remember { mutableFloatStateOf(0f) }
    var restoreStatusText by remember { mutableStateOf<String?>(null) }

    var userAgent by remember { mutableStateOf(container.networkPreferences.defaultUserAgent.get()) }
    var cookieUrl by remember { mutableStateOf("") }
    var cookieHeader by remember { mutableStateOf("") }

    val localMangaDir = remember(container) { File(container.paths.storageDir, "local") }
    val hideHentaiPref = remember(container) { hideHentaiPreference(container.preferenceStore) }
    val hideViolencePref = remember(container) { hideViolencePreference(container.preferenceStore) }
    val hideHentai by hideHentaiPref.changes().collectAsState(initial = hideHentaiPref.get())
    val hideViolence by hideViolencePref.changes().collectAsState(initial = hideViolencePref.get())
    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "Ajustes",
                style = MaterialTheme.typography.headlineMedium,
            )

            SettingsSectionCard(title = "Backup e Progresso (.tachibk)") {
                Text(
                    text = "Compatível com o Mihon no Android. Exporta ou restaura biblioteca, " +
                        "categorias, capítulos lidos e histórico.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = !isBackupBusy,
                        onClick = {
                            scope.launch {
                                val defaultName = BackupCreator.getFilename(container.backupAppInfo.applicationId)
                                val targetFile = FileDialogs.chooseSaveFile(
                                    title = "Exportar Backup (.tachibk)",
                                    defaultFileName = defaultName,
                                    extension = "tachibk",
                                ) ?: return@launch

                                isBackupBusy = true
                                try {
                                    withContext(Dispatchers.IO) {
                                        targetFile.parentFile?.mkdirs()
                                        if (!targetFile.exists()) {
                                            targetFile.createNewFile()
                                        }
                                        val platformFile = JvmPlatformFile(targetFile.toOkioPath())
                                        container.backupCreator.backup(platformFile, BackupOptions())
                                    }
                                    onShowMessage("Backup exportado: ${targetFile.name}")
                                } catch (e: Exception) {
                                    onShowMessage("Falha ao exportar backup: ${e.message ?: e::class.simpleName}")
                                } finally {
                                    isBackupBusy = false
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Exportar Backup (.tachibk)")
                    }

                    FilledTonalButton(
                        enabled = !isBackupBusy,
                        onClick = {
                            scope.launch {
                                val sourceFile = FileDialogs.chooseOpenFile(
                                    title = "Restaurar Backup (.tachibk)",
                                    extensions = listOf("tachibk", "gz"),
                                ) ?: return@launch

                                isBackupBusy = true
                                restoreProgress = 0f
                                restoreStatusText = "Validando backup..."
                                try {
                                    val platformFile = JvmPlatformFile(sourceFile.toOkioPath())
                                    val validation = withContext(Dispatchers.IO) {
                                        container.backupFileValidator.validate(platformFile)
                                    }

                                    var restoreErrors = 0
                                    val listener = object : BackupProgressListener {
                                        override fun onRestoreProgress(
                                            content: String,
                                            progress: Int,
                                            maxAmount: Int,
                                            isSync: Boolean,
                                        ) {
                                            restoreProgress = if (maxAmount > 0) {
                                                (progress.toFloat() / maxAmount.toFloat()).coerceIn(0f, 1f)
                                            } else {
                                                0f
                                            }
                                            restoreStatusText = "Restaurando ($progress/$maxAmount): $content"
                                        }

                                        override fun onRestoreComplete(
                                            time: Long,
                                            errorCount: Int,
                                            path: String?,
                                            file: String?,
                                            isSync: Boolean,
                                        ) {
                                            restoreErrors = errorCount
                                        }
                                    }

                                    withContext(Dispatchers.IO) {
                                        val restorer = container.createBackupRestorer(progressListener = listener)
                                        restorer.restore(platformFile, RestoreOptions())
                                    }

                                    val summary = buildString {
                                        append("Backup restaurado com sucesso")
                                        if (validation.missingSources.isNotEmpty()) {
                                            append(" • ${validation.missingSources.size} fonte(s) não instalada(s)")
                                        }
                                        if (restoreErrors > 0) {
                                            append(" • $restoreErrors erro(s)")
                                        }
                                    }
                                    onShowMessage(summary)
                                } catch (e: Exception) {
                                    onShowMessage("Falha ao restaurar backup: ${e.message ?: e::class.simpleName}")
                                } finally {
                                    isBackupBusy = false
                                    restoreStatusText = null
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Restaurar Backup (.tachibk)")
                    }
                }

                if (restoreStatusText != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { restoreProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = restoreStatusText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SettingsSectionCard(title = "Rede & Cloudflare (Leve)") {
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("User-Agent padrão") },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(
                        onClick = {
                            container.networkPreferences.defaultUserAgent.set(userAgent.trim())
                            onShowMessage("User-Agent salvo (reinicie ou recarregue requisições para aplicar)")
                        },
                    ) {
                        Text("Salvar User-Agent")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Importar Cookie para Host (ex.: cf_clearance)",
                    style = MaterialTheme.typography.titleSmall,
                )
                OutlinedTextField(
                    value = cookieUrl,
                    onValueChange = { cookieUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("URL do site (ex.: https://exemplo.com)") },
                )
                OutlinedTextField(
                    value = cookieHeader,
                    onValueChange = { cookieHeader = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Cookie (ex.: cf_clearance=...)") },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = cookieUrl.isNotBlank() && cookieHeader.isNotBlank(),
                        onClick = {
                            val added = container.cookieJar.addCookie(cookieUrl.trim(), cookieHeader.trim())
                            if (added) {
                                cookieHeader = ""
                                onShowMessage("Cookie salvo com sucesso")
                            } else {
                                onShowMessage("URL ou formato de cookie inválido")
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cookie,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Importar Cookie")
                    }

                    OutlinedButton(
                        onClick = {
                            container.cookieJar.clear()
                            onShowMessage("Todos os cookies foram limpos")
                        },
                    ) {
                        Text("Limpar Cookies")
                    }
                }
            }

            SettingsSectionCard(title = "Idiomas") {
                LanguagePriorityEditor(container)
            }

            SettingsSectionCard(title = "Filtros de Conteúdo (+18)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Ocultar Hentai / Conteúdo Sexual (+18)",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Oculta títulos e extensões com conteúdo sexual explícito (hentai, eroge, NSFW).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = hideHentai,
                        onCheckedChange = { enabled -> hideHentaiPref.set(enabled) },
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Ocultar Violência Extrema / Gore",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Oculta mangás marcados com gore, tortura ou violência extrema.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = hideViolence,
                        onCheckedChange = { enabled -> hideViolencePref.set(enabled) },
                    )
                }
            }

            SettingsSectionCard(title = "Armazenamento & Aparência") {
                DirectoryRow(
                    label = "Pasta de dados",
                    path = container.paths.dataDir.absolutePath,
                    onOpen = {
                        if (!FileDialogs.openFolderInSystemExplorer(container.paths.dataDir)) {
                            onShowMessage("Não foi possível abrir a pasta de dados")
                        }
                    },
                )

                DirectoryRow(
                    label = "Mangás locais (storage/local)",
                    path = localMangaDir.absolutePath,
                    onOpen = {
                        if (!FileDialogs.openFolderInSystemExplorer(localMangaDir)) {
                            onShowMessage("Não foi possível abrir a pasta de mangás locais")
                        }
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Tema escuro",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (darkTheme) "Ativado" else "Desativado (Tema claro)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = darkTheme,
                        onCheckedChange = onDarkThemeChange,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        DesktopVerticalScrollbar(
            scrollState = scrollState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 4.dp),
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
            content()
        }
    }
}

@Composable
private fun DirectoryRow(
    label: String,
    path: String,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.Default.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Abrir Pasta")
        }
    }
}

package com.ryko.app.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.ryko.app.data.news.AniListAccountEntryEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.delay

@Composable
fun PrivateScreen(
    onBack: () -> Unit,
    onMediaClick: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val dao = remember(context) { RykoNewsDatabase.get(context.applicationContext).newsDao() }
    val entries by dao.observeAniListAccountEntries().collectAsState(initial = emptyList())
    var unlocked by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf<String?>(null) }
    var promptRequest by remember { mutableIntStateOf(0) }
    var hasStopped by remember { mutableStateOf(false) }
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    unlocked = false
                    hasStopped = true
                }
                Lifecycle.Event.ON_START -> if (hasStopped) {
                    hasStopped = false
                    promptRequest++
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            unlocked = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(unlocked) {
        if (unlocked) {
            delay(60_000)
            unlocked = false
            authMessage = "Private was locked after 1 minute."
        }
    }

    LaunchedEffect(promptRequest) {
        if (unlocked) return@LaunchedEffect
        if (activity == null) {
            authMessage = "Device authentication is unavailable in this screen."
            return@LaunchedEffect
        }
        val availability = BiometricManager.from(context).canAuthenticate(authenticators)
        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            authMessage = "Set up a phone screen lock or enrol a strong biometric before opening Private."
            return@LaunchedEffect
        }
        authMessage = null
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                    authMessage = null
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    unlocked = false
                    authMessage = errString.toString()
                }

                override fun onAuthenticationFailed() {
                    authMessage = "Authentication was not recognised. Try again."
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private")
            .setSubtitle("Confirm using your phone's screen lock or strong biometric")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    val privateEntries = remember(entries) { entries.filter { it.isPrivate } }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text("Private", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Protected by your phone's screen lock", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    if (unlocked) {
                        unlocked = false
                        authMessage = "Private is locked."
                    } else {
                        promptRequest++
                    }
                }) {
                    Icon(if (unlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = if (unlocked) "Lock Private" else "Unlock Private")
                }
            }
            if (!unlocked) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Lock, contentDescription = null,
                            modifier = Modifier.size(46.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Private is locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Authenticate with your phone's existing screen lock to view private AniList entries.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        authMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Button(onClick = { promptRequest++ }) { Text("Unlock Private") }
                    }
                }
            } else {
                Text("${privateEntries.size} private entries", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                if (privateEntries.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No private entries yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(privateEntries, key = { "private-${it.mediaType}-${it.mediaId}" }) { entry ->
                            PrivateEntryRow(entry) {
                                onMediaClick(if (entry.mediaType.equals("ANIME", true)) "anime" else "manga", entry.mediaId.toString())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateEntryRow(entry: AniListAccountEntryEntity, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(entry.cover, entry.title, Modifier.size(70.dp, 96.dp), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (entry.mediaType == "ANIME") "Anime" else "Manga",
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text(entry.status.lowercase().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.Lock, contentDescription = "Private entry", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

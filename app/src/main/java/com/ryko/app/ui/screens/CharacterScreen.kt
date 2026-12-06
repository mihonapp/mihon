package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.text.Html
import android.text.method.LinkMovementMethod
import android.widget.TextView
import android.view.ViewGroup
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniCharacterProfile
import com.ryko.app.data.anilist.AniListClient

@Composable
fun CharacterScreen(characterId: String, onBack: () -> Unit) {
    var profile by remember { mutableStateOf<AniCharacterProfile?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(characterId, refreshKey) {
        val id = characterId.toIntOrNull()
        if (id == null) {
            error = "This sample character is not an AniList record."
            loading = false
        } else {
            loading = true
            error = null
            try { profile = AniListClient.character(id, forceRefresh = refreshKey > 0) }
            catch (e: Exception) { error = e.message ?: "Unable to load character." }
            finally { loading = false }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Box {
                Box(Modifier.fillMaxWidth().height(270.dp).background(Brush.linearGradient(listOf(
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.surface))))
                if (!profile?.image.isNullOrBlank()) {
                    AsyncImage(profile?.image, null, Modifier.fillMaxWidth().height(270.dp), contentScale = ContentScale.Crop)
                }
                Box(Modifier.fillMaxWidth().height(270.dp).background(Brush.verticalGradient(
                    colors = listOf(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f),
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f),
                        androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.88f))
                )))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                    Row {
                        IconButton(onClick = { refreshKey++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh character profile") }
                        IconButton(onClick = {}) { Icon(Icons.Filled.FavoriteBorder, contentDescription = "Favourite character") }
                        IconButton(onClick = {}) { Icon(Icons.Filled.Share, contentDescription = "Share character") }
                    }
                }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                    Surface(Modifier.size(112.dp, 154.dp), shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest, tonalElevation = 4.dp) {
                        if (!profile?.image.isNullOrBlank()) AsyncImage(profile?.image, profile?.name,
                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Box(contentAlignment = Alignment.Center) { Text("RYKO", fontWeight = FontWeight.Black) }
                    }
                    Column(Modifier.weight(1f).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(if (loading) "LOADING CHARACTER" else "CHARACTER PROFILE",
                            style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                        Text(profile?.name ?: "Character unavailable", style = MaterialTheme.typography.headlineSmall,
                            color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.ExtraBold)
                        Text(profile?.nativeName.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.86f))
                        Text((profile?.appearances?.size ?: 0).toString() + " appearances",
                            style = MaterialTheme.typography.labelMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.88f))
                        Text("♡ " + (profile?.favourites ?: 0).toString() + " favourites",
                            style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White)
                    }
                }
            }
        }
        if (error != null) item {
            Text(error.orEmpty(), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        }
        item {
            Card(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Character details", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CharacterFact("Gender", profile?.gender?.ifBlank { "Not specified" } ?: "—", Modifier.weight(1f))
                        CharacterFact("Age", profile?.age?.ifBlank { "Not specified" } ?: "—", Modifier.weight(1f))
                    }
                    CharacterFact("Birthday", profile?.birthday?.ifBlank { "Not specified" } ?: "—")
                    if (profile?.aliases.orEmpty().isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("Also known as", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        profile?.aliases.orEmpty().forEach { alias ->
                            Text(alias, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            val bio = profile?.description.orEmpty().trim()
            Card(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Biography", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val visibleBio = if (expanded || bio.length <= 420) bio else bio.take(420).trimEnd() + "…"
                    AndroidView(
                        modifier = Modifier.fillMaxWidth(),
                        factory = { context ->
                            TextView(context).apply {
                                textSize = 16f
                                setTextColor(android.graphics.Color.LTGRAY)
                                setLinkTextColor(android.graphics.Color.rgb(145, 190, 255))
                                movementMethod = LinkMovementMethod.getInstance()
                                linksClickable = true
                                includeFontPadding = false
                                setLineSpacing(6f, 1.08f)
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                            }
                        },
                        update = { view ->
                            view.text = Html.fromHtml(
                                biographyMarkdownToHtml(visibleBio),
                                Html.FROM_HTML_MODE_COMPACT
                            )
                        }
                    )
                    if (bio.length > 420) TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Show less" else "Read full biography")
                    }
                    if (bio.isBlank() && !loading) {
                        Text("No biography available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Appearances", "Voice actors").forEachIndexed { index, label ->
                    Surface(onClick = { selectedTab = index }, modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = if (selectedTab == index) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(label, fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
        if (selectedTab == 0) {
            val appearances = profile?.appearances ?: emptyList()
            if (appearances.isEmpty()) item {
                Text(if (loading) "Loading appearances…" else "No appearances listed.",
                    Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(appearances.size) { index ->
                val appearance = appearances[index]
                Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (appearance.cover.isNotBlank()) AsyncImage(appearance.cover, appearance.title,
                            Modifier.size(62.dp, 86.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                        Column {
                            Text(appearance.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(appearance.relation.replaceFirstChar { it.uppercase() } + " • " + appearance.type,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else item {
            Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Text("Voice actor information is not available for this character record.",
                    Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CharacterFact(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}


private fun biographyMarkdownToHtml(source: String): String {
    var value = source
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\\r\\n", "\\n")
    value = Regex("\\[([^\\]]+)]\\((https?://[^)]+)\\)").replace(value) { match ->
        val label = match.groupValues[1]
        val url = match.groupValues[2].replace("&amp;", "&")
        "<a href=\"$url\">$label</a>"
    }
    value = Regex("__(.+?)__").replace(value, "<b>$1</b>")
    value = Regex("\\*\\*(.+?)\\*\\*").replace(value, "<b>$1</b>")
    value = Regex("~!(.+?)!~", RegexOption.DOT_MATCHES_ALL).replace(value, "<del>$1</del>")
    value = value.replace(Regex("(?m)^\\s*[-*]\\s+"), "• ")
    value = value.replace("\\n\\n", "<br/><br/>").replace("\\n", "<br/>")
    return value
}

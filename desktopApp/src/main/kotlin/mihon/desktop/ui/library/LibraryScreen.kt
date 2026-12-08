package mihon.desktop.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.CoverCard
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.components.SearchPill
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga

@Composable
fun LibraryScreen(
    container: DesktopAppContainer,
    onOpenManga: (Long) -> Unit,
) {
    val libraryManga by container.getLibraryManga.subscribe().collectAsState(initial = emptyList())
    val categories by container.getCategories.subscribe().collectAsState(initial = emptyList())

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }

    val filteredManga = remember(libraryManga, searchQuery, selectedCategoryId) {
        val query = searchQuery.trim()
        libraryManga.filter { item ->
            val matchesQuery = query.isEmpty() ||
                item.manga.title.contains(query, ignoreCase = true) ||
                item.manga.author?.contains(query, ignoreCase = true) == true
            val matchesCategory = when (val catId = selectedCategoryId) {
                null -> true
                Category.UNCATEGORIZED_ID -> item.categories.isEmpty() || Category.UNCATEGORIZED_ID in item.categories
                else -> catId in item.categories
            }
            matchesQuery && matchesCategory
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Biblioteca",
            style = MaterialTheme.typography.headlineMedium,
        )

        SearchPill(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "Buscar na biblioteca...",
            modifier = Modifier.width(360.dp),
        )

        if (categories.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("Todos (${libraryManga.size})") },
                    )
                }
                items(categories, key = { it.id }) { category ->
                    val label = if (category.isSystemCategory) "Padrão" else category.name
                    FilterChip(
                        selected = selectedCategoryId == category.id,
                        onClick = {
                            selectedCategoryId = if (selectedCategoryId == category.id) null else category.id
                        },
                        label = { Text(label) },
                    )
                }
            }
        }

        if (filteredManga.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Book,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (libraryManga.isEmpty()) {
                            "Sua biblioteca está vazia"
                        } else {
                            "Nenhum mangá encontrado"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (libraryManga.isEmpty()) {
                            "Explore fontes na aba Navegar ou restaure um backup .tachibk em Ajustes."
                        } else {
                            "Tente limpar a busca ou mudar a categoria selecionada."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val gridState = rememberLazyGridState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(170.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(end = 12.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filteredManga, key = { it.id }) { item ->
                        CoverCard(
                            title = item.manga.title,
                            coverUrl = item.manga.thumbnailUrl,
                            badge = item.unreadCount.takeIf { it > 0 }?.toString(),
                            onClick = { onOpenManga(item.id) },
                        )
                    }
                }

                DesktopVerticalScrollbar(
                    gridState = gridState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

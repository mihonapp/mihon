package mihon.desktop.ui.genre

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import mihon.domain.discover.containsGenre
import mihon.domain.discover.toggledFavorite

/** Genres to browse, favorites marked with a star, plus a chip to manage the favorites. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreChips(
    genres: List<String>,
    favorites: List<String>,
    onOpenGenre: (String) -> Unit,
    onEditFavorites: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        genres.forEach { genre ->
            AssistChip(
                onClick = { onOpenGenre(genre) },
                label = { Text(genre) },
                leadingIcon = if (favorites.containsGenre(genre)) {
                    { Icon(Icons.Default.Star, contentDescription = "Favorito", modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
        AssistChip(
            onClick = onEditFavorites,
            label = { Text("Gêneros favoritos") },
            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FavoriteGenresDialog(
    favorites: List<String>,
    suggestions: List<String>,
    onChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val remainingSuggestions = suggestions.filterNot { favorites.containsGenre(it) }

    fun addInput() {
        if (input.isNotBlank() && !favorites.containsGenre(input)) onChange(toggledFavorite(favorites, input))
        input = ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gêneros favoritos") },
        text = {
            Column(
                modifier = Modifier.widthIn(min = 420.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Seus favoritos aparecem primeiro nas sugestões da tela inicial.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (favorites.isEmpty()) {
                    Text("Nenhum favorito ainda.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        favorites.forEach { genre ->
                            InputChip(
                                selected = true,
                                onClick = { onChange(toggledFavorite(favorites, genre)) },
                                label = { Text(genre) },
                                trailingIcon = {
                                    Icon(Icons.Default.Close, contentDescription = "Remover", Modifier.size(16.dp))
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.replace("\n", "") },
                        singleLine = true,
                        placeholder = { Text("Ex.: Romance") },
                        modifier = Modifier.weight(1f),
                    )
                    Button(enabled = input.isNotBlank(), onClick = ::addInput) { Text("Adicionar") }
                }

                if (remainingSuggestions.isNotEmpty()) {
                    Text("Da sua estante", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        remainingSuggestions.forEach { genre ->
                            SuggestionChip(
                                onClick = { onChange(toggledFavorite(favorites, genre)) },
                                label = { Text(genre) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

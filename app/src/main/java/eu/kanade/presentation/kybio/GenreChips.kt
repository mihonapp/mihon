package eu.kanade.presentation.kybio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.roundedfilled.Star
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Genres to browse, favorites marked with a star, plus a chip to manage the favorites. */
@Composable
fun GenreChips(
    genres: List<String>,
    favorites: List<String>,
    onOpenGenre: (String) -> Unit,
    onEditFavorites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        genres.forEach { genre ->
            AssistChip(
                onClick = { onOpenGenre(genre) },
                label = { Text(genre) },
                leadingIcon = if (favorites.containsGenre(genre)) {
                    { Icon(MaterialSymbols.RoundedFilled.Star, contentDescription = null, Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
        AssistChip(
            onClick = onEditFavorites,
            label = { Text(stringResource(MR.strings.home_favorite_genres)) },
            leadingIcon = { Icon(MaterialSymbols.Rounded.Add, contentDescription = null, Modifier.size(18.dp)) },
        )
    }
}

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
        title = { Text(stringResource(MR.strings.home_favorite_genres)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = stringResource(MR.strings.home_favorite_genres_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (favorites.isEmpty()) {
                    Text(
                        stringResource(MR.strings.home_no_favorite_genres),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        favorites.forEach { genre ->
                            InputChip(
                                selected = true,
                                onClick = { onChange(toggledFavorite(favorites, genre)) },
                                label = { Text(genre) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = MaterialSymbols.Rounded.Close,
                                        contentDescription = stringResource(MR.strings.action_remove),
                                        modifier = Modifier.size(16.dp),
                                    )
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
                        placeholder = { Text(stringResource(MR.strings.home_genre_hint)) },
                        modifier = Modifier.weight(1f),
                    )
                    Button(enabled = input.isNotBlank(), onClick = ::addInput) {
                        Text(stringResource(MR.strings.action_add))
                    }
                }

                if (remainingSuggestions.isNotEmpty()) {
                    Text(stringResource(MR.strings.home_genres_from_shelf), style = MaterialTheme.typography.labelLarge)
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
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_close)) }
        },
    )
}

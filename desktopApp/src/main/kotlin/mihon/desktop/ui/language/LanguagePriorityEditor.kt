package mihon.desktop.ui.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import mihon.domain.discover.COMMON_LANGUAGES
import mihon.domain.discover.languageDisplayName
import mihon.domain.discover.languagePriorityPreference
import java.util.Collections

/** Lets the reader order the languages used to search and to pick chapters. */
@Composable
fun LanguagePriorityEditor(container: DesktopAppContainer) {
    val preference = remember(container) { languagePriorityPreference(container.preferenceStore) }
    val priority by preference.changes().collectAsState(initial = preference.get())
    val sources by container.sourceManager.sources.collectAsState(initial = emptyList())
    var isAddMenuOpen by remember { mutableStateOf(false) }

    val sourceLanguages = sources.map { it.lang }.filterNot { it in listOf("", "all", "other") }
    val addable = (sourceLanguages + COMMON_LANGUAGES).distinct() - priority.toSet()

    fun move(from: Int, to: Int) {
        val reordered = priority.toMutableList()
        Collections.swap(reordered, from, to)
        preference.set(reordered)
    }

    Text(
        text = "A busca mostra primeiro estes idiomas, e a tela do mangá já escolhe o primeiro que estiver " +
            "disponível.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column {
        priority.forEachIndexed { index, code ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${index + 1}. ${languageDisplayName(code)}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(260.dp),
                )
                IconButton(onClick = { move(index, index - 1) }, enabled = index > 0) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                }
                IconButton(onClick = { move(index, index + 1) }, enabled = index < priority.lastIndex) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Descer")
                }
                IconButton(onClick = { preference.set(priority - code) }) {
                    Icon(Icons.Default.Close, contentDescription = "Remover")
                }
            }
        }
    }

    Box {
        OutlinedButton(onClick = { isAddMenuOpen = true }, enabled = addable.isNotEmpty()) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Adicionar idioma")
        }
        DropdownMenu(expanded = isAddMenuOpen, onDismissRequest = { isAddMenuOpen = false }) {
            addable.forEach { code ->
                DropdownMenuItem(
                    text = { Text(languageDisplayName(code)) },
                    onClick = {
                        preference.set(priority + code)
                        isAddMenuOpen = false
                    },
                )
            }
        }
    }
}

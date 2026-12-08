package mihon.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mihon.desktop.ui.components.SearchPill

@Composable
fun TopNavBar(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onSearch: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = "m.", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MainTab.entries.forEach { tab ->
                    NavTab(
                        tab = tab,
                        selected = tab == currentTab,
                        onClick = { onSelectTab(tab) },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        SearchPill(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Buscar mangá",
            modifier = Modifier.widthIn(max = 220.dp),
            onSubmit = {
                val submitted = query.trim()
                if (submitted.isNotEmpty()) {
                    query = ""
                    onSearch(submitted)
                }
            },
        )
    }
}

/** Shows only the icon until the mouse or keyboard focus is on it. */
@Composable
private fun NavTab(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = CircleShape,
        color = if (selected) colors.inverseSurface else Color.Transparent,
        contentColor = if (selected) colors.inverseOnSurface else colors.onSurface,
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .clip(CircleShape)
                .hoverable(interactionSource)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Tab,
                    onClick = onClick,
                )
                .semantics { contentDescription = tab.label }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = tab.icon, contentDescription = null, modifier = Modifier.size(20.dp))
            AnimatedVisibility(
                visible = hovered || focused,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

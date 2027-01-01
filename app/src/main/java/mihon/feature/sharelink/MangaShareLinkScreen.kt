package mihon.feature.sharelink

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.LocalResultEventBus
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.home.TabEvent
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun MangaShareLinkScreen(link: MangaShareLink) {
    val navigator = LocalNavigator.current
    val resultEventBus = LocalResultEventBus.current

    val viewModel = assistedMetroViewModel<MangaShareLinkViewModel, MangaShareLinkViewModel.Factory> {
        create(link = link)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = link.title,
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        LoadingScreen(Modifier.padding(contentPadding))
    }

    when (val result = state) {
        MangaShareLinkViewModel.State.Loading -> Unit
        MangaShareLinkViewModel.State.SourceMissing -> {
            AlertDialog(
                onDismissRequest = navigator::pop,
                title = { Text(stringResource(MR.strings.share_link_source_missing_title)) },
                text = {
                    Text(stringResource(MR.strings.share_link_source_missing, link.title, link.sourceName))
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            navigator.popToRoot()
                            resultEventBus.sendResult<TabEvent>(TabEvent.Browse(toExtensions = true))
                        },
                    ) {
                        Text(stringResource(MR.strings.label_extensions))
                    }
                },
                dismissButton = {
                    TextButton(onClick = navigator::pop) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }
        is MangaShareLinkViewModel.State.Result -> {
            LaunchedEffect(result) {
                navigator.replace(MangaRoute(result.mangaId, fromSource = true))
            }
        }
    }
}

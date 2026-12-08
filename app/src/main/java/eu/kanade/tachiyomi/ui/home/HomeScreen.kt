package eu.kanade.tachiyomi.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.result.LocalResultEventBus
import androidx.navigation3.runtime.result.ResultEffect
import eu.kanade.tachiyomi.ui.browse.BrowseShowExtensionsEvent
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibrarySearchEvent
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.more.MoreTab
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.core.navigation.DownloadQueueRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.Navigator
import mihon.core.navigation.NavigatorDisplay
import mihon.core.navigation.rememberNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Explore
import mihon.icons.materialsymbols.roundedfilled.History
import mihon.icons.materialsymbols.roundedfilled.Home
import mihon.icons.materialsymbols.roundedfilled.LibraryBooks
import mihon.icons.materialsymbols.roundedfilled.Notifications
import mihon.icons.materialsymbols.roundedfilled.Tune
import soup.compose.material.motion.animation.materialFadeThroughIn
import soup.compose.material.motion.animation.materialFadeThroughOut
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

@Serializable
sealed interface TopLevelRoute : NavKey {

    val reselectEventKey: String
        get() = "TabReselectEvent:$this"

    @Composable
    fun options(): TabOptions

    @Serializable
    data object Home : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.label_home),
            icon = MaterialSymbols.RoundedFilled.Home,
        )
    }

    @Serializable
    data object Library : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.label_library),
            icon = MaterialSymbols.RoundedFilled.LibraryBooks,
        )
    }

    @Serializable
    data object Updates : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.label_recent_updates),
            icon = MaterialSymbols.RoundedFilled.Notifications,
        )
    }

    @Serializable
    data object History : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.label_recent_manga),
            icon = MaterialSymbols.RoundedFilled.History,
        )
    }

    @Serializable
    data object Browse : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.browse),
            icon = MaterialSymbols.RoundedFilled.Explore,
        )
    }

    @Serializable
    data object More : TopLevelRoute {
        @Composable
        override fun options() = TabOptions(
            title = stringResource(MR.strings.label_more),
            icon = MaterialSymbols.RoundedFilled.Tune,
        )
    }
}

@Composable
fun HomeScreen() {
    val tabNavigator = rememberNavigator(TopLevelRoute.Home)
    val navigator = LocalNavigator.current
    val resultEventBus = LocalResultEventBus.current
    var isTabBarVisible by remember { mutableStateOf(true) }

    ResultEffect<ShowBottomNavEvent> { isTabBarVisible = it.visible }

    Box(modifier = Modifier.fillMaxSize()) {
        // The tab bar floats over the bottom of the screen, so the tabs end above it instead of under it.
        val contentModifier = if (isTabBarVisible) {
            Modifier
                .padding(bottom = TabBarSpace)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
        } else {
            Modifier
        }
        val tabStateHolder = rememberSaveableStateHolder()
        Box(modifier = Modifier.fillMaxSize().then(contentModifier)) {
            NavigatorDisplay(
                navigator = tabNavigator,
                entryDecorators = listOf(
                    remember(tabStateHolder) {
                        NavEntryDecorator { entry ->
                            tabStateHolder.SaveableStateProvider(entry.contentKey) { entry.Content() }
                        }
                    },
                ),
                transitionSpec = { spec },
                popTransitionSpec = { spec },
                predictivePopTransitionSpec = { spec },
                entryProvider = entryProvider {
                    entry<TopLevelRoute.Home> {
                        HomeTab(onBrowse = { tabNavigator.replaceAll(TopLevelRoute.Browse) })
                    }

                    entry<TopLevelRoute.Library> {
                        LibraryTab()
                    }

                    entry<TopLevelRoute.Updates> {
                        UpdatesTab()
                    }

                    entry<TopLevelRoute.History> {
                        HistoryTab()
                    }

                    entry<TopLevelRoute.Browse> {
                        BrowseTab()
                    }

                    entry<TopLevelRoute.More> {
                        MoreTab()
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = isTabBarVisible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = TabBarMargin),
        ) {
            FloatingTabBar(tabNavigator)
        }
    }

    ResultEffect<TabEvent> {
        val route = when (it) {
            is TabEvent.Library -> {
                if (it.query != null) resultEventBus.sendResult(LibrarySearchEvent(it.query))
                TopLevelRoute.Library
            }
            TabEvent.Updates -> TopLevelRoute.Updates
            TabEvent.History -> TopLevelRoute.History
            is TabEvent.Browse -> {
                if (it.toExtensions) resultEventBus.sendResult(BrowseShowExtensionsEvent)
                TopLevelRoute.Browse
            }
            is TabEvent.More -> TopLevelRoute.More
        }
        tabNavigator.replaceAll(route)

        if (it is TabEvent.Library && it.mangaIdToOpen != null) {
            navigator.push(MangaRoute(it.mangaIdToOpen))
        }
        if (it is TabEvent.More && it.toDownloads) {
            navigator.push(DownloadQueueRoute)
        }
    }
}

/** The desktop app's rounded tab pill, moved to the bottom where the thumb reaches it. */
@Composable
private fun FloatingTabBar(tabNavigator: Navigator) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TABS.fastForEach { TabItem(it, tabNavigator) }
        }
    }
}

/** Shows only the icon; the name appears in a tooltip on long press and when the tab is picked. */
@Composable
private fun TabItem(
    tab: TopLevelRoute,
    tabNavigator: Navigator,
) {
    val resultEventBus = LocalResultEventBus.current
    val selected = tabNavigator.current == tab
    val options = tab.options()
    val colors = MaterialTheme.colorScheme
    val tooltipState = rememberTooltipState()
    val scope = rememberCoroutineScope()
    val badge = tabBadge(tab)

    TooltipBox(
        positionProvider = rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(options.title) } },
        state = tooltipState,
        focusable = false,
    ) {
        Surface(
            selected = selected,
            onClick = {
                if (!selected) {
                    tabNavigator.replaceAll(tab)
                    scope.launch { tooltipState.show() }
                } else {
                    resultEventBus.sendResult(
                        resultKey = tab.reselectEventKey,
                        result = Unit,
                    )
                }
            },
            shape = CircleShape,
            color = if (selected) colors.inverseSurface else Color.Transparent,
            contentColor = if (selected) colors.inverseOnSurface else colors.onSurface,
            modifier = Modifier
                .size(TabSize)
                .semantics { role = Role.Tab },
        ) {
            Box(contentAlignment = Alignment.Center) {
                BadgedBox(badge = { badge?.invoke() }) {
                    Icon(
                        imageVector = options.icon,
                        contentDescription = options.title,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun tabBadge(tab: TopLevelRoute): (@Composable () -> Unit)? {
    val context = LocalContext.current
    val count by produceState(initialValue = 0, tab) {
        val graph = context.appGraph
        when (tab) {
            is TopLevelRoute.Updates -> {
                combine(
                    graph.libraryPreferences.newShowUpdatesCount.changes(),
                    graph.libraryPreferences.newUpdatesCount.changes(),
                ) { show, count ->
                    if (show) count else 0
                }
                    .collectLatest { value = it }
            }

            is TopLevelRoute.Browse -> {
                graph.sourcePreferences.extensionUpdatesCount.changes()
                    .collectLatest { value = it }
            }

            else -> value = 0
        }
    }
    if (count <= 0) return null
    return {
        Badge {
            val desc = when (tab) {
                is TopLevelRoute.Updates -> pluralStringResource(
                    MR.plurals.notification_chapters_generic,
                    count = count,
                    count,
                )

                is TopLevelRoute.Browse -> pluralStringResource(
                    MR.plurals.update_check_notification_ext_updates,
                    count = count,
                    count,
                )

                else -> null
            }
            Text(
                text = count.toString(),
                modifier = Modifier.semantics {
                    if (desc != null) contentDescription = desc
                },
            )
        }
    }
}

sealed interface TabEvent {
    data class Library(val mangaIdToOpen: Long? = null, val query: String? = null) : TabEvent
    data object Updates : TabEvent
    data object History : TabEvent
    data class Browse(val toExtensions: Boolean = false) : TabEvent
    data class More(val toDownloads: Boolean) : TabEvent
}

@Suppress("ConstPropertyName")
private const val TabFadeDuration = 200

data class ShowBottomNavEvent(val visible: Boolean)

data class TabOptions(
    val title: String,
    val icon: ImageVector,
)

private val TabSize = 48.dp
private val TabBarMargin = 12.dp

// The pill's height (a tab plus 6dp padding on each side) with a margin above and below it.
private val TabBarSpace = TabSize + 12.dp + TabBarMargin * 2

private val spec = materialFadeThroughIn(
    initialScale = 1f,
    durationMillis = TabFadeDuration,
) togetherWith materialFadeThroughOut(durationMillis = TabFadeDuration)

private val TABS: List<TopLevelRoute> = listOf(
    TopLevelRoute.Home,
    TopLevelRoute.Library,
    TopLevelRoute.Updates,
    TopLevelRoute.History,
    TopLevelRoute.Browse,
    TopLevelRoute.More,
)

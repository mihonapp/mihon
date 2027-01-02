package eu.kanade.tachiyomi.ui.manga.track

import android.content.Context
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.domain.track.interactor.RefreshTracks
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.track.TrackDateSelector
import eu.kanade.presentation.track.TrackInfoDialogHome
import eu.kanade.presentation.track.TrackProgressSelector
import eu.kanade.presentation.track.TrackScoreSelector
import eu.kanade.presentation.track.TrackStatusSelector
import eu.kanade.presentation.track.TrackerSearch
import eu.kanade.presentation.util.rememberIs24HourSystem
import eu.kanade.tachiyomi.data.track.DeletableTracker
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.util.lang.toLocalDate
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.core.metro.AppCoroutineScope
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.Navigator
import mihon.core.navigation.NavigatorDisplay
import mihon.core.navigation.rememberNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.roundedfilled.Delete
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.DeleteTrack
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track
import tachiyomi.domain.track.model.TrackDate
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.components.material.AlertDialogContent
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Clock
import eu.kanade.tachiyomi.data.database.models.Track as DbTrack

@Serializable
data class TrackInfoDialogHomeRoute(
    val mangaId: Long,
    val mangaTitle: String,
    val sourceId: Long,
) : NavKey

@Composable
fun TrackInfoDialogHomeScreen(
    mangaId: Long,
    mangaTitle: String,
    sourceId: Long,
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val locale = LocalLocale.current
    val viewModel = assistedMetroViewModel<TrackInfoDialogHomeViewModel, TrackInfoDialogHomeViewModel.Factory> {
        create(mangaId = mangaId, sourceId = sourceId)
    }

    val dateFormat = remember(locale) {
        UiPreferences.dateFormat(
            context.appGraph.uiPreferences.dateFormat.get(),
            locale.platformLocale,
        )
    }
    val state by viewModel.state.collectAsState()

    TrackInfoDialogHome(
        trackItems = state.trackItems,
        dateFormat = dateFormat,
        onStatusClick = {
            navigator.push(
                TrackStatusSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                ),
            )
        },
        onVolumeClick = {
            navigator.push(
                TrackProgressSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                    volumes = true,
                ),
            )
        },
        onChapterClick = {
            navigator.push(
                TrackProgressSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                    volumes = false,
                ),
            )
        },
        onScoreClick = {
            navigator.push(
                TrackScoreSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                ),
            )
        },
        onStartDateEdit = {
            navigator.push(
                TrackDateSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                    start = true,
                ),
            )
        },
        onEndDateEdit = {
            navigator.push(
                TrackDateSelectorRoute(
                    track = it.track!!,
                    serviceId = it.tracker.id,
                    start = false,
                ),
            )
        },
        onNewSearch = {
            if (it.tracker is EnhancedTracker) {
                viewModel.registerEnhancedTracking(it)
            } else {
                navigator.push(
                    TrackerSearchRoute(
                        mangaId = mangaId,
                        initialQuery = it.track?.title ?: mangaTitle,
                        currentUrl = it.track?.remoteUrl,
                        serviceId = it.tracker.id,
                    ),
                )
            }
        },
        onOpenInBrowser = { openTrackerInBrowser(context, it) },
        onRemoved = {
            navigator.push(
                TrackerRemoveRoute(
                    mangaId = mangaId,
                    track = it.track!!,
                    serviceId = it.tracker.id,
                ),
            )
        },
        onCopyLink = { context.copyTrackerLink(it) },
        onTogglePrivate = viewModel::togglePrivate,
    )
}

/**
 * Opens registered tracker url in browser
 */
private fun openTrackerInBrowser(context: Context, trackItem: TrackItem) {
    val url = trackItem.track?.remoteUrl ?: return
    if (url.isNotBlank()) {
        context.openInBrowser(url)
    }
}

private fun Context.copyTrackerLink(trackItem: TrackItem) {
    val url = trackItem.track?.remoteUrl ?: return
    if (url.isNotBlank()) {
        copyToClipboard(url, url)
    }
}

@AssistedInject
class TrackInfoDialogHomeViewModel(
    @Assisted private val mangaId: Long,
    @Assisted private val sourceId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    private val getTracks: GetTracks,
    private val getManga: GetManga,
    private val trackerManager: TrackerManager,
    private val sourceManager: SourceManager,
    private val refreshTracks: RefreshTracks,
) : ViewModel() {

    val state: StateFlow<TrackInfoDialogHomeViewModel.State>
        field = MutableStateFlow<TrackInfoDialogHomeViewModel.State>(State())

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long, sourceId: Long): TrackInfoDialogHomeViewModel
    }

    init {
        viewModelScope.launch {
            refreshTrackers()
        }

        viewModelScope.launch {
            getTracks.subscribe(mangaId)
                .catch { logcat(LogPriority.ERROR, it) }
                .distinctUntilChanged()
                .map { it.mapToTrackItem() }
                .collectLatest { trackItems -> state.update { it.copy(trackItems = trackItems) } }
        }
    }

    fun registerEnhancedTracking(item: TrackItem) {
        val enhancedTracker = item.tracker as EnhancedTracker
        appScope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            try {
                val matchResult = enhancedTracker.match(manga) ?: throw Exception()
                item.tracker.register(matchResult, mangaId)
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    context.toast(MR.strings.error_no_match)
                }
            }
        }
    }

    private suspend fun refreshTrackers() {
        refreshTracks.await(mangaId)
            .filter { it.first != null }
            .forEach { (track, e) ->
                logcat(LogPriority.ERROR, e) {
                    "Failed to refresh track data mangaId=$mangaId for service ${track!!.id}"
                }
                withContext(Dispatchers.Main) {
                    context.toast(
                        context.stringResource(
                            MR.strings.track_error,
                            track!!.name,
                            e.message ?: "",
                        ),
                    )
                }
            }
    }

    fun togglePrivate(item: TrackItem) {
        appScope.launch {
            val track = item.track!!
            item.tracker.updateWithRefresh(track, context) {
                item.tracker.setRemotePrivate(it, !track.private)
            }
        }
    }

    private suspend fun List<Track>.mapToTrackItem(): List<TrackItem> {
        val loggedInTrackers = trackerManager.loggedInTrackers()
        val source = sourceManager.getOrStub(sourceId)
        return loggedInTrackers
            // Map to TrackItem
            .map { service -> TrackItem(find { it.trackerId == service.id }, service) }
            // Show only if the service supports this manga's source
            .filter { (it.tracker as? EnhancedTracker)?.accept(source) ?: true }
    }

    @Immutable
    data class State(
        val trackItems: List<TrackItem> = emptyList(),
    )
}

@Serializable
data class TrackStatusSelectorRoute(
    val track: Track,
    val serviceId: Long,
) : NavKey

@Composable
fun TrackStatusSelectorScreen(track: Track, serviceId: Long) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current.applicationContext
    val viewModel =
        assistedMetroViewModel<TrackStatusSelectorViewModel, TrackStatusSelectorViewModel.Factory> {
            create(track = track, trackerId = serviceId)
        }
    val state by viewModel.state.collectAsState()
    TrackStatusSelector(
        selection = state.selection,
        onSelectionChange = viewModel::setSelection,
        selections = remember { viewModel.getSelections() },
        onConfirm = {
            viewModel.setStatus(context)
            navigator.pop()
        },
        onDismissRequest = navigator::pop,
    )
}

@AssistedInject
class TrackStatusSelectorViewModel(
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
) : ViewModel() {

    val state: StateFlow<TrackStatusSelectorViewModel.State>
        field = MutableStateFlow<TrackStatusSelectorViewModel.State>(State(track.status))

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(track: Track, trackerId: Long): TrackStatusSelectorViewModel
    }

    val tracker = trackerManager.get(trackerId)!!

    fun getSelections(): Map<Long, StringResource?> {
        return tracker.getStatusList().associateWith { tracker.getStatus(it) }
    }

    fun setSelection(selection: Long) {
        state.update { it.copy(selection = selection) }
    }

    fun setStatus(context: Context) {
        appScope.launch {
            tracker.updateWithRefresh(track, context) {
                tracker.setRemoteStatus(it, state.value.selection)
            }
        }
    }

    @Immutable
    data class State(
        val selection: Long,
    )
}

@Serializable
data class TrackProgressSelectorRoute(
    val track: Track,
    val serviceId: Long,
    val volumes: Boolean,
) : NavKey

@Composable
fun TrackProgressSelectorScreen(track: Track, serviceId: Long, volumes: Boolean) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current.applicationContext
    val viewModel =
        assistedMetroViewModel<TrackProgressSelectorViewModel, TrackProgressSelectorViewModel.Factory> {
            create(track = track, trackerId = serviceId, volumes = volumes)
        }
    val state by viewModel.state.collectAsState()

    TrackProgressSelector(
        title = stringResource(if (volumes) MR.strings.volumes else MR.strings.chapters),
        selection = state.selection,
        onSelectionChange = viewModel::setSelection,
        range = remember { viewModel.getRange() },
        onConfirm = {
            viewModel.setProgress(context)
            navigator.pop()
        },
        onDismissRequest = navigator::pop,
    )
}

@AssistedInject
class TrackProgressSelectorViewModel(
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @Assisted private val volumes: Boolean,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
) : ViewModel() {

    val state: StateFlow<TrackProgressSelectorViewModel.State>
        field = MutableStateFlow<TrackProgressSelectorViewModel.State>(
            State((if (volumes) track.lastReadVolume else track.lastReadChapter).toInt()),
        )

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(track: Track, trackerId: Long, volumes: Boolean): TrackProgressSelectorViewModel
    }

    val tracker = trackerManager.get(trackerId)!!

    fun getRange(): Iterable<Int> {
        val total = if (volumes) track.totalVolumes else track.totalChapters
        return 0..(total.takeIf { it > 0 } ?: 10000L).toInt()
    }

    fun setSelection(selection: Int) {
        state.update { it.copy(selection = selection) }
    }

    fun setProgress(context: Context) {
        appScope.launch {
            tracker.updateWithRefresh(track, context) {
                val selection = state.value.selection
                if (volumes) {
                    tracker.setRemoteProgress(it, volumeNumber = selection)
                } else {
                    tracker.setRemoteProgress(it, chapterNumber = selection)
                }
            }
        }
    }

    @Immutable
    data class State(
        val selection: Int,
    )
}

@Serializable
data class TrackScoreSelectorRoute(
    val track: Track,
    val serviceId: Long,
) : NavKey

@Composable
fun TrackScoreSelectorScreen(track: Track, serviceId: Long) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current.applicationContext
    val viewModel =
        assistedMetroViewModel<TrackScoreSelectorViewModel, TrackScoreSelectorViewModel.Factory> {
            create(track = track, trackerId = serviceId)
        }
    val state by viewModel.state.collectAsState()

    TrackScoreSelector(
        selection = state.selection,
        onSelectionChange = viewModel::setSelection,
        selections = remember { viewModel.getSelections() },
        onConfirm = {
            viewModel.setScore(context)
            navigator.pop()
        },
        onDismissRequest = navigator::pop,
    )
}

@AssistedInject
class TrackScoreSelectorViewModel(
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
) : ViewModel() {

    val state: StateFlow<TrackScoreSelectorViewModel.State>
        field = MutableStateFlow<TrackScoreSelectorViewModel.State>(State(""))

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(track: Track, trackerId: Long): TrackScoreSelectorViewModel
    }

    val tracker = trackerManager.get(trackerId)!!

    init {
        tracker.displayScore(track).let(::setSelection)
    }

    fun getSelections(): List<String> {
        return tracker.getScoreList()
    }

    fun setSelection(selection: String) {
        state.update { it.copy(selection = selection) }
    }

    fun setScore(context: Context) {
        appScope.launch {
            tracker.updateWithRefresh(track, context) {
                tracker.setRemoteScore(it, state.value.selection)
            }
        }
    }

    @Immutable
    data class State(
        val selection: String,
    )
}

@Serializable
data class TrackDateSelectorRoute(
    val track: Track,
    val serviceId: Long,
    val start: Boolean,
) : NavKey

@Composable
fun TrackDateSelectorScreen(
    track: Track,
    serviceId: Long,
    start: Boolean,
) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<TrackDateSelectorViewModel, TrackDateSelectorViewModel.Factory> {
        create(track = track, trackerId = serviceId, start = start)
    }

    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val is24HourSystem = rememberIs24HourSystem()
    val uiPreferences = context.appGraph.uiPreferences
    val timeFormat = remember { uiPreferences.timeFormat.get() }
    val dateFormatter = remember(locale) {
        UiPreferences.dateFormat(uiPreferences.dateFormat.get(), locale)
    }
    val timeFormatter = remember(locale, is24HourSystem) {
        UiPreferences.timeFormat(timeFormat, locale, is24HourSystem)
    }

    val selectableDates = remember(track, serviceId, start) { viewModel.getSelectableDates() }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = viewModel.initialDate.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(),
        selectableDates = selectableDates,
    )
    val timePickerState = if (viewModel.needsTime) {
        rememberTimePickerState(
            initialHour = viewModel.initialTime.hour,
            initialMinute = viewModel.initialTime.minute,
            is24Hour = UiPreferences.uses24Hours(timeFormat, locale, is24HourSystem),
        )
    } else {
        null
    }

    // The picker has no selection when it can't show the year
    val date = datePickerState.selectedDateMillis?.toLocalDate(TimeZone.UTC) ?: viewModel.initialDate
    val time = timePickerState?.let { LocalTime(it.hour, it.minute) }
    val trackDate = viewModel.select(date, time)
    if (timePickerState != null) {
        // Another day can leave out the time that was allowed before
        LaunchedEffect(date) {
            val pickedTime = LocalTime(timePickerState.hour, timePickerState.minute)
            val closest = viewModel.closestTime(date, pickedTime)
            timePickerState.hour = closest.hour
            timePickerState.minute = closest.minute
        }
    }

    val canRemove = if (start) {
        track.startDate != null
    } else {
        track.finishDate != null
    }
    TrackDateSelector(
        title = if (start) {
            stringResource(MR.strings.track_started_reading_date)
        } else {
            stringResource(MR.strings.track_finished_reading_date)
        },
        datePickerState = datePickerState,
        timePickerState = timePickerState,
        formattedDate = dateFormatter.format(date.toJavaLocalDate()),
        formattedTime = time?.let { timeFormatter.format(it.toJavaLocalTime()) }.orEmpty(),
        canConfirm = trackDate != null,
        onConfirm = {
            viewModel.setDate(context.applicationContext, trackDate!!)
            navigator.pop()
        },
        onRemove = { viewModel.confirmRemoveDate(navigator) }.takeIf { canRemove },
        onDismissRequest = navigator::pop,
    )
}

@AssistedInject
class TrackDateSelectorViewModel(
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @Assisted private val start: Boolean,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(track: Track, trackerId: Long, start: Boolean): TrackDateSelectorViewModel
    }

    private val tracker = trackerManager.get(trackerId)!!

    val needsTime: Boolean = tracker.keepsTimeOfReadingDates

    private val initial: LocalDateTime = run {
        val timeZone = TimeZoneContext.System.currentTimeZone()
        val current = (if (start) track.startDate else track.finishDate)?.toInstant(timeZone) ?: Clock.System.now()
        current.toLocalDateTime(timeZone)
    }
    val initialDate: LocalDate = getSelectableDates().closestTo(initial.date)
    val initialTime: LocalTime = initial.time

    fun getSelectableDates(): TrackSelectableDates {
        val timeZone = TimeZoneContext.System.currentTimeZone()
        return TrackSelectableDates(
            start = start,
            startDate = track.startDate?.toLocalDate(timeZone),
            finishDate = track.finishDate?.toLocalDate(timeZone),
            today = Clock.System.now().toLocalDate(timeZone),
        )
    }

    private fun getSelectableTimes(date: LocalDate): TrackSelectableTimes {
        val timeZone = TimeZoneContext.System.currentTimeZone()
        return TrackSelectableTimes(
            date = date,
            start = start,
            startDate = track.startDate?.toInstant(timeZone),
            finishDate = track.finishDate?.toInstant(timeZone),
            now = Clock.System.now(),
            timeZone = timeZone,
        )
    }

    fun closestTime(date: LocalDate, time: LocalTime): LocalTime = getSelectableTimes(date).closestTo(time)

    fun select(date: LocalDate, time: LocalTime?): TrackDate? {
        if (time == null) return TrackDate.Day(date)
        return getSelectableTimes(date).select(time)?.let(TrackDate::Moment)
    }

    fun setDate(context: Context, date: TrackDate) {
        appScope.launch {
            tracker.updateWithRefresh(track, context) {
                if (start) {
                    tracker.setRemoteStartDate(it, date)
                } else {
                    tracker.setRemoteFinishDate(it, date)
                }
            }
        }
    }

    fun confirmRemoveDate(navigator: Navigator) {
        navigator.push(TrackDateRemoverRoute(track, tracker.id, start))
    }
}

@Serializable
data class TrackDateRemoverRoute(
    val track: Track,
    val serviceId: Long,
    val start: Boolean,
) : NavKey

@Composable
fun TrackDateRemoverScreen(
    track: Track,
    serviceId: Long,
    start: Boolean,
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current.applicationContext
    val viewModel = assistedMetroViewModel<TrackDateRemoverViewModel, TrackDateRemoverViewModel.Factory> {
        create(track = track, trackerId = serviceId, start = start)
    }
    AlertDialogContent(
        modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars),
        icon = {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.Delete,
                contentDescription = null,
            )
        },
        title = {
            Text(
                text = stringResource(MR.strings.track_remove_date_conf_title),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            val serviceName = viewModel.getServiceName()
            Text(
                text = if (start) {
                    stringResource(MR.strings.track_remove_start_date_conf_text, serviceName)
                } else {
                    stringResource(MR.strings.track_remove_finish_date_conf_text, serviceName)
                },
            )
        },
        buttons = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small, Alignment.End),
            ) {
                TextButton(onClick = navigator::pop) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                FilledTonalButton(
                    onClick = {
                        viewModel.removeDate(context)
                        navigator.popTo { it is TrackInfoDialogHomeRoute }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(text = stringResource(MR.strings.action_remove))
                }
            }
        },
    )
}

@AssistedInject
class TrackDateRemoverViewModel(
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @Assisted private val start: Boolean,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(track: Track, trackerId: Long, start: Boolean): TrackDateRemoverViewModel
    }

    private val tracker = trackerManager.get(trackerId)!!

    fun getServiceName() = tracker.name

    fun removeDate(context: Context) {
        appScope.launch {
            tracker.updateWithRefresh(track, context) {
                if (start) {
                    tracker.setRemoteStartDate(it, null)
                } else {
                    tracker.setRemoteFinishDate(it, null)
                }
            }
        }
    }
}

private suspend fun Tracker.updateWithRefresh(
    track: Track,
    context: Context,
    update: suspend (DbTrack) -> Unit,
) {
    val dbTrack = track.toDbTrack()
    val current = if (supportsVolumes) {
        try {
            withContext(Dispatchers.IO) { refresh(dbTrack) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e) { "Failed to refresh track data id=$id" }
            withContext(Dispatchers.Main) {
                context.toast(context.stringResource(MR.strings.track_error, name, e.message ?: ""))
            }
            return
        }
    } else {
        dbTrack
    }
    update(current)
}

@Serializable
data class TrackerSearchRoute(
    val mangaId: Long,
    val initialQuery: String,
    val currentUrl: String?,
    val serviceId: Long,
) : NavKey

@Composable
fun TrackerSearchScreen(
    mangaId: Long,
    initialQuery: String,
    currentUrl: String?,
    serviceId: Long,
) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<TrackerSearchViewModel, TrackerSearchViewModel.Factory> {
        create(
            mangaId = mangaId,
            currentUrl = currentUrl,
            initialQuery = initialQuery,
            trackerId = serviceId,
        )
    }

    val state by viewModel.state.collectAsState()

    val textFieldState = rememberTextFieldState(initialQuery)
    TrackerSearch(
        state = textFieldState,
        onDispatchQuery = { viewModel.trackingSearch(textFieldState.text.toString()) },
        queryResult = state.queryResult,
        altTitles = state.altTitles,
        selected = state.selected,
        onSelectedChange = viewModel::updateSelection,
        onConfirmSelection = f@{ private: Boolean ->
            val selected = state.selected ?: return@f
            selected.private = private
            viewModel.registerTracking(selected)
            navigator.pop()
        },
        onDismissRequest = navigator::pop,
        supportsPrivateTracking = viewModel.supportsPrivateTracking,
    )
}

@AssistedInject
class TrackerSearchViewModel(
    @Assisted private val mangaId: Long,
    @Assisted private val currentUrl: String?,
    @Assisted initialQuery: String,
    @Assisted private val trackerId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    trackerManager: TrackerManager,
    getManga: GetManga,
) : ViewModel() {

    val state: StateFlow<TrackerSearchViewModel.State>
        field = MutableStateFlow<TrackerSearchViewModel.State>(State())

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(
            mangaId: Long,
            currentUrl: String?,
            initialQuery: String,
            trackerId: Long,
        ): TrackerSearchViewModel
    }

    private val tracker = trackerManager.get(trackerId)!!

    private var searchJob: Job? = null

    val supportsPrivateTracking = tracker.supportsPrivateTracking

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId)
            state.update { it.copy(altTitles = manga?.altTitles.orEmpty()) }

            // Run search on first launch
            if (initialQuery.isNotBlank()) {
                val remoteId = manga?.trackers?.entries
                    ?.find { it.key.trackerId == trackerId }
                    ?.value
                val isTracked = currentUrl != null
                trackingSearch(initialQuery, remoteId.takeUnless { isTracked })
            }
        }
    }

    fun trackingSearch(query: String, remoteId: String? = null) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            // To show loading state
            state.update { it.copy(queryResult = null, selected = null) }

            val (result, isFromId) = withContext(Dispatchers.IO) {
                try {
                    val byId = remoteId?.let { findById(it) }.orEmpty()
                    val results = byId
                        .ifEmpty { tracker.search(query) }
                        .distinctBy { it.remote_id }
                    Result.success(results) to byId.isNotEmpty()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Result.failure<List<TrackSearch>>(e) to false
                }
            }
            state.update { oldState ->
                val matches = result.getOrNull()
                oldState.copy(
                    queryResult = result,
                    selected = matches?.singleOrNull()?.takeIf { isFromId }
                        ?: matches?.find { it.tracking_url == currentUrl },
                )
            }
        }
    }

    private suspend fun findById(remoteId: String): List<TrackSearch> {
        return try {
            tracker.search("id:$remoteId")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            emptyList()
        }
    }

    fun registerTracking(item: TrackSearch) {
        appScope.launch { tracker.register(item, mangaId) }
    }

    fun updateSelection(selected: TrackSearch) {
        state.update { it.copy(selected = selected) }
    }

    @Immutable
    data class State(
        val queryResult: Result<List<TrackSearch>>? = null,
        val altTitles: List<String> = emptyList(),
        val selected: TrackSearch? = null,
    )
}

@Serializable
data class TrackerRemoveRoute(
    val mangaId: Long,
    val track: Track,
    val serviceId: Long,
) : NavKey

@Composable
fun TrackerRemoveScreen(
    mangaId: Long,
    track: Track,
    serviceId: Long,
) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<TrackerRemoveViewModel, TrackerRemoveViewModel.Factory> {
        create(mangaId = mangaId, track = track, trackerId = serviceId)
    }
    val serviceName = viewModel.getName()
    var removeRemoteTrack by remember { mutableStateOf(false) }
    AlertDialogContent(
        modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars),
        icon = {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.Delete,
                contentDescription = null,
            )
        },
        title = {
            Text(
                text = stringResource(MR.strings.track_delete_title, serviceName),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Text(
                    text = stringResource(MR.strings.track_delete_text, serviceName),
                )

                if (viewModel.isDeletable()) {
                    LabeledCheckbox(
                        label = stringResource(MR.strings.track_delete_remote_text, serviceName),
                        checked = removeRemoteTrack,
                        onCheckedChange = { removeRemoteTrack = it },
                    )
                }
            }
        },
        buttons = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    MaterialTheme.padding.small,
                    Alignment.End,
                ),
            ) {
                TextButton(onClick = navigator::pop) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                FilledTonalButton(
                    onClick = {
                        viewModel.unregisterTracking(serviceId)
                        if (removeRemoteTrack) viewModel.deleteMangaFromService()
                        navigator.pop()
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(text = stringResource(MR.strings.action_ok))
                }
            }
        },
    )
}

@AssistedInject
class TrackerRemoveViewModel(
    @Assisted private val mangaId: Long,
    @Assisted private val track: Track,
    @Assisted private val trackerId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val deleteTrack: DeleteTrack,
    trackerManager: TrackerManager,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long, track: Track, trackerId: Long): TrackerRemoveViewModel
    }

    private val tracker = trackerManager.get(trackerId)!!

    fun getName() = tracker.name

    fun isDeletable() = tracker is DeletableTracker

    fun deleteMangaFromService() {
        appScope.launch {
            try {
                (tracker as DeletableTracker).delete(track)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to delete entry from service" }
            }
        }
    }

    fun unregisterTracking(serviceId: Long) {
        appScope.launch { deleteTrack.await(mangaId, serviceId) }
    }
}

@Composable
fun TrackInfoDialog(
    mangaId: Long,
    mangaTitle: String,
    sourceId: Long,
    onDismissRequest: () -> Unit,
) {
    val sheetNavigator = rememberNavigator(TrackInfoDialogHomeRoute(mangaId, mangaTitle, sourceId))

    CompositionLocalProvider(LocalNavigator provides sheetNavigator) {
        AdaptiveSheet(
            onDismissRequest = onDismissRequest,
            enableImplicitDismiss = !sheetNavigator.canPop,
        ) {
            NavigatorDisplay(
                navigator = sheetNavigator,
                sizeTransform = SizeTransform(),
                transitionSpec = { fade },
                popTransitionSpec = { fade },
                predictivePopTransitionSpec = { fade },
                // Otherwise every picker reuses the first one's ViewModel, keyed only by class
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider {
                    entry<TrackerRemoveRoute> { route ->
                        TrackerRemoveScreen(route.mangaId, route.track, route.serviceId)
                    }
                    entry<TrackerSearchRoute> { route ->
                        TrackerSearchScreen(route.mangaId, route.initialQuery, route.currentUrl, route.serviceId)
                    }
                    entry<TrackProgressSelectorRoute> { route ->
                        TrackProgressSelectorScreen(route.track, route.serviceId, route.volumes)
                    }
                    entry<TrackDateRemoverRoute> { route ->
                        TrackDateRemoverScreen(route.track, route.serviceId, route.start)
                    }
                    entry<TrackDateSelectorRoute> { route ->
                        TrackDateSelectorScreen(route.track, route.serviceId, route.start)
                    }
                    entry<TrackInfoDialogHomeRoute> { route ->
                        TrackInfoDialogHomeScreen(route.mangaId, route.mangaTitle, route.sourceId)
                    }
                    entry<TrackScoreSelectorRoute> { route ->
                        TrackScoreSelectorScreen(route.track, route.serviceId)
                    }
                    entry<TrackStatusSelectorRoute> { route ->
                        TrackStatusSelectorScreen(route.track, route.serviceId)
                    }
                },
            )
        }
    }
}

private val fade = fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90))

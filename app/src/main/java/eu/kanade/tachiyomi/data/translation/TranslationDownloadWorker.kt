package eu.kanade.tachiyomi.data.translation

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import mihon.core.translation.TranslationModel
import mihon.core.translation.TranslationModels
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import java.io.IOException

/**
 * Downloads what it takes to translate pages with a model, also while the app isn't open as it's a lot.
 */
class TranslationDownloadWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    private val graph: AppGraph = context.metroGraph()

    @Inject private lateinit var translationModels: TranslationModels

    init {
        graph.inject(this)
    }

    override suspend fun getForegroundInfo() = ForegroundInfo(
        Notifications.ID_TRANSLATION_DOWNLOAD,
        notificationFor(percentage = 0),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    override suspend fun doWork(): Result = coroutineScope {
        val model = TranslationModel.valueOf(inputData.getString(MODEL_KEY)!!)
        setForegroundSafely()

        val notificationUpdates = translationModels.state(model)
            .filterIsInstance<TranslationModels.State.Downloading>()
            .map { (it.progress * 100).toInt() }
            .distinctUntilChanged()
            .onEach {
                applicationContext.notify(Notifications.ID_TRANSLATION_DOWNLOAD, notificationFor(it))
            }
            .launchIn(this)
        try {
            translationModels.download(model)
            Result.success()
        } catch (e: IOException) {
            logcat(LogPriority.ERROR, e) { "Unable to download the translation models" }
            Result.retry()
        } finally {
            notificationUpdates.cancel()
        }
    }

    private fun notificationFor(percentage: Int): Notification {
        return applicationContext.notificationBuilder(Notifications.CHANNEL_COMMON) {
            setContentTitle(applicationContext.stringResource(MR.strings.pref_translate_pages))
            setContentText(
                applicationContext.stringResource(MR.strings.pref_translate_pages_downloading, percentage),
            )
            setProgress(100, percentage, false)
            setSmallIcon(android.R.drawable.stat_sys_download)
            setOngoing(true)
            setOnlyAlertOnce(true)
        }.build()
    }

    companion object {
        private const val TAG = "TranslationDownload"
        private const val MODEL_KEY = "model"

        fun start(context: Context, model: TranslationModel) {
            val request = OneTimeWorkRequestBuilder<TranslationDownloadWorker>()
                .addTag(TAG)
                .setInputData(workDataOf(MODEL_KEY to model.name))
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            context.workManager.enqueueUniqueWork(nameFor(model), ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context, model: TranslationModel) {
            context.workManager.cancelUniqueWork(nameFor(model))
        }

        private fun nameFor(model: TranslationModel) = "$TAG-${model.name}"
    }
}

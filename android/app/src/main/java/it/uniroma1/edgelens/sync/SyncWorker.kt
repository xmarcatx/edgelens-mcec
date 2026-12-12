package it.uniroma1.edgelens.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import it.uniroma1.edgelens.EdgeLensApp
import it.uniroma1.edgelens.notifications.Notifier
import java.util.concurrent.TimeUnit

/**
 * Background upload of pending observations (WorkManager + coroutines).
 * Survives process death and waits for connectivity: Android may kill the app
 * at any time, so uploads are not tied to a screen.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as EdgeLensApp).container
        val report = container.observationRepository.syncPending()
        if (report.synced > 0 || report.failed > 0) {
            container.notifier.notify(
                Notifier.ID_SYNC,
                "Sync completed",
                "${report.viaEdge} via edge, ${report.viaFirebase} direct to Firebase, ${report.failed} failed",
            )
        }
        return if (report.failed > 0 && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "edgelens-sync"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

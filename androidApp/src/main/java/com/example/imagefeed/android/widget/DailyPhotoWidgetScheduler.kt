package com.example.imagefeed.android.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

internal object DailyPhotoWidgetScheduler {
    const val PERIODIC_WORK_NAME = "daily_photo_widget_periodic"
    const val ONE_TIME_WORK_NAME = "daily_photo_widget_one_time"
    private const val PERIODIC_INTERVAL_HOURS = 24L

    fun buildPeriodicWorkRequest(): PeriodicWorkRequest {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        return PeriodicWorkRequestBuilder<DailyPhotoWidgetWorker>(
            repeatInterval = PERIODIC_INTERVAL_HOURS,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        ).setConstraints(constraints)
            .build()
    }

    fun buildOneTimeWorkRequest(forceRefresh: Boolean): OneTimeWorkRequest {
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        return OneTimeWorkRequestBuilder<DailyPhotoWidgetWorker>()
            .setInputData(workDataOf(DailyPhotoWidgetWorker.KEY_FORCE_REFRESH to forceRefresh))
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    }

    fun enqueuePeriodicRefresh(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            buildPeriodicWorkRequest(),
        )
    }

    fun enqueueOneTimeRefresh(
        context: Context,
        forceRefresh: Boolean,
    ) {
        val policy = if (forceRefresh) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_WORK_NAME,
            policy,
            buildOneTimeWorkRequest(forceRefresh = forceRefresh),
        )
    }

    fun cancelPeriodicRefresh(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }
}

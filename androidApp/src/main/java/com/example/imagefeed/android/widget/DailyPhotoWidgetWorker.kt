package com.example.imagefeed.android.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.imagefeed.widget.DailyPhotoCache
import com.example.imagefeed.widget.DailyPhotoResult
import com.example.imagefeed.widget.di.WidgetMetroHelper
import java.time.LocalDate

internal class DailyPhotoWidgetWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val glanceIds =
            GlanceAppWidgetManager(applicationContext).getGlanceIds(DailyPhotoGlanceWidget::class.java)
        if (glanceIds.isEmpty()) return Result.success()

        val forceRefresh = inputData.getBoolean(KEY_FORCE_REFRESH, false)
        val existingCache = readFirstValidCache(glanceIds)

        if (shouldShowLoadingOnStart(forceRefresh = forceRefresh, existingCache = existingCache)) {
            updateAllWidgetsLoadingState(glanceIds, isLoading = true)
        }

        val todayKey = LocalDate.now().toString()
        val result =
            WidgetMetroHelper.resolveDailyPhoto(
                localDateKey = todayKey,
                cache = existingCache,
                forceRefresh = forceRefresh,
            )

        return when (result) {
            is DailyPhotoResult.Success -> {
                applySuccessState(glanceIds, result)
                DailyPhotoGlanceWidget().updateAll(applicationContext)
                Result.success()
            }
            is DailyPhotoResult.Error -> {
                applyErrorState(glanceIds, result)
                DailyPhotoGlanceWidget().updateAll(applicationContext)
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
            }
        }
    }

    private suspend fun readFirstValidCache(glanceIds: List<GlanceId>): DailyPhotoCache {
        for (glanceId in glanceIds) {
            val prefs =
                getAppWidgetState(
                    context = applicationContext,
                    definition = PreferencesGlanceStateDefinition,
                    glanceId = glanceId,
                )
            val cache = readCachedPhotoEntry(prefs)
            if (cache is DailyPhotoCache.Entry) return cache
        }
        return DailyPhotoCache.Empty
    }

    private suspend fun updateAllWidgetsLoadingState(
        glanceIds: List<GlanceId>,
        isLoading: Boolean,
    ) {
        for (glanceId in glanceIds) {
            updateAppWidgetState(applicationContext, glanceId) { prefs ->
                prefs[DailyPhotoWidgetPrefs.IS_LOADING_KEY] = isLoading
                prefs[DailyPhotoWidgetPrefs.HAS_ERROR_KEY] = false
            }
        }
        DailyPhotoGlanceWidget().updateAll(applicationContext)
    }

    private suspend fun applySuccessState(
        glanceIds: List<GlanceId>,
        result: DailyPhotoResult.Success,
    ) {
        for (glanceId in glanceIds) {
            updateAppWidgetState(applicationContext, glanceId) { prefs ->
                prefs[DailyPhotoWidgetPrefs.PHOTO_JSON_KEY] = result.photoJson
                prefs[DailyPhotoWidgetPrefs.LOCAL_DATE_KEY] = result.localDateKey
                prefs[DailyPhotoWidgetPrefs.IS_LOADING_KEY] = false
                prefs[DailyPhotoWidgetPrefs.HAS_ERROR_KEY] = false
            }
        }
    }

    private suspend fun applyErrorState(
        glanceIds: List<GlanceId>,
        result: DailyPhotoResult.Error,
    ) {
        for (glanceId in glanceIds) {
            updateAppWidgetState(applicationContext, glanceId) { prefs ->
                val update =
                    computeErrorFallbackUpdate(
                        existingPhotoJson = prefs[DailyPhotoWidgetPrefs.PHOTO_JSON_KEY].orEmpty(),
                        fallbackPhotoJson = result.fallbackPhotoJson.orEmpty(),
                        fallbackDateKey = result.fallbackDateKey.orEmpty(),
                    )
                if (update is ErrorFallbackUpdate.ApplyFallback) {
                    prefs[DailyPhotoWidgetPrefs.PHOTO_JSON_KEY] = update.photoJson
                    if (update.dateKey.isNotBlank()) {
                        prefs[DailyPhotoWidgetPrefs.LOCAL_DATE_KEY] = update.dateKey
                    }
                }
                prefs[DailyPhotoWidgetPrefs.IS_LOADING_KEY] = false
                prefs[DailyPhotoWidgetPrefs.HAS_ERROR_KEY] = true
            }
        }
    }

    companion object {
        const val KEY_FORCE_REFRESH = "force_refresh"
        private const val MAX_RETRY_ATTEMPTS = 2
    }
}

package com.example.imagefeed.android.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class DailyPhotoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyPhotoGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DailyPhotoWidgetScheduler.enqueuePeriodicRefresh(context)
        DailyPhotoWidgetScheduler.enqueueOneTimeRefresh(context = context, forceRefresh = false)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        DailyPhotoWidgetScheduler.enqueueOneTimeRefresh(context = context, forceRefresh = false)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        DailyPhotoWidgetScheduler.cancelPeriodicRefresh(context)
    }
}

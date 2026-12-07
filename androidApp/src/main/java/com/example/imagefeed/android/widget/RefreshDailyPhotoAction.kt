package com.example.imagefeed.android.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback

internal class RefreshDailyPhotoAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        DailyPhotoWidgetScheduler.enqueueOneTimeRefresh(
            context = context,
            forceRefresh = true,
        )
    }
}

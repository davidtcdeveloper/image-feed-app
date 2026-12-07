package com.example.imagefeed.android.widget

import android.graphics.Bitmap
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.imagefeed.model.Photo
import com.example.imagefeed.widget.DailyPhotoCache
import com.example.imagefeed.widget.DecodePhotoResult
import kotlin.math.roundToInt

internal sealed interface WidgetPhotoUiState {
    data object Empty : WidgetPhotoUiState

    data class Loaded(
        val photo: Photo,
    ) : WidgetPhotoUiState
}

internal sealed interface WidgetBitmapState {
    data object Loading : WidgetBitmapState

    data class Loaded(
        val bitmap: Bitmap,
    ) : WidgetBitmapState

    data object Unavailable : WidgetBitmapState
}

internal sealed interface ErrorFallbackUpdate {
    data object PreserveExisting : ErrorFallbackUpdate

    data class ApplyFallback(
        val photoJson: String,
        val dateKey: String,
    ) : ErrorFallbackUpdate
}

internal object DailyPhotoWidgetPrefs {
    val PHOTO_JSON_KEY = stringPreferencesKey("daily_photo_json")
    val LOCAL_DATE_KEY = stringPreferencesKey("daily_photo_local_date")
    val IS_LOADING_KEY = booleanPreferencesKey("daily_photo_is_loading")
    val HAS_ERROR_KEY = booleanPreferencesKey("daily_photo_has_error")
}

internal data class WidgetImageBounds(
    val widthPx: Int,
    val heightPx: Int,
)

internal const val MIN_WIDGET_IMAGE_PX = 64
internal const val MAX_WIDGET_IMAGE_PX = 512
internal const val WIDGET_IMAGE_QUALITY = 80

/**
 * Computes pixel dimensions bounded to [MIN_WIDGET_IMAGE_PX]..[MAX_WIDGET_IMAGE_PX] so
 * RemoteViews bitmaps stay well below Android's ~1 MB IPC binder transaction ceiling.
 */
internal fun computeWidgetImageBounds(
    widthDp: Float,
    heightDp: Float,
    density: Float,
): WidgetImageBounds {
    val safeDensity = if (density > 0f) density else 1f
    val rawWidthPx = (widthDp * safeDensity).roundToInt()
    val rawHeightPx = (heightDp * safeDensity).roundToInt()
    return WidgetImageBounds(
        widthPx = rawWidthPx.coerceIn(MIN_WIDGET_IMAGE_PX, MAX_WIDGET_IMAGE_PX),
        heightPx = rawHeightPx.coerceIn(MIN_WIDGET_IMAGE_PX, MAX_WIDGET_IMAGE_PX),
    )
}

internal fun buildWidgetPhotoDeepLinkUri(photoId: String): String = "imagefeed://photo/$photoId"

internal fun buildDailyPhotoCacheFromValues(
    photoJson: String,
    dateKey: String,
): DailyPhotoCache =
    if (photoJson.isNotBlank() && dateKey.isNotBlank()) {
        DailyPhotoCache.Entry(photoJson = photoJson, dateKey = dateKey)
    } else {
        DailyPhotoCache.Empty
    }

internal fun readCachedPhotoEntry(prefs: Preferences): DailyPhotoCache {
    val photoJson = prefs[DailyPhotoWidgetPrefs.PHOTO_JSON_KEY].orEmpty()
    val dateKey = prefs[DailyPhotoWidgetPrefs.LOCAL_DATE_KEY].orEmpty()
    return buildDailyPhotoCacheFromValues(photoJson = photoJson, dateKey = dateKey)
}

internal fun toWidgetPhotoUiState(decoded: DecodePhotoResult): WidgetPhotoUiState =
    when (decoded) {
        is DecodePhotoResult.Success -> WidgetPhotoUiState.Loaded(decoded.photo)
        DecodePhotoResult.Empty, DecodePhotoResult.Invalid -> WidgetPhotoUiState.Empty
    }

internal fun shouldShowLoadingOnStart(
    forceRefresh: Boolean,
    existingCache: DailyPhotoCache,
): Boolean = forceRefresh || existingCache is DailyPhotoCache.Empty

internal fun computeErrorFallbackUpdate(
    existingPhotoJson: String,
    fallbackPhotoJson: String,
    fallbackDateKey: String,
): ErrorFallbackUpdate =
    if (existingPhotoJson.isBlank() && fallbackPhotoJson.isNotBlank()) {
        ErrorFallbackUpdate.ApplyFallback(
            photoJson = fallbackPhotoJson,
            dateKey = fallbackDateKey,
        )
    } else {
        ErrorFallbackUpdate.PreserveExisting
    }

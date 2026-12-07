package com.example.imagefeed.widget

import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo

sealed class DecodePhotoResult {
    data class Success(
        val photo: Photo,
    ) : DecodePhotoResult()

    data object Empty : DecodePhotoResult()

    data object Invalid : DecodePhotoResult()
}

sealed class DailyPhotoCache {
    data object Empty : DailyPhotoCache()

    data class Entry(
        val photoJson: String,
        val dateKey: String,
    ) : DailyPhotoCache()
}

sealed class DailyPhotoResult {
    data class Success(
        val photo: Photo,
        val photoJson: String,
        val localDateKey: String,
        val isFromCache: Boolean,
    ) : DailyPhotoResult()

    data class Error(
        val error: AppError,
        val fallbackPhoto: Photo? = null,
        val fallbackPhotoJson: String? = null,
        val fallbackDateKey: String? = null,
    ) : DailyPhotoResult()
}

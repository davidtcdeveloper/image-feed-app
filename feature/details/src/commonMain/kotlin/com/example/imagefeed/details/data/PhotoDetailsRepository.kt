package com.example.imagefeed.details.data

import com.example.imagefeed.details.model.PhotoStats
import com.example.imagefeed.model.Photo

interface PhotoDetailsRepository {
    suspend fun getPhotoDetails(
        id: String,
        forceRefresh: Boolean = false,
    ): Photo

    suspend fun getPhotoStats(
        id: String,
        forceRefresh: Boolean = false,
    ): PhotoStats
}

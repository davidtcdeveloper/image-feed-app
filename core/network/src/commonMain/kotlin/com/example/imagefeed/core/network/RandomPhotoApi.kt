package com.example.imagefeed.core.network

import com.example.imagefeed.model.Photo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter

interface RandomPhotoApi {
    suspend fun getRandomPhotos(
        orientation: String? = null,
        query: String? = null,
        count: Int? = null,
    ): List<Photo>
}

class KtorRandomPhotoApi(
    private val client: HttpClient,
) : RandomPhotoApi {
    override suspend fun getRandomPhotos(
        orientation: String?,
        query: String?,
        count: Int?,
    ): List<Photo> =
        client
            .get("photos/random") {
                orientation?.let { parameter("orientation", it) }
                query?.let { parameter("query", it) }
                count?.let { parameter("count", it) }
            }.body()
}

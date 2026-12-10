package com.example.imagefeed.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PhotoCollection(
    val id: String,
    val title: String,
    val description: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("total_photos") val totalPhotos: Int,
    val private: Boolean? = null,
    @SerialName("cover_photo") val coverPhoto: Photo? = null,
    val user: User,
    val links: CollectionLinks? = null,
    @SerialName("preview_photos") val previewPhotos: List<PreviewPhoto>? = null,
) {
    @Suppress("unused") // Exposed for Swift Export where NSObject.description shadows val description
    val descriptionText: String?
        get() = description
}

@Serializable
data class PreviewPhoto(
    val id: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("blur_hash") val blurHash: String? = null,
    val urls: PhotoUrls,
)

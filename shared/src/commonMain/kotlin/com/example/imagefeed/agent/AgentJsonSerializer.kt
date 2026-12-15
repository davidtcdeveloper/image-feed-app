package com.example.imagefeed.agent

import com.example.imagefeed.core.agent.contract.AgentContent
import com.example.imagefeed.model.CollectionSummary
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoCollection
import com.example.imagefeed.model.SearchResponse
import com.example.imagefeed.model.Topic
import com.example.imagefeed.model.User
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

private const val UTM_QUERY = "utm_source=ImageFeedApp&utm_medium=referral"

private val agentJson =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

internal fun photoResourceLink(photo: Photo): AgentContent.ResourceLink =
    AgentContent.ResourceLink(
        uri = "imagefeed://photo/${photo.id}/image",
        name = photo.altDescription ?: photo.description ?: "Photo ${photo.id}",
        description = "Photo by ${photo.user.name} (@${photo.user.username})",
        mimeType = AgentContent.DEFAULT_IMAGE_MIME_TYPE,
    )

internal fun photoSummaryJson(photo: Photo): JsonObject =
    buildJsonObject {
        put("id", photo.id)
        put("width", photo.width)
        put("height", photo.height)
        photo.color?.let { put("color", it) }
        photo.description?.let { put("description", it) }
        photo.altDescription?.let { put("alt_description", it) }
        put("urls", agentJson.encodeToJsonElement(photo.urls))
        put("attribution", attributionJson(photo))
    }

internal fun encodePhotoDetailsJson(
    photo: Photo,
    stats: OptionalPhotoStats,
    inlineImageErrors: List<InlineImageFailure> = emptyList(),
): String =
    buildJsonObject {
        put("photo", agentJson.encodeToJsonElement(photo))
        when (stats) {
            is OptionalPhotoStats.Available -> put("stats", agentJson.encodeToJsonElement(stats.stats))
            is OptionalPhotoStats.Unavailable -> put("stats_error", stats.reason)
        }
        put("attribution", attributionJson(photo))
        if (inlineImageErrors.isNotEmpty()) {
            put(
                "inline_image_errors",
                buildJsonArray {
                    inlineImageErrors.forEach { failure ->
                        add(
                            buildJsonObject {
                                put("photo_id", failure.photoId)
                                put("error_code", failure.errorCode)
                                put("message", failure.message)
                            },
                        )
                    }
                },
            )
        }
    }.toString()

internal fun encodeTopicsJson(topics: List<Topic>): String =
    buildJsonObject {
        put("count", topics.size)
        put(
            "topics",
            buildJsonArray {
                topics.forEach { topic ->
                    add(
                        buildJsonObject {
                            put("id", topic.id)
                            put("slug", topic.slug)
                            put("title", topic.title)
                            topic.description?.let { put("description", it) }
                            topic.publishedAt?.let { put("published_at", it) }
                            topic.updatedAt?.let { put("updated_at", it) }
                            put("total_photos", topic.totalPhotos)
                            topic.status?.let { put("status", it) }
                            put("topic_url", appendReferral("https://unsplash.com/t/${topic.slug}"))
                            topic.coverPhoto?.let { put("cover_photo", photoSummaryJson(it)) }
                            topic.owners?.let { owners ->
                                put("owners", buildJsonArray { owners.forEach { add(userSummaryJson(it)) } })
                            }
                        },
                    )
                }
            },
        )
    }.toString()

internal fun collectionJson(collection: PhotoCollection): JsonObject =
    buildJsonObject {
        put("id", collection.id)
        put("title", collection.title)
        collection.description?.let { put("description", it) }
        put("total_photos", collection.totalPhotos)
        put("user", userSummaryJson(collection.user))
        collection.coverPhoto?.let { put("cover_photo", photoSummaryJson(it)) }
        collection.previewPhotos?.let { put("preview_photos", agentJson.encodeToJsonElement(it)) }
        val rawUrl = collection.links?.html ?: "https://unsplash.com/collections/${collection.id}"
        put("collection_url", appendReferral(rawUrl))
    }

internal fun encodeSearchCollectionsJson(response: SearchResponse<CollectionSummary>): String =
    buildJsonObject {
        put("total", response.total)
        put("total_pages", response.totalPages)
        put(
            "results",
            buildJsonArray {
                response.results.forEach { item ->
                    add(
                        buildJsonObject {
                            put("id", item.id)
                            put("title", item.title)
                            item.description?.let { put("description", it) }
                            put("total_photos", item.totalPhotos)
                            put("user", userSummaryJson(item.user))
                            item.coverPhoto?.let { put("cover_photo", photoSummaryJson(it)) }
                            val rawUrl = item.links?.html ?: "https://unsplash.com/collections/${item.id}"
                            put("collection_url", appendReferral(rawUrl))
                        },
                    )
                }
            },
        )
    }.toString()

internal fun encodeUserProfileJson(
    user: User,
    stats: OptionalUserStats,
): String =
    buildJsonObject {
        put("user", userSummaryJson(user))
        when (stats) {
            OptionalUserStats.Omitted -> Unit
            is OptionalUserStats.Available -> put("stats", agentJson.encodeToJsonElement(stats.stats))
            is OptionalUserStats.Unavailable -> put("stats_error", stats.reason)
        }
    }.toString()

internal fun userSummaryJson(user: User): JsonObject =
    buildJsonObject {
        put("id", user.id)
        put("username", user.username)
        put("name", user.name)
        user.bio?.let { put("bio", it) }
        user.location?.let { put("location", it) }
        user.portfolioUrl?.let { put("portfolio_url", it) }
        user.social?.let { put("social", agentJson.encodeToJsonElement(it)) }
        user.totalLikes?.let { put("total_likes", it) }
        user.totalPhotos?.let { put("total_photos", it) }
        user.totalCollections?.let { put("total_collections", it) }
        put("profile_url", appendReferral(user.links.html))
        put("profile_image", agentJson.encodeToJsonElement(user.profileImage))
    }

internal fun attributionJson(photo: Photo): JsonObject =
    buildJsonObject {
        put("photographer_name", photo.user.name)
        put("photographer_username", photo.user.username)
        put("photographer_profile_url", appendReferral(photo.user.links.html))
        put("photo_url", appendReferral(photo.links.html))
    }

internal fun appendReferral(url: String): String =
    if (url.contains("utm_source=")) {
        url
    } else {
        val separator = if (url.contains("?")) "&" else "?"
        "$url$separator$UTM_QUERY"
    }

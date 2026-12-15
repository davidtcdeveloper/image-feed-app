package com.example.imagefeed.widget

import com.example.imagefeed.core.network.RandomPhotoApi
import com.example.imagefeed.core.network.toAppError
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal val widgetPhotoJson =
    Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        isLenient = true
    }

internal fun decodePhotoJson(
    cachedJson: String,
    json: Json = widgetPhotoJson,
): DecodePhotoResult {
    if (cachedJson.isBlank()) return DecodePhotoResult.Empty
    return try {
        DecodePhotoResult.Success(json.decodeFromString<Photo>(cachedJson))
    } catch (_: SerializationException) {
        DecodePhotoResult.Invalid
    } catch (_: IllegalArgumentException) {
        DecodePhotoResult.Invalid
    }
}

internal class DailyPhotoCoordinator internal constructor(
    private val randomPhotoApi: RandomPhotoApi,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val forceRefreshCooldown: Duration = 10.seconds,
    private val json: Json = widgetPhotoJson,
) {
    private val mutex = Mutex()
    private var isRefreshInFlight: Boolean = false
    private var lastForceRefreshMark: ComparableTimeMark? = null

    fun decodeCachedPhoto(cachedJson: String): DecodePhotoResult = decodePhotoJson(cachedJson, json)

    suspend fun resolveDailyPhoto(
        localDateKey: String,
        cache: DailyPhotoCache = DailyPhotoCache.Empty,
        forceRefresh: Boolean = false,
    ): DailyPhotoResult {
        val validCache = validateCache(cache)

        if (!forceRefresh && validCache is ValidCache.Present && validCache.dateKey == localDateKey) {
            return DailyPhotoResult.Success(
                photo = validCache.photo,
                photoJson = validCache.photoJson,
                localDateKey = localDateKey,
                isFromCache = true,
            )
        }

        // Mutex is required because DailyPhotoCoordinator is a @SingleIn(WidgetScope) singleton
        // shared across concurrent widget refreshes (e.g., multiple Glance IDs or WidgetKit
        // timeline families), so isRefreshInFlight and lastForceRefreshMark must be checked and
        // updated atomically to coalesce overlapping calls and enforce the cooldown.
        // We use kotlinx.coroutines.sync.Mutex instead of a single-thread executor because Mutex is
        // KMP-portable in commonMain without allocating/closing a dedicated OS thread, avoids
        // dispatcher hops, works directly with TestDispatcher in commonTest, and is never held
        // across the suspending network call below.
        val admitted =
            mutex.withLock {
                if (isRefreshInFlight) {
                    false
                } else if (forceRefresh && isWithinCooldownLocked()) {
                    false
                } else {
                    if (forceRefresh) {
                        lastForceRefreshMark = timeSource.markNow()
                    }
                    isRefreshInFlight = true
                    true
                }
            }

        if (!admitted) {
            return if (validCache is ValidCache.Present) {
                DailyPhotoResult.Success(
                    photo = validCache.photo,
                    photoJson = validCache.photoJson,
                    localDateKey = validCache.dateKey.ifBlank { localDateKey },
                    isFromCache = true,
                )
            } else {
                DailyPhotoResult.Error(error = AppError.Network)
            }
        }

        val fallbackPhoto = (validCache as? ValidCache.Present)?.photo
        val fallbackPhotoJson = (validCache as? ValidCache.Present)?.photoJson
        val fallbackDateKey = (validCache as? ValidCache.Present)?.dateKey?.ifBlank { null }

        return try {
            val photo = randomPhotoApi.getRandomPhotos(count = 1).firstOrNull()
            if (photo != null) {
                DailyPhotoResult.Success(
                    photo = photo,
                    photoJson = json.encodeToString(photo),
                    localDateKey = localDateKey,
                    isFromCache = false,
                )
            } else {
                DailyPhotoResult.Error(
                    error = AppError.NotFound,
                    fallbackPhoto = fallbackPhoto,
                    fallbackPhotoJson = fallbackPhotoJson,
                    fallbackDateKey = fallbackDateKey,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            DailyPhotoResult.Error(
                error = e.toAppError(),
                fallbackPhoto = fallbackPhoto,
                fallbackPhotoJson = fallbackPhotoJson,
                fallbackDateKey = fallbackDateKey,
            )
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    isRefreshInFlight = false
                }
            }
        }
    }

    private fun validateCache(cache: DailyPhotoCache): ValidCache =
        when (cache) {
            DailyPhotoCache.Empty -> ValidCache.None
            is DailyPhotoCache.Entry -> {
                when (val decoded = decodeCachedPhoto(cache.photoJson)) {
                    is DecodePhotoResult.Success ->
                        ValidCache.Present(
                            photo = decoded.photo,
                            photoJson = cache.photoJson,
                            dateKey = cache.dateKey,
                        )
                    DecodePhotoResult.Empty, DecodePhotoResult.Invalid -> ValidCache.None
                }
            }
        }

    private fun isWithinCooldownLocked(): Boolean {
        val mark = lastForceRefreshMark ?: return false
        return mark.elapsedNow() < forceRefreshCooldown
    }

    private sealed interface ValidCache {
        data object None : ValidCache

        data class Present(
            val photo: Photo,
            val photoJson: String,
            val dateKey: String,
        ) : ValidCache
    }
}

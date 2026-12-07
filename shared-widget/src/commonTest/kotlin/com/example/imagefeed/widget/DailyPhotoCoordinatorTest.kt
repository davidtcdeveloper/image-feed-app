package com.example.imagefeed.widget

import com.example.imagefeed.core.network.RandomPhotoApi
import com.example.imagefeed.model.AppError
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.widget.di.WidgetMetroHelper
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class DailyPhotoCoordinatorTest {
    private class FakeRandomPhotoApi(
        private val handler: suspend (orientation: String?, query: String?, count: Int?) -> List<Photo>,
    ) : RandomPhotoApi {
        var callCount: Int = 0
        var lastCount: Int? = null

        override suspend fun getRandomPhotos(
            orientation: String?,
            query: String?,
            count: Int?,
        ): List<Photo> {
            callCount++
            lastCount = count
            return handler(orientation, query, count)
        }
    }

    private fun samplePhoto(id: String = "p-1"): Photo =
        Photo(
            id = id,
            width = 1080,
            height = 1350,
            urls =
                PhotoUrls(
                    raw = "https://images.unsplash.com/photo-$id?ixid=test",
                    full = "full-$id",
                    regular = "regular-$id",
                    small = "small-$id",
                    thumb = "thumb-$id",
                ),
            user =
                User(
                    id = "u-$id",
                    username = "user_$id",
                    name = "Photographer $id",
                    profileImage = ProfileImage("s", "m", "l"),
                    links = UserLinks("s", "h", "p"),
                ),
            links = PhotoLinks("s", "h", "d", "https://api.unsplash.com/photos/$id/download"),
        )

    @Test
    fun cacheHitSameDateReturnsCachedWithoutNetworkCall() =
        runTest {
            val api = FakeRandomPhotoApi { _, _, _ -> error("Network should not be called") }
            val coordinator = DailyPhotoCoordinator(api)
            val cached = samplePhoto("cached-1")
            val cachedJson = widgetPhotoJson.encodeToString(cached)

            val result =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-07",
                    cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )

            val success = assertIs<DailyPhotoResult.Success>(result)
            assertTrue(success.isFromCache)
            assertEquals("cached-1", success.photo.id)
            assertEquals("2026-12-07", success.localDateKey)
            assertEquals(0, api.callCount)
        }

    @Test
    fun dayRolloverFetchesNewPhotoAndReturnsUpdatedJson() =
        runTest {
            val fresh = samplePhoto("fresh-2")
            val api = FakeRandomPhotoApi { _, _, _ -> listOf(fresh) }
            val coordinator = DailyPhotoCoordinator(api)
            val oldJson = widgetPhotoJson.encodeToString(samplePhoto("old-1"))

            val result =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-08",
                    cache = DailyPhotoCache.Entry(photoJson = oldJson, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )

            val success = assertIs<DailyPhotoResult.Success>(result)
            assertFalse(success.isFromCache)
            assertEquals("fresh-2", success.photo.id)
            assertEquals("2026-12-08", success.localDateKey)
            assertEquals(1, api.callCount)
            assertEquals(1, api.lastCount)
            val decoded = assertIs<DecodePhotoResult.Success>(coordinator.decodeCachedPhoto(success.photoJson))
            assertEquals("fresh-2", decoded.photo.id)
        }

    @Test
    fun corruptedCacheFallsBackToNetworkFetch() =
        runTest {
            val fresh = samplePhoto("fresh-3")
            val api = FakeRandomPhotoApi { _, _, _ -> listOf(fresh) }
            val coordinator = DailyPhotoCoordinator(api)

            val result =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-07",
                    cache = DailyPhotoCache.Entry(photoJson = "{not-valid-json", dateKey = "2026-12-07"),
                    forceRefresh = false,
                )

            val success = assertIs<DailyPhotoResult.Success>(result)
            assertFalse(success.isFromCache)
            assertEquals("fresh-3", success.photo.id)
            assertEquals(1, api.callCount)
        }

    @Test
    fun networkErrorPreservesValidFallbackAndDropsCorruptedFallback() =
        runTest {
            val api =
                FakeRandomPhotoApi { _, _, _ ->
                    throw HttpRequestTimeoutException("https://api.unsplash.com/photos/random", 5000L)
                }
            val coordinator = DailyPhotoCoordinator(api)
            val cached = samplePhoto("fallback-1")
            val cachedJson = widgetPhotoJson.encodeToString(cached)

            val errorWithCache =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-08",
                    cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )
            val err1 = assertIs<DailyPhotoResult.Error>(errorWithCache)
            assertEquals(AppError.Timeout, err1.error)
            assertEquals("fallback-1", err1.fallbackPhoto?.id)
            assertEquals(cachedJson, err1.fallbackPhotoJson)
            assertEquals("2026-12-07", err1.fallbackDateKey)

            val errorWithCorrupted =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-08",
                    cache = DailyPhotoCache.Entry(photoJson = "corrupted", dateKey = "2026-12-07"),
                    forceRefresh = false,
                )
            val err2 = assertIs<DailyPhotoResult.Error>(errorWithCorrupted)
            assertEquals(AppError.Timeout, err2.error)
            assertNull(err2.fallbackPhoto)
            assertNull(err2.fallbackPhotoJson)
            assertNull(err2.fallbackDateKey)
        }

    @Test
    fun emptyResponseReturnsNotFoundWithFallback() =
        runTest {
            val api = FakeRandomPhotoApi { _, _, _ -> emptyList() }
            val coordinator = DailyPhotoCoordinator(api)
            val cachedJson = widgetPhotoJson.encodeToString(samplePhoto("fallback-empty"))

            val result =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-08",
                    cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )

            val err = assertIs<DailyPhotoResult.Error>(result)
            assertEquals(AppError.NotFound, err.error)
            assertEquals("fallback-empty", err.fallbackPhoto?.id)
        }

    @Test
    fun forceRefreshCooldownPreventsRapidQuotaBurn() =
        runTest {
            val timeSource = TestTimeSource()
            var seq = 0
            val api = FakeRandomPhotoApi { _, _, _ -> listOf(samplePhoto("p-${++seq}")) }
            val coordinator =
                DailyPhotoCoordinator(
                    randomPhotoApi = api,
                    timeSource = timeSource,
                    forceRefreshCooldown = 10.seconds,
                )

            val first =
                assertIs<DailyPhotoResult.Success>(
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-07",
                        cache = DailyPhotoCache.Empty,
                        forceRefresh = true,
                    ),
                )
            assertEquals("p-1", first.photo.id)
            assertFalse(first.isFromCache)
            assertEquals(1, api.callCount)

            // 5 seconds later: still within 10s cooldown -> returns cached photo, 0 network calls
            timeSource += 5.seconds
            val duringCooldown =
                assertIs<DailyPhotoResult.Success>(
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-07",
                        cache = DailyPhotoCache.Entry(photoJson = first.photoJson, dateKey = "2026-12-07"),
                        forceRefresh = true,
                    ),
                )
            assertTrue(duringCooldown.isFromCache)
            assertEquals("p-1", duringCooldown.photo.id)
            assertEquals(1, api.callCount)

            // Also test uncached during cooldown -> Error without network call
            val uncachedDuringCooldown =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-07",
                    cache = DailyPhotoCache.Empty,
                    forceRefresh = true,
                )
            assertIs<DailyPhotoResult.Error>(uncachedDuringCooldown)
            assertEquals(1, api.callCount)

            // Advance past 10s cooldown -> fetches p-2
            timeSource += 5.seconds
            val afterCooldown =
                assertIs<DailyPhotoResult.Success>(
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-07",
                        cache = DailyPhotoCache.Entry(photoJson = first.photoJson, dateKey = "2026-12-07"),
                        forceRefresh = true,
                    ),
                )
            assertFalse(afterCooldown.isFromCache)
            assertEquals("p-2", afterCooldown.photo.id)
            assertEquals(2, api.callCount)
        }

    @Test
    fun overlappingRefreshCoalescesWithoutHoldingMutexAcrossNetwork() =
        runTest {
            val gate = CompletableDeferred<List<Photo>>()
            val api = FakeRandomPhotoApi { _, _, _ -> gate.await() }
            val coordinator = DailyPhotoCoordinator(api)
            val cachedJson = widgetPhotoJson.encodeToString(samplePhoto("cached-inflight"))

            val firstCall =
                async {
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-08",
                        cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "2026-12-07"),
                        forceRefresh = false,
                    )
                }
            runCurrent()

            // Second call while first is suspended in network I/O should immediately return cached fallback
            val overlappingCall =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-08",
                    cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )
            val overlappingSuccess = assertIs<DailyPhotoResult.Success>(overlappingCall)
            assertTrue(overlappingSuccess.isFromCache)
            assertEquals("cached-inflight", overlappingSuccess.photo.id)
            assertEquals(1, api.callCount)

            gate.complete(listOf(samplePhoto("fresh-inflight")))
            val firstSuccess = assertIs<DailyPhotoResult.Success>(firstCall.await())
            assertFalse(firstSuccess.isFromCache)
            assertEquals("fresh-inflight", firstSuccess.photo.id)
        }

    @Test
    fun cancellationResetsInFlightFlag() =
        runTest {
            val gate = CompletableDeferred<List<Photo>>()
            var shouldBlock = true
            val api =
                FakeRandomPhotoApi { _, _, _ ->
                    if (shouldBlock) {
                        gate.await()
                    } else {
                        listOf(samplePhoto("recovered"))
                    }
                }
            val coordinator = DailyPhotoCoordinator(api)

            val job =
                launch {
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-07",
                        cache = DailyPhotoCache.Empty,
                        forceRefresh = false,
                    )
                }
            runCurrent()
            job.cancel()
            advanceTimeBy(1)
            runCurrent()

            shouldBlock = false
            val recovered =
                assertIs<DailyPhotoResult.Success>(
                    coordinator.resolveDailyPhoto(
                        localDateKey = "2026-12-07",
                        cache = DailyPhotoCache.Empty,
                        forceRefresh = false,
                    ),
                )
            assertEquals("recovered", recovered.photo.id)
            assertEquals(2, api.callCount)
        }

    @Test
    fun widgetMetroHelperDecodeCachedPhotoHandlesValidEmptyAndInvalidJson() {
        val photo = samplePhoto("helper-1")
        val json = widgetPhotoJson.encodeToString(photo)

        val decoded = assertIs<DecodePhotoResult.Success>(WidgetMetroHelper.decodeCachedPhoto(json))
        assertEquals("helper-1", decoded.photo.id)

        assertIs<DecodePhotoResult.Empty>(WidgetMetroHelper.decodeCachedPhoto(""))
        assertIs<DecodePhotoResult.Empty>(WidgetMetroHelper.decodeCachedPhoto("   "))
        assertIs<DecodePhotoResult.Invalid>(WidgetMetroHelper.decodeCachedPhoto("{invalid"))
    }

    @Test
    fun widgetMetroHelperResolveDailyPhotoInstantiatesGraphOnCacheHit() =
        runTest {
            val photo = samplePhoto("metro-cache-1")
            val json = widgetPhotoJson.encodeToString(photo)

            val result =
                WidgetMetroHelper.resolveDailyPhoto(
                    localDateKey = "2026-12-07",
                    cache = DailyPhotoCache.Entry(photoJson = json, dateKey = "2026-12-07"),
                    forceRefresh = false,
                )

            val success = assertIs<DailyPhotoResult.Success>(result)
            assertTrue(success.isFromCache)
            assertEquals("metro-cache-1", success.photo.id)
            assertEquals("2026-12-07", success.localDateKey)
        }

    @Test
    fun blankCacheDateKeyTreatsEntryAsStaleAndFallsBackSafely() =
        runTest {
            val api =
                FakeRandomPhotoApi { _, _, _ ->
                    throw HttpRequestTimeoutException("https://api.unsplash.com/photos/random", 5000L)
                }
            val coordinator = DailyPhotoCoordinator(api)
            val cachedJson = widgetPhotoJson.encodeToString(samplePhoto("blank-date-1"))

            val result =
                coordinator.resolveDailyPhoto(
                    localDateKey = "2026-12-07",
                    cache = DailyPhotoCache.Entry(photoJson = cachedJson, dateKey = "   "),
                    forceRefresh = false,
                )

            val err = assertIs<DailyPhotoResult.Error>(result)
            assertEquals(AppError.Timeout, err.error)
            assertEquals("blank-date-1", err.fallbackPhoto?.id)
            assertNull(err.fallbackDateKey)
        }
}

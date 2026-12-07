package com.example.imagefeed.android.widget

import androidx.work.NetworkType
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.widget.DailyPhotoCache
import com.example.imagefeed.widget.DecodePhotoResult
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DailyPhotoWidgetTest {
    @Test
    fun computeWidgetImageBounds_clampsLargeDensityTo512Max() {
        val bounds = computeWidgetImageBounds(widthDp = 300f, heightDp = 280f, density = 3.0f)
        assertEquals(MAX_WIDGET_IMAGE_PX, bounds.widthPx)
        assertEquals(MAX_WIDGET_IMAGE_PX, bounds.heightPx)
    }

    @Test
    fun computeWidgetImageBounds_clampsTinySizeTo64Min() {
        val bounds = computeWidgetImageBounds(widthDp = 16f, heightDp = 24f, density = 1.0f)
        assertEquals(MIN_WIDGET_IMAGE_PX, bounds.widthPx)
        assertEquals(MIN_WIDGET_IMAGE_PX, bounds.heightPx)
    }

    @Test
    fun computeWidgetImageBounds_preservesInRangePixelsAndGuardsInvalidDensity() {
        val normal = computeWidgetImageBounds(widthDp = 120f, heightDp = 120f, density = 2.0f)
        assertEquals(240, normal.widthPx)
        assertEquals(240, normal.heightPx)

        val zeroDensity = computeWidgetImageBounds(widthDp = 200f, heightDp = 150f, density = 0f)
        assertEquals(200, zeroDensity.widthPx)
        assertEquals(150, zeroDensity.heightPx)
    }

    @Test
    fun optimalWidgetUrlUsesBoundedWidthAndQuality() {
        val urls =
            PhotoUrls(
                raw = "https://images.unsplash.com/photo-123?ixid=abc",
                full = "https://images.unsplash.com/photo-123?ixid=abc",
                regular = "https://images.unsplash.com/photo-123?ixid=abc",
                small = "https://images.unsplash.com/photo-123?ixid=abc",
                thumb = "https://images.unsplash.com/photo-123?ixid=abc",
            )
        val bounds = computeWidgetImageBounds(widthDp = 240f, heightDp = 240f, density = 3.0f)
        val optimalUrl = urls.getOptimalUrl(targetWidthPx = bounds.widthPx, quality = WIDGET_IMAGE_QUALITY)
        assertEquals(
            "https://images.unsplash.com/photo-123?ixid=abc&w=512&q=80&auto=format",
            optimalUrl,
        )
    }

    @Test
    fun buildDailyPhotoCacheFromValues_handlesEmptyAndValidEntries() {
        assertEquals(
            DailyPhotoCache.Empty,
            buildDailyPhotoCacheFromValues(photoJson = "", dateKey = "2026-12-07"),
        )
        assertEquals(
            DailyPhotoCache.Empty,
            buildDailyPhotoCacheFromValues(photoJson = "{}", dateKey = "   "),
        )

        val entry = buildDailyPhotoCacheFromValues(photoJson = "{\"id\":\"p1\"}", dateKey = "2026-12-07")
        val typed = assertIs<DailyPhotoCache.Entry>(entry)
        assertEquals("{\"id\":\"p1\"}", typed.photoJson)
        assertEquals("2026-12-07", typed.dateKey)
    }

    @Test
    fun buildWidgetPhotoDeepLinkUri_matchesAppScheme() {
        assertEquals("imagefeed://photo/abc_123", buildWidgetPhotoDeepLinkUri("abc_123"))
    }

    @Test
    fun schedulerPeriodicWorkRequest_requiresConnectedNetworkAnd24HourInterval() {
        val request = DailyPhotoWidgetScheduler.buildPeriodicWorkRequest()
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
        assertEquals(TimeUnit.HOURS.toMillis(24), request.workSpec.intervalDuration)
    }

    @Test
    fun schedulerOneTimeWorkRequest_setsForceRefreshFlagAndExpedited() {
        val forceRequest = DailyPhotoWidgetScheduler.buildOneTimeWorkRequest(forceRefresh = true)
        assertEquals(NetworkType.CONNECTED, forceRequest.workSpec.constraints.requiredNetworkType)
        assertTrue(forceRequest.workSpec.expedited)
        assertEquals(
            true,
            forceRequest.workSpec.input.getBoolean(DailyPhotoWidgetWorker.KEY_FORCE_REFRESH, false),
        )

        val normalRequest = DailyPhotoWidgetScheduler.buildOneTimeWorkRequest(forceRefresh = false)
        assertTrue(normalRequest.workSpec.expedited)
        assertEquals(
            false,
            normalRequest.workSpec.input.getBoolean(DailyPhotoWidgetWorker.KEY_FORCE_REFRESH, true),
        )
    }

    @Test
    fun shouldShowLoadingOnStart_trueForForceRefreshOrEmptyCache() {
        val entry = DailyPhotoCache.Entry(photoJson = "{\"id\":\"p1\"}", dateKey = "2026-12-07")
        assertTrue(shouldShowLoadingOnStart(forceRefresh = true, existingCache = entry))
        assertTrue(shouldShowLoadingOnStart(forceRefresh = false, existingCache = DailyPhotoCache.Empty))
        assertFalse(shouldShowLoadingOnStart(forceRefresh = false, existingCache = entry))
    }

    @Test
    fun computeErrorFallbackUpdate_preservesExistingAndAppliesFallbackOnlyWhenEmpty() {
        val preserveExisting =
            computeErrorFallbackUpdate(
                existingPhotoJson = "{\"id\":\"existing\"}",
                fallbackPhotoJson = "{\"id\":\"fallback\"}",
                fallbackDateKey = "2026-12-06",
            )
        assertIs<ErrorFallbackUpdate.PreserveExisting>(preserveExisting)

        val applyFallback =
            computeErrorFallbackUpdate(
                existingPhotoJson = "",
                fallbackPhotoJson = "{\"id\":\"fallback\"}",
                fallbackDateKey = "2026-12-06",
            )
        val typedFallback = assertIs<ErrorFallbackUpdate.ApplyFallback>(applyFallback)
        assertEquals("{\"id\":\"fallback\"}", typedFallback.photoJson)
        assertEquals("2026-12-06", typedFallback.dateKey)

        val preserveWhenBothEmpty =
            computeErrorFallbackUpdate(
                existingPhotoJson = "   ",
                fallbackPhotoJson = "",
                fallbackDateKey = "",
            )
        assertIs<ErrorFallbackUpdate.PreserveExisting>(preserveWhenBothEmpty)
    }

    @Test
    fun toWidgetPhotoUiState_mapsDecodeResultWithoutNulls() {
        val samplePhoto = CorePreviewFixtures.samplePhotos.first()
        val loaded = toWidgetPhotoUiState(DecodePhotoResult.Success(samplePhoto))
        val typedLoaded = assertIs<WidgetPhotoUiState.Loaded>(loaded)
        assertEquals(samplePhoto.id, typedLoaded.photo.id)

        assertEquals(WidgetPhotoUiState.Empty, toWidgetPhotoUiState(DecodePhotoResult.Empty))
        assertEquals(WidgetPhotoUiState.Empty, toWidgetPhotoUiState(DecodePhotoResult.Invalid))
    }
}

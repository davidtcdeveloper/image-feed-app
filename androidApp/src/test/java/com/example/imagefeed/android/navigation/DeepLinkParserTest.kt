package com.example.imagefeed.android.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinkParserTest {
    @Test
    fun parsesValidPhotoId() {
        assertEquals(
            "abc_123-XYZ",
            DeepLinkParser.parsePhotoId(
                scheme = "imagefeed",
                host = "photo",
                pathSegments = listOf("abc_123-XYZ"),
            ),
        )
    }

    @Test
    fun parsesSchemeAndHostCaseInsensitively() {
        assertEquals(
            "a1B2",
            DeepLinkParser.parsePhotoId(
                scheme = "ImageFeed",
                host = "PHOTO",
                pathSegments = listOf("a1B2"),
            ),
        )
    }

    @Test
    fun acceptsBoundaryLengthsOneAndSixtyFour() {
        val oneChar = "a"
        val sixtyFourChars = "a".repeat(64)

        assertEquals(
            oneChar,
            DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf(oneChar)),
        )
        assertEquals(
            sixtyFourChars,
            DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf(sixtyFourChars)),
        )
    }

    @Test
    fun rejectsOversizedId() {
        val sixtyFiveChars = "a".repeat(65)
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf(sixtyFiveChars)))
    }

    @Test
    fun rejectsInvalidSchemeOrHost() {
        assertNull(DeepLinkParser.parsePhotoId("https", "photo", listOf("abc")))
        assertNull(DeepLinkParser.parsePhotoId(null, "photo", listOf("abc")))
        assertNull(DeepLinkParser.parsePhotoId("", "photo", listOf("abc")))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "user", listOf("abc")))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", null, listOf("abc")))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "", listOf("abc")))
    }

    @Test
    fun rejectsMissingBlankOrMultiSegmentPaths() {
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "photo", emptyList()))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf("")))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf("   ")))
        assertNull(DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf("abc", "def")))
    }

    @Test
    fun rejectsTraversalAndInjectionPayloads() {
        val invalidPayloads =
            listOf(
                "..",
                ".",
                "../secret",
                "a/b",
                "a\\b",
                "abc?foo=bar",
                "abc#frag",
                "abc def",
                "%2e%2e",
                "abc!",
            )
        invalidPayloads.forEach { payload ->
            assertNull(
                DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf(payload)),
                "Expected payload '$payload' to be rejected",
            )
        }
    }

    @Test
    fun encodedPathRejectsDoubleSlashesTrailingSlashesOpaqueAndPercentEncodedPayloads() {
        assertEquals(
            "abc_123",
            DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "/abc_123"),
        )
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "//abc"))
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "/abc/"))
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "/%61%62%63"))
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "/%2e%2e"))
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", "abc"))
        assertNull(DeepLinkParser.parsePhotoIdFromEncodedPath("imagefeed", "photo", null))
        assertNull(
            DeepLinkParser.parsePhotoIdFromEncodedPath(
                scheme = "imagefeed",
                host = "photo",
                encodedPath = "/abc",
                isOpaque = true,
            ),
        )
    }

    @Test
    fun deepLinkNavigationSwitchesToFeedTabAndPushesPhotoDetails() {
        val topLevelRoutes = setOf(AppRoute.Feed, AppRoute.Collections, AppRoute.Favorites, AppRoute.Search())
        val topLevelState = mutableStateOf<AppRoute>(AppRoute.Search())
        val backStacks = topLevelRoutes.associateWith { key -> NavBackStack<NavKey>(key) }
        val state =
            NavigationState(
                startRoute = AppRoute.Feed,
                topLevelRouteState = topLevelState,
                backStacks = backStacks,
            )
        val navigator = Navigator(state)

        val photoId =
            DeepLinkParser.parsePhotoId("imagefeed", "photo", listOf("widget_photo_42"))
                ?: error("Expected valid photoId")

        navigator.navigate(AppRoute.Feed)
        navigator.navigate(AppRoute.PhotoDetails(photoId))

        assertEquals(AppRoute.Feed, state.topLevelRoute)
        assertEquals(
            listOf(AppRoute.Feed, AppRoute.PhotoDetails("widget_photo_42")),
            state.backStacks[AppRoute.Feed]?.toList(),
        )
        assertEquals(listOf(AppRoute.Search()), state.backStacks[AppRoute.Search()]?.toList())
    }
}

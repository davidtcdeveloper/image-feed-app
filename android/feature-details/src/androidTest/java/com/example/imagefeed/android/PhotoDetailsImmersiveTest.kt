package com.example.imagefeed.android

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.imagefeed.android.adaptive.AdaptiveLayoutInfo
import com.example.imagefeed.android.adaptive.DevicePosture
import com.example.imagefeed.android.adaptive.LocalAdaptiveLayoutInfo
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.feature.details.R
import com.example.imagefeed.android.features.details.DetailsPreviewFixtures
import com.example.imagefeed.android.features.details.FloatingActionToolbar
import com.example.imagefeed.android.features.details.PHOTO_CANVAS_IMAGE_TAG
import com.example.imagefeed.android.features.details.PHOTO_DETAILS_DETACH_ORB_TAG
import com.example.imagefeed.android.features.details.PHOTO_DETAILS_INSPECT_ORB_TAG
import com.example.imagefeed.android.features.details.PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG
import com.example.imagefeed.android.features.details.PHOTO_TOOLBAR_BOOKMARK_TAG
import com.example.imagefeed.android.features.details.PHOTO_TOOLBAR_TAG
import com.example.imagefeed.android.features.details.PhotoCanvasPane
import com.example.imagefeed.android.features.details.PhotoDetailPlaceholder
import com.example.imagefeed.android.features.details.PhotoDetailsScreen
import com.example.imagefeed.android.features.details.PhotoInspectorPane
import com.example.imagefeed.android.features.details.PhotoZoomScaleKey
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.android.theme.ImageFeedTheme
import com.example.imagefeed.model.Exif
import com.example.imagefeed.model.Photo
import com.example.imagefeed.model.PhotoLinks
import com.example.imagefeed.model.PhotoUrls
import com.example.imagefeed.model.ProfileImage
import com.example.imagefeed.model.Tag
import com.example.imagefeed.model.User
import com.example.imagefeed.model.UserLinks
import com.example.imagefeed.model.color.PhotoColorEngine
import com.example.imagefeed.presentation.details.PhotoDetailsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import com.example.imagefeed.android.core.ui.R as CoreUiR

private const val DEFAULT_ZOOM_SCALE = 1f
private const val EXPECTED_DOUBLE_TAP_SCALE = 2.5f
private const val EXPECTED_KEYBOARD_ZOOM_IN_SCALE = 1.25f
private const val ZOOM_TOLERANCE = 0.05f
private const val TALL_CONTENT_HEIGHT_DP = 1600
private const val EXPLICIT_CANVAS_HEIGHT_DP = 500
private const val COMPACT_VIEWPORT_HEIGHT_DP = 892
private const val DESKTOP_VIEWPORT_WIDTH_DP = 900
private const val DESKTOP_VIEWPORT_HEIGHT_DP = 700
private const val CAPTION_BAR_TOP_INSET_DP = 48
private const val CAPTION_BAR_BOTTOM_INSET_DP = 24
private const val MIN_FULL_CANVAS_HEIGHT_FRACTION = 0.8f
private const val MAX_COMPACT_TOOLBAR_HEIGHT_DP = 80

@RunWith(AndroidJUnit4::class)
class PhotoDetailsImmersiveTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun hasZoomScaleNear(expected: Float): SemanticsMatcher =
        SemanticsMatcher("PhotoZoomScale ~= $expected") { node ->
            val actual = node.config.getOrElseNullable(PhotoZoomScaleKey) { null }
            actual != null && abs(actual - expected) < ZOOM_TOLERANCE
        }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun compactPhotoCanvasDoubleTapZoomsAndResets() {
        val samplePhoto = CorePreviewFixtures.samplePhoto

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { sharedScope, visibilityScope ->
                PhotoCanvasPane(
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = visibilityScope,
                    photo = samplePhoto,
                    painter = ColorPainter(Color.DarkGray),
                    isDualPane = false,
                    onUserClick = {},
                )
            }
        }

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .assertIsDisplayed()
            .assert(hasZoomScaleNear(DEFAULT_ZOOM_SCALE))

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .performTouchInput { doubleClick() }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .assert(hasZoomScaleNear(EXPECTED_DOUBLE_TAP_SCALE))

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .performTouchInput { doubleClick() }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .assert(hasZoomScaleNear(DEFAULT_ZOOM_SCALE))
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun compactPhotoCanvasYieldsVerticalScrollToParentAtDefaultScale() {
        val samplePhoto = CorePreviewFixtures.samplePhoto
        lateinit var scrollState: ScrollState

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { sharedScope, visibilityScope ->
                scrollState = rememberScrollState()
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                ) {
                    PhotoCanvasPane(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(EXPLICIT_CANVAS_HEIGHT_DP.dp),
                        sharedTransitionScope = sharedScope,
                        animatedVisibilityScope = visibilityScope,
                        photo = samplePhoto,
                        painter = ColorPainter(Color.DarkGray),
                        isDualPane = false,
                        onUserClick = {},
                    )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(TALL_CONTENT_HEIGHT_DP.dp),
                    )
                }
            }
        }

        composeTestRule.runOnIdle {
            assertEquals(0, scrollState.value)
        }

        // Swipe inside the upper/middle photo canvas (above CompactAttributionOverlay) so Image's
        // transformable(canPan = { scale > 1f }) directly yields vertical drag to parent scroll.
        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .performTouchInput {
                swipeUp(
                    startY = height * 0.6f,
                    endY = height * 0.1f,
                )
            }
        composeTestRule.waitForIdle()

        var scrollAfterDefaultSwipe = 0
        composeTestRule.runOnIdle {
            scrollAfterDefaultSwipe = scrollState.value
            assertTrue(
                "Expected parent scroll to advance at 1.0x zoom, was $scrollAfterDefaultSwipe",
                scrollAfterDefaultSwipe > 0,
            )
        }

        // Bring the photo canvas cleanly back into the viewport after the fling before testing
        // double-tap zoom and zoomed-pan blocking of parent scroll.
        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .performScrollTo()
        composeTestRule.waitForIdle()

        var scrollBeforeZoomedSwipe = 0
        composeTestRule.runOnIdle {
            scrollBeforeZoomedSwipe = scrollState.value
        }

        // Double-tap to zoom in; vertical swipe inside the zoomed canvas should pan without scrolling parent.
        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .assertIsDisplayed()
            .performTouchInput { doubleClick() }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
            .assert(hasZoomScaleNear(EXPECTED_DOUBLE_TAP_SCALE))
            .performTouchInput {
                swipeUp(
                    startY = height * 0.6f,
                    endY = height * 0.2f,
                )
            }
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            assertEquals(scrollBeforeZoomedSwipe, scrollState.value)
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun horizontalFloatingToolbarTracksFullAndRawDownloadsAndTogglesBookmarkSemantics() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Use an unresolvable URI scheme so startActivity never launches a browser over the test Activity.
        val samplePhoto =
            CorePreviewFixtures.samplePhoto.copy(
                urls =
                    CorePreviewFixtures.samplePhoto.urls.copy(
                        full = "imagefeed-test-noop://full",
                        raw = "imagefeed-test-noop://raw",
                    ),
            )
        var trackedDownloads = 0
        var downloadErrorCount = 0

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = 240, darkTheme = false) { _, _ ->
                var isFavorite by remember { mutableStateOf(false) }
                FloatingActionToolbar(
                    photo = samplePhoto,
                    isFavorite = isFavorite,
                    onTrackDownload = { trackedDownloads++ },
                    onToggleFavorite = { isFavorite = !isFavorite },
                    onShowSnackbar = { downloadErrorCount++ },
                )
            }
        }

        val fullLabel = context.getString(R.string.details_download_full)
        val rawLabel = context.getString(R.string.details_download_raw)
        val shareDesc = context.getString(R.string.content_desc_share)
        val bookmarkAddDesc = context.getString(R.string.details_bookmark_add)
        val bookmarkRemoveDesc = context.getString(CoreUiR.string.details_bookmark_remove)

        composeTestRule.onNodeWithTag(PHOTO_TOOLBAR_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithText(fullLabel).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText(rawLabel).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithContentDescription(shareDesc).assertIsDisplayed()

        composeTestRule.runOnIdle {
            assertEquals(2, trackedDownloads)
            assertEquals(2, downloadErrorCount)
        }

        composeTestRule
            .onNodeWithTag(PHOTO_TOOLBAR_BOOKMARK_TAG)
            .assertIsDisplayed()
            .assertIsOff()
        composeTestRule.onNodeWithContentDescription(bookmarkAddDesc).assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(PHOTO_TOOLBAR_BOOKMARK_TAG)
            .assertIsOn()
        composeTestRule.onNodeWithContentDescription(bookmarkRemoveDesc).assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(PHOTO_TOOLBAR_BOOKMARK_TAG)
            .assertIsOff()
    }

    @Test
    fun photoInspectorRendersCoreModelBackedSwatchPillsAndCopiesHex() {
        val samplePhoto = CorePreviewFixtures.samplePhoto
        val expectedSwatches = PhotoColorEngine.deriveTonalSwatches(samplePhoto.color)
        assertTrue(expectedSwatches.isNotEmpty())
        var lastSnackbar = ""

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { _, _ ->
                PhotoInspectorPane(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    photo = samplePhoto,
                    stats = null,
                    showPhotographerHeader = false,
                    onUserClick = {},
                    onTagClick = {},
                    onShowSnackbar = { lastSnackbar = it },
                )
            }
        }

        val firstHex = expectedSwatches.first().hex
        composeTestRule
            .onNodeWithText(firstHex)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.runOnIdle {
            assertTrue("Expected snackbar to mention $firstHex, was '$lastSnackbar'", lastSnackbar.contains(firstHex))
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun photoDetailsScreenCompactRendersFloatingOrbsFullCanvasAndPeekSheet() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val backDesc = context.getString(CoreUiR.string.content_desc_back)
        val inspectDesc = context.getString(R.string.details_action_inspect_accessibility)
        val openWebDesc = context.getString(R.string.details_action_open_web)
        val photographerName = CorePreviewFixtures.samplePhoto.user.name

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = COMPACT_VIEWPORT_HEIGHT_DP, darkTheme = false) { sharedScope, visibilityScope ->
                PhotoDetailsScreen(
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = visibilityScope,
                    state = DetailsPreviewFixtures.photoDetailsState,
                    onRetry = {},
                    onTrackDownload = {},
                    onToggleFavorite = {},
                    onBack = {},
                    onUserClick = {},
                    onTagClick = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(backDesc).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(inspectDesc).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(openWebDesc).assertIsDisplayed()

        val canvasNode = composeTestRule.onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG).assertIsDisplayed()
        val canvasBounds = canvasNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected compact full-screen canvas height >= 80% of viewport, was ${canvasBounds.height}",
            canvasBounds.height >= (COMPACT_VIEWPORT_HEIGHT_DP * MIN_FULL_CANVAS_HEIGHT_FRACTION).dp,
        )

        val toolbarNode = composeTestRule.onNodeWithTag(PHOTO_TOOLBAR_TAG).assertIsDisplayed()
        val toolbarBounds = toolbarNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected compact HorizontalFloatingToolbar height (<= $MAX_COMPACT_TOOLBAR_HEIGHT_DP.dp), " +
                "was ${toolbarBounds.height}",
            toolbarBounds.height <= MAX_COMPACT_TOOLBAR_HEIGHT_DP.dp,
        )

        val attributionNode = composeTestRule.onAllNodesWithText(photographerName).onFirst().assertIsDisplayed()
        val attributionBounds = attributionNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected peek sheet photographer attribution above floating toolbar " +
                "(bottom=${attributionBounds.bottom}, toolbarTop=${toolbarBounds.top})",
            attributionBounds.bottom <= toolbarBounds.top,
        )

        composeTestRule.onNodeWithTag(PHOTO_DETAILS_INSPECT_ORB_TAG).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG).assertIsDisplayed()

        composeTestRule.onNodeWithTag(PHOTO_DETAILS_INSPECT_ORB_TAG).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(PHOTO_HIDDEN_ATTRIBUTION_PILL_TAG).assertDoesNotExist()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun photoDetailsScreenDualPaneRendersSideBySideCanvasAndInspector() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val backDesc = context.getString(CoreUiR.string.content_desc_back)
        val openWebDesc = context.getString(R.string.details_action_open_web)

        composeTestRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(900.dp, 700.dp))) {
                PreviewScaffold(widthDp = 900, heightDp = 700, darkTheme = false) { sharedScope, visibilityScope ->
                    PhotoDetailsScreen(
                        sharedTransitionScope = sharedScope,
                        animatedVisibilityScope = visibilityScope,
                        state = DetailsPreviewFixtures.photoDetailsState,
                        onRetry = {},
                        onTrackDownload = {},
                        onToggleFavorite = {},
                        onBack = {},
                        onUserClick = {},
                        onTagClick = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithContentDescription(backDesc).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(openWebDesc).assertIsDisplayed()
        composeTestRule.onNodeWithTag(PHOTO_DETAILS_INSPECT_ORB_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithTag(PHOTO_TOOLBAR_TAG).assertIsDisplayed()
        composeTestRule.onAllNodesWithText(CorePreviewFixtures.samplePhoto.user.name).onFirst().assertIsDisplayed()
        composeTestRule.onNodeWithText("f/2.8").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("160").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun photoDetailPlaceholderRendersPrompt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prompt = context.getString(R.string.details_placeholder_prompt)

        composeTestRule.setContent {
            ImageFeedTheme {
                PhotoDetailPlaceholder()
            }
        }

        composeTestRule.onNodeWithText(prompt).assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    @Test
    fun photoInspectorPaneRendersExifGridAndFlexBoxTags() {
        var clickedTag = ""
        val samplePhoto =
            Photo(
                id = "test_photo",
                createdAt = "2026-11-23T00:00:00Z",
                width = 4000,
                height = 3000,
                color = "#224466",
                blurHash = null,
                description = "Alpine ridge",
                altDescription = "Alpine ridge",
                urls = PhotoUrls(raw = "", full = "", regular = "", small = "", thumb = ""),
                user =
                    User(
                        id = "u1",
                        username = "tester",
                        name = "Test Photographer",
                        profileImage = ProfileImage(small = "", medium = "", large = ""),
                        links = UserLinks(selfLink = "", html = "", photos = ""),
                    ),
                links =
                    PhotoLinks(
                        selfLink = "",
                        html = "",
                        download = "",
                        downloadLocation = "",
                    ),
                exif =
                    Exif(
                        make = "Fujifilm",
                        model = "X-T5",
                        exposureTime = "1/500",
                        aperture = "2.8",
                        focalLength = "35",
                        iso = 160,
                    ),
                tags = listOf(Tag("mountains"), Tag("alpine")),
            )

        composeTestRule.setContent {
            ImageFeedTheme {
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides
                        AdaptiveLayoutInfo(
                            windowSizeClass = WindowSizeClass.calculateFromSize(DpSize(412.dp, 915.dp)),
                            posture = DevicePosture.Normal,
                            screenWidthDp = 412,
                            screenHeightDp = 915,
                        ),
                ) {
                    PhotoInspectorPane(
                        photo = samplePhoto,
                        stats = null,
                        onUserClick = {},
                        onTagClick = { clickedTag = it },
                        onShowSnackbar = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("f/2.8").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/500s").assertIsDisplayed()
        composeTestRule.onNodeWithText("35mm").assertIsDisplayed()
        composeTestRule.onNodeWithText("160").assertIsDisplayed()
        composeTestRule.onNodeWithText("MOUNTAINS").performClick()
        composeTestRule.runOnIdle {
            assertEquals("mountains", clickedTag)
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
    @Test
    fun detachOrbHiddenInSingleWindowAndDetachedWindowVisibleInMultiWindow() {
        var isInMultiWindowMode by mutableStateOf(false)
        var isInDetachedWindow by mutableStateOf(false)
        var detachedPhotoId: String? = null

        composeTestRule.setContent {
            PreviewScaffold(widthDp = 412, heightDp = 892, darkTheme = false) { sharedScope, visibilityScope ->
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides
                        AdaptiveLayoutInfo(
                            windowSizeClass = WindowSizeClass.calculateFromSize(DpSize(412.dp, 892.dp)),
                            posture = DevicePosture.Normal,
                            screenWidthDp = 412,
                            screenHeightDp = 892,
                            isInMultiWindowMode = isInMultiWindowMode,
                        ),
                ) {
                    PhotoDetailsScreen(
                        sharedTransitionScope = sharedScope,
                        animatedVisibilityScope = visibilityScope,
                        state = DetailsPreviewFixtures.photoDetailsState,
                        onRetry = {},
                        onTrackDownload = {},
                        onToggleFavorite = {},
                        onBack = {},
                        onUserClick = {},
                        onTagClick = {},
                        isInDetachedWindow = isInDetachedWindow,
                        onDetach = { photo -> detachedPhotoId = photo.id },
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag(PHOTO_DETAILS_DETACH_ORB_TAG).assertDoesNotExist()

        composeTestRule.runOnIdle { isInMultiWindowMode = true }
        composeTestRule.onNodeWithTag(PHOTO_DETAILS_DETACH_ORB_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithTag(PHOTO_DETAILS_DETACH_ORB_TAG).performClick()
        composeTestRule.runOnIdle {
            assertEquals(
                (DetailsPreviewFixtures.photoDetailsState.content as PhotoDetailsContent.Ready).photo.id,
                detachedPhotoId,
            )
        }

        composeTestRule.runOnIdle { isInDetachedWindow = true }
        composeTestRule.onNodeWithTag(PHOTO_DETAILS_DETACH_ORB_TAG).assertDoesNotExist()
    }

    @OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTestApi::class)
    @Test
    fun floatingTopOrbsAndToolbarClearCaptionBarSystemBarsInsets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val backDesc = context.getString(CoreUiR.string.content_desc_back)
        val openWebDesc = context.getString(R.string.details_action_open_web)
        val topInset = CAPTION_BAR_TOP_INSET_DP.dp
        val bottomInset = CAPTION_BAR_BOTTOM_INSET_DP.dp

        composeTestRule.setContent {
            val density = LocalDensity.current
            val captionBarInsets =
                remember(density) {
                    val topPx = with(density) { topInset.roundToPx() }
                    val bottomPx = with(density) { bottomInset.roundToPx() }
                    WindowInsetsCompat
                        .Builder()
                        .setInsets(
                            WindowInsetsCompat.Type.captionBar(),
                            Insets.of(0, topPx, 0, bottomPx),
                        ).build()
                }
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(captionBarInsets)) {
                PreviewScaffold(
                    widthDp = DESKTOP_VIEWPORT_WIDTH_DP,
                    heightDp = DESKTOP_VIEWPORT_HEIGHT_DP,
                    darkTheme = false,
                ) { sharedScope, visibilityScope ->
                    PhotoDetailsScreen(
                        sharedTransitionScope = sharedScope,
                        animatedVisibilityScope = visibilityScope,
                        state = DetailsPreviewFixtures.photoDetailsState,
                        onRetry = {},
                        onTrackDownload = {},
                        onToggleFavorite = {},
                        onBack = {},
                        onUserClick = {},
                        onTagClick = {},
                    )
                }
            }
        }

        val backBounds =
            composeTestRule
                .onNodeWithContentDescription(backDesc)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        val openWebBounds =
            composeTestRule
                .onNodeWithContentDescription(openWebDesc)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        val toolbarBounds =
            composeTestRule
                .onNodeWithTag(PHOTO_TOOLBAR_TAG)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        val rootBounds = composeTestRule.onAllNodes(isRoot()).onFirst().getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Back orb top (${backBounds.top}) to clear $topInset captionBar inset",
            backBounds.top >= topInset,
        )
        assertTrue(
            "Expected Open-in-Web orb top (${openWebBounds.top}) to clear $topInset captionBar inset",
            openWebBounds.top >= topInset,
        )
        assertTrue(
            "Expected toolbar bottom (${toolbarBounds.bottom}) to clear $bottomInset bottom captionBar inset " +
                "from root bottom (${rootBounds.bottom})",
            rootBounds.bottom - toolbarBounds.bottom >= bottomInset,
        )
    }

    @OptIn(ExperimentalSharedTransitionApi::class, ExperimentalTestApi::class)
    @Test
    fun photoCanvasKeyboardZoomShortcutsUpdateScaleAndReset() {
        val samplePhoto = CorePreviewFixtures.samplePhoto

        composeTestRule.setContent {
            PreviewScaffold(
                widthDp = DESKTOP_VIEWPORT_WIDTH_DP,
                heightDp = DESKTOP_VIEWPORT_HEIGHT_DP,
                darkTheme = false,
            ) { sharedScope, visibilityScope ->
                PhotoCanvasPane(
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = visibilityScope,
                    photo = samplePhoto,
                    painter = ColorPainter(Color.DarkGray),
                    isDualPane = true,
                    onUserClick = {},
                )
            }
        }

        val canvasNode = composeTestRule.onNodeWithTag(PHOTO_CANVAS_IMAGE_TAG)
        canvasNode
            .assertIsDisplayed()
            .assert(hasZoomScaleNear(DEFAULT_ZOOM_SCALE))
            .requestFocus()

        canvasNode.performKeyInput {
            keyDown(Key.Plus)
            keyUp(Key.Plus)
        }
        composeTestRule.waitForIdle()
        canvasNode.assert(hasZoomScaleNear(EXPECTED_KEYBOARD_ZOOM_IN_SCALE))

        canvasNode.performKeyInput {
            keyDown(Key.Minus)
            keyUp(Key.Minus)
        }
        composeTestRule.waitForIdle()
        canvasNode.assert(hasZoomScaleNear(DEFAULT_ZOOM_SCALE))

        canvasNode.performKeyInput {
            keyDown(Key.Plus)
            keyUp(Key.Plus)
        }
        composeTestRule.waitForIdle()
        canvasNode.assert(hasZoomScaleNear(EXPECTED_KEYBOARD_ZOOM_IN_SCALE))

        canvasNode.performKeyInput {
            keyDown(Key.Zero)
            keyUp(Key.Zero)
        }
        composeTestRule.waitForIdle()
        canvasNode.assert(hasZoomScaleNear(DEFAULT_ZOOM_SCALE))
    }
}

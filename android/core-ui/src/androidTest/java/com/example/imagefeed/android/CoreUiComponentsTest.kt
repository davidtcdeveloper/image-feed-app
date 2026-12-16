package com.example.imagefeed.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.imagefeed.android.components.PillTabBadge
import com.example.imagefeed.android.components.PillTabItem
import com.example.imagefeed.android.components.PillTabRow
import com.example.imagefeed.android.components.formatStatValue
import com.example.imagefeed.android.theme.ConnectedToggleGroup
import com.example.imagefeed.android.theme.ExpressiveLoadingIndicator
import com.example.imagefeed.android.theme.ImageFeedTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoreUiComponentsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun connectedToggleGroupUpdatesSelection() {
        var latestOrderBy = "relevant"
        var latestOrientation: String? = null
        composeTestRule.setContent {
            ImageFeedTheme {
                var selectedOrderBy by remember { mutableStateOf("relevant") }
                var selectedOrientation by remember { mutableStateOf<String?>(null) }
                Column {
                    ConnectedToggleGroup(
                        options = listOf("relevant" to "Relevant", "latest" to "Latest"),
                        selected = selectedOrderBy,
                        onSelect = {
                            selectedOrderBy = it
                            latestOrderBy = it
                        },
                    )
                    ConnectedToggleGroup(
                        options =
                            listOf(
                                null to "All",
                                "landscape" to "Landscape",
                                "portrait" to "Portrait",
                            ),
                        selected = selectedOrientation,
                        onSelect = {
                            selectedOrientation = it
                            latestOrientation = it
                        },
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Latest").performClick()
        composeTestRule.onNodeWithText("Landscape").performClick()
        composeTestRule.runOnIdle {
            assertEquals("latest", latestOrderBy)
            assertEquals("landscape", latestOrientation)
        }
        composeTestRule.onNodeWithText("Latest").assertIsOn()
        composeTestRule.onNodeWithText("Landscape").assertIsOn()
    }

    @Test
    fun expressiveLoadingIndicatorRenders() {
        composeTestRule.setContent {
            ImageFeedTheme {
                ExpressiveLoadingIndicator(modifier = Modifier.testTag("expressive_loader"))
            }
        }
        composeTestRule.onNodeWithTag("expressive_loader").assertIsDisplayed()
    }

    @Test
    fun pillTabRowRendersFormattedBadgesSemanticsAndInteractiveTargetHeight() {
        var latestSelected = "photos"
        var clickCount = 0
        composeTestRule.setContent {
            ImageFeedTheme {
                var selectedTab by remember { mutableStateOf("photos") }
                PillTabRow(
                    tabs =
                        listOf(
                            PillTabItem(
                                id = "photos",
                                label = "Photos",
                                badge = PillTabBadge.Count(4820),
                            ),
                            PillTabItem(
                                id = "collections",
                                label = "Collections",
                                badge = PillTabBadge.Count(-5),
                            ),
                            PillTabItem(
                                id = "users",
                                label = "Users",
                                badge = PillTabBadge.Count(312, contentDescription = "312 items"),
                            ),
                        ),
                    selectedTab = selectedTab,
                    onTabSelect = {
                        selectedTab = it
                        latestSelected = it
                        clickCount++
                    },
                    modifier = Modifier.testTag("pill_tab_row"),
                )
            }
        }

        composeTestRule
            .onNodeWithTag("pill_tab_row")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))

        val photosNode =
            composeTestRule
                .onNodeWithText("Photos")
                .assertIsDisplayed()
                .assertIsSelected()
                .fetchSemanticsNode()
        val touchHeightDp = with(composeTestRule.density) { photosNode.touchBoundsInRoot.height.toDp() }
        assertTrue("Expected interactive touch height >= 48.dp, got $touchHeightDp", touchHeightDp >= 48.dp)
        composeTestRule.onNodeWithText(formatStatValue(4820)).assertIsDisplayed()
        composeTestRule.onNodeWithText(formatStatValue(0)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Collections").assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText("Users").assertIsDisplayed().assertIsNotSelected()
        // Badge-scoped clearAndSetSemantics preserves label text matching while exposing plural badge semantics.
        composeTestRule.onNodeWithContentDescription("312 items").assertIsDisplayed()
        composeTestRule.onNodeWithText("312").assertDoesNotExist()

        // Re-clicking an already selected tab invokes callback and preserves selection.
        composeTestRule.onNodeWithText("Photos").performClick()
        composeTestRule.runOnIdle {
            assertEquals("photos", latestSelected)
            assertEquals(1, clickCount)
        }
        composeTestRule.onNodeWithText("Photos").assertIsSelected()

        composeTestRule.onNodeWithText("Collections").performClick()
        composeTestRule.runOnIdle {
            assertEquals("collections", latestSelected)
            assertEquals(2, clickCount)
        }
        composeTestRule.onNodeWithText("Collections").assertIsSelected()
        composeTestRule.onNodeWithText("Photos").assertIsNotSelected()
    }

    @Test
    fun pillTabRowHandlesEmptyTabsAndUnmatchedSelectionWithoutCrashing() {
        composeTestRule.setContent {
            ImageFeedTheme {
                Column {
                    PillTabRow(
                        tabs = emptyList(),
                        selectedTab = "photos",
                        onTabSelect = {},
                        modifier = Modifier.testTag("empty_pill_tabs"),
                    )
                    PillTabRow(
                        tabs =
                            listOf(
                                PillTabItem(id = "photos", label = "Photos"),
                                PillTabItem(id = "collections", label = "Collections"),
                            ),
                        selectedTab = "missing_tab",
                        onTabSelect = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("empty_pill_tabs").assertExists()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText("Collections").assertIsDisplayed().assertIsNotSelected()
    }

    @Test
    fun pillTabRowInitialSelectionIndexOneVisiblePreservesLeadingTab() {
        composeTestRule.setContent {
            ImageFeedTheme {
                Box(modifier = Modifier.width(260.dp)) {
                    PillTabRow(
                        tabs =
                            listOf(
                                PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                                PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                                PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                                PillTabItem(id = "insights", label = "Insights"),
                            ),
                        selectedTab = "likes",
                        onTabSelect = {},
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText("Likes").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun pillTabRowInitialSelectionOffscreenScrollsIntoView() {
        composeTestRule.setContent {
            ImageFeedTheme {
                Box(modifier = Modifier.width(240.dp)) {
                    PillTabRow(
                        tabs =
                            listOf(
                                PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                                PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                                PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                                PillTabItem(id = "insights", label = "Insights"),
                            ),
                        selectedTab = "insights",
                        onTabSelect = {},
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Insights").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun pillTabRowCentersClippedTrailingTabAndScrollsBackToLeadingTab() {
        var selectTab: ((String) -> Unit)? = null
        composeTestRule.setContent {
            ImageFeedTheme {
                var selectedTab by remember { mutableStateOf("photos") }
                selectTab = { selectedTab = it }
                Box(modifier = Modifier.width(260.dp)) {
                    PillTabRow(
                        tabs =
                            listOf(
                                PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                                PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                                PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                                PillTabItem(id = "insights", label = "Insights"),
                            ),
                        selectedTab = selectedTab,
                        onTabSelect = { selectedTab = it },
                        modifier = Modifier.testTag("narrow_pill_tabs"),
                    )
                }
            }
        }

        val tabRoleMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeTestRule
            .onNodeWithText("Photos")
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
            .assertIsSelected()
        composeTestRule
            .onNodeWithText("Likes")
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
            .assertIsNotSelected()

        // Selecting an already fully visible tab should not push the leading tab off-screen.
        composeTestRule.onNodeWithText("Likes").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Likes").assertIsSelected()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed().assertIsNotSelected()

        // Selecting partially-clipped trailing tab centers/reveals it while keeping preceding neighbor reachable.
        composeTestRule.runOnIdle {
            selectTab?.invoke("collections")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Collections").assertIsDisplayed().assertIsSelected()
        val rowBounds = composeTestRule.onNodeWithTag("narrow_pill_tabs").getBoundsInRoot()
        val likesBounds = composeTestRule.onNodeWithText("Likes").getBoundsInRoot()
        assertTrue(
            "Expected preceding Likes tab (${likesBounds.right}) to remain visible past row start (${rowBounds.left})",
            likesBounds.right > rowBounds.left,
        )

        // Programmatically selecting an off-screen trailing tab reveals it, then selecting Photos scrolls back.
        composeTestRule.runOnIdle {
            selectTab?.invoke("insights")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Insights").assertIsDisplayed().assertIsSelected()

        composeTestRule.runOnIdle {
            selectTab?.invoke("photos")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun pillTabRowCompactWidthLargeFontScaleDoesNotTruncateCollections() {
        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f),
            ) {
                ImageFeedTheme {
                    Box(modifier = Modifier.width(320.dp)) {
                        PillTabRow(
                            tabs =
                                listOf(
                                    PillTabItem(id = "photos", label = "Photos"),
                                    PillTabItem(id = "collections", label = "Collections"),
                                    PillTabItem(id = "users", label = "Users"),
                                ),
                            selectedTab = "collections",
                            onTabSelect = {},
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val textLayoutResults = mutableListOf<TextLayoutResult>()
        val populated =
            composeTestRule
                .onNodeWithText("Collections")
                .assertIsDisplayed()
                .assertIsSelected()
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(textLayoutResults) == true
        assertTrue("Expected TextLayoutResult for Collections label", populated && textLayoutResults.isNotEmpty())
        val layoutResult = textLayoutResults.first()
        assertEquals(1, layoutResult.lineCount)
        assertFalse(
            "Expected Collections not to ellipsize at 1.5x font scale",
            layoutResult.isLineEllipsized(0),
        )
        assertEquals(
            "Expected all characters of Collections to remain visible at 1.5x font scale",
            "Collections".length,
            layoutResult.getLineEnd(0, visibleEnd = true),
        )
    }

    @Test
    fun pillTabRowSupportsRtlLayoutAndScrolling() {
        var selectTab: ((String) -> Unit)? = null
        composeTestRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ImageFeedTheme {
                    var selectedTab by remember { mutableStateOf("photos") }
                    selectTab = { selectedTab = it }
                    Box(modifier = Modifier.width(240.dp)) {
                        PillTabRow(
                            tabs =
                                listOf(
                                    PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(312)),
                                    PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                                    PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                                    PillTabItem(id = "insights", label = "Insights"),
                                ),
                            selectedTab = selectedTab,
                            onTabSelect = { selectedTab = it },
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        val photosBounds = composeTestRule.onNodeWithText("Photos").assertIsDisplayed().getUnclippedBoundsInRoot()
        val likesBounds = composeTestRule.onNodeWithText("Likes").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Expected RTL leading Photos tab (${photosBounds.left}) to render to the right of Likes (${likesBounds.left})",
            photosBounds.left > likesBounds.left,
        )

        composeTestRule.runOnIdle {
            selectTab?.invoke("insights")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Insights").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun pillTabRowBadgeUpdateDoesNotResetHorizontalScrollPosition() {
        var incrementBadge: (() -> Unit)? = null
        composeTestRule.setContent {
            ImageFeedTheme {
                var photosCount by remember { mutableIntStateOf(312) }
                incrementBadge = { photosCount += 1 }
                Box(modifier = Modifier.width(240.dp)) {
                    PillTabRow(
                        tabs =
                            listOf(
                                PillTabItem(id = "photos", label = "Photos", badge = PillTabBadge.Count(photosCount)),
                                PillTabItem(id = "likes", label = "Likes", badge = PillTabBadge.Count(4820)),
                                PillTabItem(id = "collections", label = "Collections", badge = PillTabBadge.Count(18)),
                                PillTabItem(id = "insights", label = "Insights"),
                            ),
                        selectedTab = "photos",
                        onTabSelect = {},
                        modifier = Modifier.testTag("scrollable_pill_tabs"),
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("scrollable_pill_tabs").performTouchInput {
            swipeLeft()
            swipeLeft()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Insights").assertIsDisplayed()

        // Updating a badge count while selectedTab is unchanged must not snap scroll back to index 0.
        composeTestRule.runOnIdle {
            incrementBadge?.invoke()
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Insights").assertIsDisplayed()
    }

    private enum class DuplicateToStringTab {
        FIRST,
        SECOND,
        ;

        override fun toString(): String = "same_string"
    }

    @Test
    fun pillTabItemUsesEnumNameAsDefaultKeyWhenToStringIsOverridden() {
        composeTestRule.setContent {
            ImageFeedTheme {
                PillTabRow(
                    tabs =
                        listOf(
                            PillTabItem(id = DuplicateToStringTab.FIRST, label = "First"),
                            PillTabItem(id = DuplicateToStringTab.SECOND, label = "Second"),
                        ),
                    selectedTab = DuplicateToStringTab.FIRST,
                    onTabSelect = {},
                )
            }
        }

        composeTestRule.onNodeWithText("First").assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithText("Second").assertIsDisplayed().assertIsNotSelected()
    }
}

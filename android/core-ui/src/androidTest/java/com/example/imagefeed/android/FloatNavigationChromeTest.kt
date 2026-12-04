package com.example.imagefeed.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.imagefeed.android.core.ui.R
import com.example.imagefeed.android.designsystem.ApertureRandomizeButton
import com.example.imagefeed.android.designsystem.ExpressiveNavigationRail
import com.example.imagefeed.android.designsystem.FloatingBottomNavigationBar
import com.example.imagefeed.android.designsystem.NavigationDestinationItem
import com.example.imagefeed.android.theme.ExpressiveShapeTokens
import com.example.imagefeed.android.theme.ImageFeedTheme
import com.example.imagefeed.android.theme.MorphPolygonShape
import com.example.imagefeed.android.theme.PolygonShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val OUTLINE_SIZE_PX = 120f
private const val RECT_WIDTH_PX = 200f
private const val RECT_HEIGHT_PX = 100f
private const val ROTATION_DEGREES = 45f
private const val BOUNDS_TOLERANCE_PX = 2f
private const val HALF_PROGRESS = 0.5f

private enum class TestTab(
    val icon: ImageVector,
    val label: String,
) {
    PHOTOS(Icons.Default.Home, "Photos"),
    COLLECTIONS(Icons.AutoMirrored.Filled.List, "Collections"),
    FAVORITES(Icons.Default.Bookmark, "Favorites"),
    SEARCH(Icons.Default.Search, "Search"),
}

private val TEST_DESTINATIONS =
    TestTab.entries.map { tab ->
        NavigationDestinationItem(
            key = tab,
            icon = tab.icon,
            label = tab.label,
        )
    }

@RunWith(AndroidJUnit4::class)
class FloatNavigationChromeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun floatingBottomNavigationBarRendersAndDispatchesSelectionAndReselection() {
        val clicks = mutableListOf<Pair<TestTab, Boolean>>()

        composeTestRule.setContent {
            ImageFeedTheme {
                var selectedTab by remember { mutableStateOf(TestTab.PHOTOS) }
                FloatingBottomNavigationBar(
                    destinations = TEST_DESTINATIONS,
                    selectedKey = selectedTab,
                    onDestinationClick = { tab, isReselected ->
                        clicks += tab to isReselected
                        selectedTab = tab
                    },
                )
            }
        }

        composeTestRule.onNodeWithText("Photos").assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithText("Collections").assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText("Favorites").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search").assertIsDisplayed()

        composeTestRule.onNodeWithText("Photos").performClick()
        composeTestRule.onNodeWithText("Collections").performClick()

        composeTestRule.runOnIdle {
            assertEquals(
                listOf(TestTab.PHOTOS to true, TestTab.COLLECTIONS to false),
                clicks,
            )
        }
        composeTestRule.onNodeWithText("Collections").assertIsSelected()
    }

    @Test
    fun expressiveNavigationRailTogglesExpansionAndTriggersRandomize() {
        var randomClicks = 0
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        composeTestRule.setContent {
            ImageFeedTheme {
                ExpressiveNavigationRail(
                    destinations = TEST_DESTINATIONS,
                    selectedKey = TestTab.PHOTOS,
                    isRandomLoading = false,
                    onRandomClick = { randomClicks++ },
                    onDestinationClick = { _, _ -> },
                )
            }
        }

        val expandDesc = context.getString(R.string.nav_rail_expand_accessibility)
        val collapseDesc = context.getString(R.string.nav_rail_collapse_accessibility)
        val randomizeDesc = context.getString(R.string.feed_randomize_accessibility)

        composeTestRule.onNodeWithContentDescription(expandDesc).performClick()
        composeTestRule.onNodeWithContentDescription(collapseDesc).assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription(randomizeDesc).performClick()
        composeTestRule.runOnIdle {
            assertEquals(1, randomClicks)
        }
    }

    @Test
    fun apertureRandomizeButtonRendersInLoadingState() {
        var clicked = false
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val randomizeDesc = context.getString(R.string.feed_randomize_accessibility)

        composeTestRule.setContent {
            ImageFeedTheme {
                Box(modifier = Modifier.size(160.dp)) {
                    ApertureRandomizeButton(
                        isLoading = true,
                        onClick = { clicked = true },
                        modifier = Modifier.testTag("aperture_button"),
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("aperture_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithContentDescription(randomizeDesc).assertIsDisplayed()
        composeTestRule.runOnIdle {
            assertTrue(clicked)
        }
    }

    @Test
    fun polygonAndMorphShapesCreateValidOutlinesAndHandleZeroSize() {
        val density = Density(density = 2f)
        val polygonShape = PolygonShape(ExpressiveShapeTokens.SoftScallopPolygon)
        val morphShape =
            MorphPolygonShape(
                morph =
                    Morph(
                        start = ExpressiveShapeTokens.ApertureRestPolygon,
                        end = ExpressiveShapeTokens.ApertureActivePolygon,
                    ),
                percentage = HALF_PROGRESS,
            )

        val zeroOutline = polygonShape.createOutline(Size.Zero, LayoutDirection.Ltr, density)
        assertEquals(Outline.Rectangle(Rect.Zero), zeroOutline)

        val validSize = Size(OUTLINE_SIZE_PX, OUTLINE_SIZE_PX)
        val polyOutline = polygonShape.createOutline(validSize, LayoutDirection.Ltr, density)
        val morphOutline = morphShape.createOutline(validSize, LayoutDirection.Ltr, density)

        assertTrue(polyOutline is Outline.Generic)
        assertTrue(morphOutline is Outline.Generic)
        assertFalse((polyOutline as Outline.Generic).path.isEmpty)
        assertFalse((morphOutline as Outline.Generic).path.isEmpty)

        val rectSize = Size(RECT_WIDTH_PX, RECT_HEIGHT_PX)
        val rotatedPoly =
            PolygonShape(
                ExpressiveShapeTokens.SquirclePolygon,
                rotationDegrees = ROTATION_DEGREES,
            ).createOutline(rectSize, LayoutDirection.Ltr, density) as Outline.Generic
        val rotatedBounds = rotatedPoly.path.getBounds()
        assertTrue(rotatedBounds.left >= -BOUNDS_TOLERANCE_PX)
        assertTrue(rotatedBounds.top >= -BOUNDS_TOLERANCE_PX)
        assertTrue(rotatedBounds.right <= RECT_WIDTH_PX + BOUNDS_TOLERANCE_PX)
        assertTrue(rotatedBounds.bottom <= RECT_HEIGHT_PX + BOUNDS_TOLERANCE_PX)
    }
}

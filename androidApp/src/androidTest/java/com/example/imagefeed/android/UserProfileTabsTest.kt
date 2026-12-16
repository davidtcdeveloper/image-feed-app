package com.example.imagefeed.android

import android.icu.text.NumberFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.imagefeed.android.components.formatStatValue
import com.example.imagefeed.android.designsystem.PreviewScaffold
import com.example.imagefeed.android.features.profile.ProfileTabSelector
import com.example.imagefeed.android.preview.CorePreviewFixtures
import com.example.imagefeed.presentation.profile.ProfileTab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

private const val PROFILE_COMPACT_WIDTH_DP = 412
private const val PROFILE_COMPACT_HEIGHT_DP = 892
private const val PROFILE_TABS_TAG = "profile_tab_selector"

@RunWith(AndroidJUnit4::class)
class UserProfileTabsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun profileTabSelectorRendersAllTabsFormattedBadgesAndTalkBackDescriptions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photosLabel = context.getString(R.string.profile_tab_photos)
        val likesLabel = context.getString(R.string.profile_tab_likes)
        val collectionsLabel = context.getString(R.string.profile_tab_collections)
        val insightsLabel = context.getString(R.string.profile_tab_insights)
        val tabRoleMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val user = CorePreviewFixtures.sampleUser1
        val photosCount = requireNotNull(user.totalPhotos)
        val likesCount = requireNotNull(user.totalLikes)
        val collectionsCount = requireNotNull(user.totalCollections)
        val locale =
            context.resources.configuration.locales
                .get(0) ?: Locale.getDefault()
        val numberFormat = NumberFormat.getIntegerInstance(locale)
        val expectedPhotosDesc =
            context.resources.getQuantityString(
                R.plurals.profile_tab_count_accessibility,
                photosCount,
                numberFormat.format(photosCount),
            )
        val expectedLikesDesc =
            context.resources.getQuantityString(
                R.plurals.profile_tab_count_accessibility,
                likesCount,
                numberFormat.format(likesCount),
            )
        val expectedCollectionsDesc =
            context.resources.getQuantityString(
                R.plurals.profile_tab_count_accessibility,
                collectionsCount,
                numberFormat.format(collectionsCount),
            )
        var latestTab = ProfileTab.PORTFOLIO

        composeTestRule.setContent {
            var activeTab by remember { mutableStateOf(ProfileTab.PORTFOLIO) }
            PreviewScaffold(
                widthDp = PROFILE_COMPACT_WIDTH_DP,
                heightDp = PROFILE_COMPACT_HEIGHT_DP,
                darkTheme = true,
            ) { _, _ ->
                ProfileTabSelector(
                    activeTab = activeTab,
                    user = user,
                    onTabSelect = {
                        activeTab = it
                        latestTab = it
                    },
                    modifier = Modifier.testTag(PROFILE_TABS_TAG),
                )
            }
        }

        composeTestRule
            .onNodeWithText(photosLabel)
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
            .assertIsSelected()
        composeTestRule.onNodeWithContentDescription(expectedPhotosDesc).assertIsDisplayed()
        composeTestRule.onNodeWithText(formatStatValue(photosCount, locale)).assertDoesNotExist()

        composeTestRule
            .onNodeWithText(likesLabel)
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
            .assertIsNotSelected()
        composeTestRule.onNodeWithContentDescription(expectedLikesDesc).assertIsDisplayed()
        composeTestRule.onNodeWithText(formatStatValue(likesCount, locale)).assertDoesNotExist()

        composeTestRule.onNodeWithText(likesLabel).performClick()
        composeTestRule.runOnIdle {
            assertEquals(ProfileTab.LIKES, latestTab)
        }
        composeTestRule.onNodeWithText(likesLabel).assertIsSelected()
        composeTestRule.onNodeWithText(photosLabel).assertIsDisplayed().assertIsNotSelected()

        composeTestRule.onNodeWithTag(PROFILE_TABS_TAG).performTouchInput {
            swipeLeft()
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(collectionsLabel)
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
        composeTestRule.onNodeWithContentDescription(expectedCollectionsDesc).assertIsDisplayed()
        composeTestRule.onNodeWithText(formatStatValue(collectionsCount, locale)).assertDoesNotExist()

        composeTestRule
            .onNodeWithText(insightsLabel)
            .assertIsDisplayed()
            .assert(tabRoleMatcher)
            .performClick()
        composeTestRule.runOnIdle {
            assertEquals(ProfileTab.INSIGHTS, latestTab)
        }
        composeTestRule.onNodeWithText(insightsLabel).assertIsSelected()
    }

    @Test
    fun profileTabSelectorOmitsBadgesWhenUserCountsAreNull() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photosLabel = context.getString(R.string.profile_tab_photos)
        val likesLabel = context.getString(R.string.profile_tab_likes)
        val collectionsLabel = context.getString(R.string.profile_tab_collections)
        val insightsLabel = context.getString(R.string.profile_tab_insights)
        val locale =
            context.resources.configuration.locales
                .get(0) ?: Locale.getDefault()
        val zeroText = formatStatValue(0, locale)
        val userWithNullCounts =
            CorePreviewFixtures.sampleUser1.copy(
                totalPhotos = null,
                totalLikes = null,
                totalCollections = null,
            )

        composeTestRule.setContent {
            PreviewScaffold(
                widthDp = PROFILE_COMPACT_WIDTH_DP,
                heightDp = PROFILE_COMPACT_HEIGHT_DP,
                darkTheme = false,
            ) { _, _ ->
                ProfileTabSelector(
                    activeTab = ProfileTab.PORTFOLIO,
                    user = userWithNullCounts,
                    onTabSelect = {},
                    modifier = Modifier.testTag(PROFILE_TABS_TAG),
                )
            }
        }

        composeTestRule.onNodeWithText(photosLabel).assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithText(likesLabel).assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText(collectionsLabel).assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText(insightsLabel).assertIsDisplayed().assertIsNotSelected()
        composeTestRule.onNodeWithText(zeroText).assertDoesNotExist()
    }
}

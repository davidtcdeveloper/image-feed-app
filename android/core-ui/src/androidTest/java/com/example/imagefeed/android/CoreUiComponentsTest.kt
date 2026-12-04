package com.example.imagefeed.android

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.imagefeed.android.theme.ConnectedToggleGroup
import com.example.imagefeed.android.theme.ExpressiveLoadingIndicator
import com.example.imagefeed.android.theme.ImageFeedTheme
import org.junit.Assert.assertEquals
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
}

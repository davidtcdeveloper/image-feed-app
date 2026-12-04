package com.example.imagefeed.android

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.imagefeed.android.theme.ImageFeedTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeUiModernizationTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun textFieldStateSearchBarInputAndSubmit() {
        var submittedQuery = ""
        composeTestRule.setContent {
            ImageFeedTheme {
                val searchBarState = rememberSearchBarState()
                val textFieldState = rememberTextFieldState()
                SearchBar(
                    state = searchBarState,
                    inputField = {
                        SearchBarDefaults.InputField(
                            textFieldState = textFieldState,
                            searchBarState = searchBarState,
                            onSearch = { submittedQuery = it },
                            modifier = Modifier.testTag("search_input"),
                            placeholder = { Text("Search photos") },
                        )
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag("search_input").performTextInput("mountains")
        composeTestRule.onNodeWithTag("search_input").performImeAction()
        composeTestRule.runOnIdle {
            assertEquals("mountains", submittedQuery)
        }
    }
}

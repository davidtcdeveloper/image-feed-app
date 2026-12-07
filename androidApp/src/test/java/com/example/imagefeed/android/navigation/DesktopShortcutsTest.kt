package com.example.imagefeed.android.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopShortcutsTest {
    private fun createTestNavigator(
        startRoute: AppRoute = AppRoute.Feed,
        topLevelRoutes: Set<AppRoute> =
            setOf(AppRoute.Feed, AppRoute.Collections, AppRoute.Favorites, AppRoute.Search()),
    ): Pair<Navigator, NavigationState> {
        val topLevelState = mutableStateOf(startRoute)
        val backStacks =
            topLevelRoutes.associateWith { key ->
                NavBackStack<NavKey>(key)
            }
        val state =
            NavigationState(
                startRoute = startRoute,
                topLevelRouteState = topLevelState,
                backStacks = backStacks,
            )
        return Navigator(state) to state
    }

    @Test
    fun resolveDesktopShortcutHandlesEscapeWithModifierRejection() {
        assertEquals(
            DesktopShortcuts.Action.BACK_OR_COLLAPSE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Escape,
                    utf16CodePoint = 0,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.BACK_OR_COLLAPSE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Escape,
                    utf16CodePoint = 0,
                    isTextInputFocused = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Escape,
                    utf16CodePoint = 0,
                    isCtrlPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Escape,
                    utf16CodePoint = 0,
                    isAltPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Escape,
                    utf16CodePoint = 0,
                    isMetaPressed = true,
                ),
            ),
        )
    }

    @Test
    fun resolveDesktopShortcutHandlesCtrlFAndRejectsInvalidModifiers() {
        assertEquals(
            DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.F,
                    utf16CodePoint = 'f'.code,
                    isCtrlPressed = true,
                    isTextInputFocused = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.F,
                    utf16CodePoint = 'f'.code,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.F,
                    utf16CodePoint = 'f'.code,
                    isCtrlPressed = true,
                    isAltPressed = true,
                ),
            ),
        )
    }

    @Test
    fun resolveDesktopShortcutHandlesUnfocusedSlashAndIgnoresFocusedInput() {
        assertEquals(
            DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = '/'.code,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.OPEN_OR_FOCUS_SEARCH,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = 0,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = '/'.code,
                    isTextInputFocused = true,
                ),
            ),
        )
    }

    @Test
    fun resolveDesktopShortcutRejectsShiftSlashAndModifiedSlash() {
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = '?'.code,
                    isShiftPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = 0,
                    isShiftPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.Slash,
                    utf16CodePoint = '/'.code,
                    isCtrlPressed = true,
                ),
            ),
        )
    }

    @Test
    fun resolveDesktopShortcutHandlesRefreshAndRejectsInvalidModifiers() {
        assertEquals(
            DesktopShortcuts.Action.REFRESH_ACTIVE_SCREEN,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.R,
                    utf16CodePoint = 'r'.code,
                    isCtrlPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.REFRESH_ACTIVE_SCREEN,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.F5,
                    utf16CodePoint = 0,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.R,
                    utf16CodePoint = 'r'.code,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.R,
                    utf16CodePoint = 'r'.code,
                    isCtrlPressed = true,
                    isAltPressed = true,
                ),
            ),
        )
        assertEquals(
            DesktopShortcuts.Action.NONE,
            DesktopShortcuts.resolve(
                DesktopShortcuts.KeyInput(
                    key = Key.F5,
                    utf16CodePoint = 0,
                    isCtrlPressed = true,
                ),
            ),
        )
    }

    @Test
    fun navigatorCanGoBackReflectsStackDepthTabAndEmptyOrMissingStacks() {
        val (navigator, state) = createTestNavigator()
        assertFalse(navigator.canGoBack())

        navigator.navigate(AppRoute.PhotoDetails("p1"))
        assertTrue(navigator.canGoBack())
        assertTrue(navigator.goBack())
        assertFalse(navigator.canGoBack())

        navigator.navigate(AppRoute.Collections)
        assertTrue(navigator.canGoBack())

        // Empty stack returns false
        state.backStacks[AppRoute.Collections]?.clear()
        assertFalse(navigator.canGoBack())

        // Missing stack returns false
        val emptyState =
            NavigationState(
                startRoute = AppRoute.Feed,
                topLevelRouteState = mutableStateOf(AppRoute.Feed),
                backStacks = emptyMap(),
            )
        assertFalse(Navigator(emptyState).canGoBack())
    }

    @Test
    fun navigatorOpenRootSearchPopsSubRoutesWhenNotOnSearchAndPreservesVisibleSearch() {
        val (navigator, state) = createTestNavigator()

        // Push sub-routes onto Search tab, then switch to Feed
        navigator.navigate(AppRoute.Search())
        navigator.navigate(AppRoute.Search(query = "alpine"))
        navigator.navigate(AppRoute.PhotoDetails("p1"))
        navigator.navigate(AppRoute.UserProfile("alice"))
        navigator.navigate(AppRoute.Feed)
        assertEquals(AppRoute.Feed, state.topLevelRoute)

        // Calling openRootSearch() from Feed switches to Search and pops sub-routes to Search() root
        navigator.openRootSearch()
        assertEquals(AppRoute.Search(), state.topLevelRoute)
        assertEquals(listOf(AppRoute.Search()), state.backStacks[AppRoute.Search()]?.toList())

        // Push tag search while on Search; calling openRootSearch() preserves visible AppRoute.Search
        val tagSearch = AppRoute.Search(query = "ocean")
        navigator.navigate(tagSearch)
        navigator.openRootSearch()
        assertEquals(AppRoute.Search(), state.topLevelRoute)
        assertEquals(listOf(AppRoute.Search(), tagSearch), state.backStacks[AppRoute.Search()]?.toList())

        // Push PhotoDetails on top of Search; openRootSearch() pops PhotoDetails so Search is uncovered
        navigator.navigate(AppRoute.PhotoDetails("p2"))
        navigator.openRootSearch()
        assertEquals(AppRoute.Search(), state.topLevelRoute)
        assertEquals(listOf(AppRoute.Search()), state.backStacks[AppRoute.Search()]?.toList())
    }

    @Test
    fun navigatorRefreshCurrentRouteEmitsOnlyForRefreshableRoutes() =
        runTest {
            val (navigator, _) = createTestNavigator()
            val emitted = mutableListOf<NavKey>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                navigator.refreshEvents.collect { emitted.add(it) }
            }

            assertTrue(navigator.refreshCurrentRoute())
            assertEquals(listOf<NavKey>(AppRoute.Feed), emitted)

            navigator.navigate(AppRoute.Collections)
            assertTrue(navigator.refreshCurrentRoute())
            assertEquals(listOf<NavKey>(AppRoute.Feed, AppRoute.Collections), emitted)

            navigator.navigate(AppRoute.Favorites)
            assertTrue(navigator.refreshCurrentRoute())
            assertEquals(listOf<NavKey>(AppRoute.Feed, AppRoute.Collections, AppRoute.Favorites), emitted)

            navigator.navigate(AppRoute.Search())
            assertTrue(navigator.refreshCurrentRoute())

            val tagSearch = AppRoute.Search(query = "forest")
            navigator.navigate(tagSearch)
            assertTrue(navigator.refreshCurrentRoute())
            assertEquals(
                listOf<NavKey>(
                    AppRoute.Feed,
                    AppRoute.Collections,
                    AppRoute.Favorites,
                    AppRoute.Search(),
                    tagSearch,
                ),
                emitted,
            )

            // Detail/profile routes should not emit refresh events
            navigator.navigate(AppRoute.PhotoDetails("p1"))
            assertFalse(navigator.refreshCurrentRoute())

            navigator.navigate(AppRoute.UserProfile("bob"))
            assertFalse(navigator.refreshCurrentRoute())

            navigator.navigate(AppRoute.Collections)
            navigator.navigate(AppRoute.CollectionDetails("c1"))
            assertFalse(navigator.refreshCurrentRoute())

            assertEquals(5, emitted.size)
        }
}

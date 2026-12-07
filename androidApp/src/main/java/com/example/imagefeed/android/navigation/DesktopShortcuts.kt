package com.example.imagefeed.android.navigation

import androidx.compose.ui.input.key.Key

internal object DesktopShortcuts {
    enum class Action {
        NONE,
        BACK_OR_COLLAPSE,
        OPEN_OR_FOCUS_SEARCH,
        REFRESH_ACTIVE_SCREEN,
    }

    data class KeyInput(
        val key: Key,
        val utf16CodePoint: Int,
        val isCtrlPressed: Boolean = false,
        val isAltPressed: Boolean = false,
        val isMetaPressed: Boolean = false,
        val isShiftPressed: Boolean = false,
        val isTextInputFocused: Boolean = false,
    )

    fun resolve(input: KeyInput): Action {
        val noModifiers = input.hasNoPrimaryModifiers()
        val onlyCtrl = input.hasOnlyCtrlModifier()
        val isUnfocusedSlash = noModifiers && isUnfocusedSlashShortcut(input)
        return when {
            input.key == Key.Escape && noModifiers -> Action.BACK_OR_COLLAPSE
            input.key == Key.F && onlyCtrl -> Action.OPEN_OR_FOCUS_SEARCH
            isUnfocusedSlash -> Action.OPEN_OR_FOCUS_SEARCH
            isRefreshShortcut(key = input.key, onlyCtrl = onlyCtrl, noModifiers = noModifiers) ->
                Action.REFRESH_ACTIVE_SCREEN
            else -> Action.NONE
        }
    }

    private fun KeyInput.hasNoPrimaryModifiers(): Boolean = !isCtrlPressed && !isAltPressed && !isMetaPressed

    private fun KeyInput.hasOnlyCtrlModifier(): Boolean = isCtrlPressed && !isAltPressed && !isMetaPressed

    private fun isUnfocusedSlashShortcut(input: KeyInput): Boolean =
        !input.isTextInputFocused &&
            (
                input.utf16CodePoint == '/'.code ||
                    (input.utf16CodePoint == 0 && input.key == Key.Slash && !input.isShiftPressed)
            )

    private fun isRefreshShortcut(
        key: Key,
        onlyCtrl: Boolean,
        noModifiers: Boolean,
    ): Boolean = (key == Key.R && onlyCtrl) || (key == Key.F5 && noModifiers)
}

package com.example.imagefeed.android.adaptive

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.app.MultiWindowModeChangedInfo
import androidx.core.app.OnMultiWindowModeChangedProvider
import androidx.core.util.Consumer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AdaptiveLayoutInfoTest {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    @Test
    fun adaptiveLayoutInfoDefaultsMultiWindowModeToFalse() {
        val info =
            AdaptiveLayoutInfo(
                windowSizeClass = WindowSizeClass.calculateFromSize(DpSize(412.dp, 892.dp)),
                posture = DevicePosture.Normal,
                screenWidthDp = 412,
                screenHeightDp = 892,
            )
        assertFalse(info.isInMultiWindowMode)
    }

    @Test
    fun observeMultiWindowModeChangesRegistersUpdatesAndUnregistersListener() {
        val provider = FakeMultiWindowModeChangedProvider()
        val observed = mutableListOf<Boolean>()

        val unregister =
            observeMultiWindowModeChanges(provider) { isInMultiWindow ->
                observed += isInMultiWindow
            }

        assertEquals(1, provider.listenerCount)

        provider.dispatch(isInMultiWindowMode = true)
        provider.dispatch(isInMultiWindowMode = false)
        assertEquals(listOf(true, false), observed)

        unregister()
        assertEquals(0, provider.listenerCount)

        provider.dispatch(isInMultiWindowMode = true)
        assertEquals(listOf(true, false), observed)
    }

    private class FakeMultiWindowModeChangedProvider : OnMultiWindowModeChangedProvider {
        private val listeners = mutableListOf<Consumer<MultiWindowModeChangedInfo>>()

        val listenerCount: Int
            get() = listeners.size

        override fun addOnMultiWindowModeChangedListener(listener: Consumer<MultiWindowModeChangedInfo>) {
            listeners += listener
        }

        override fun removeOnMultiWindowModeChangedListener(listener: Consumer<MultiWindowModeChangedInfo>) {
            listeners -= listener
        }

        fun dispatch(isInMultiWindowMode: Boolean) {
            val info = MultiWindowModeChangedInfo(isInMultiWindowMode)
            listeners.toList().forEach { it.accept(info) }
        }
    }
}

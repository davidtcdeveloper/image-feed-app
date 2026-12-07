@file:Suppress("MagicNumber")

package com.example.imagefeed.android.designsystem

import android.os.Build
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SatinProgressiveBlurTest {
    @Test
    fun updateSatinHeaderDimensionsLatchesAtConstantWidthAndResetsOnWidthChange() {
        val initial =
            updateSatinHeaderDimensions(
                SatinHeaderDimensions(),
                measuredWidthPx = 800,
                measuredHeightPx = 180,
            )
        assertEquals(SatinHeaderDimensions(widthPx = 800, maxHeightPx = 180), initial)

        // Same width with taller height latches upward
        val expanded = updateSatinHeaderDimensions(initial, measuredWidthPx = 800, measuredHeightPx = 220)
        assertEquals(SatinHeaderDimensions(widthPx = 800, maxHeightPx = 220), expanded)

        // Same width with shorter height (scroll-collapsed TopAppBar) preserves latched maxHeightPx
        val collapsed = updateSatinHeaderDimensions(expanded, measuredWidthPx = 800, measuredHeightPx = 96)
        assertEquals(SatinHeaderDimensions(widthPx = 800, maxHeightPx = 220), collapsed)

        // Widening window resets stale taller maxHeightPx to new shorter height
        val widened = updateSatinHeaderDimensions(collapsed, measuredWidthPx = 1400, measuredHeightPx = 140)
        assertEquals(SatinHeaderDimensions(widthPx = 1400, maxHeightPx = 140), widened)

        // Narrowing window resets maxHeightPx to newly measured height
        val narrowed = updateSatinHeaderDimensions(widened, measuredWidthPx = 600, measuredHeightPx = 240)
        assertEquals(SatinHeaderDimensions(widthPx = 600, maxHeightPx = 240), narrowed)

        // Negative dimensions clamp safely to zero
        val clamped = updateSatinHeaderDimensions(narrowed, measuredWidthPx = -50, measuredHeightPx = -12)
        assertEquals(SatinHeaderDimensions(widthPx = 0, maxHeightPx = 0), clamped)
    }

    @Test
    fun canApplyProgressiveBlurStrictlyEnforcesApi33NormalMotionAndInspectionGates() {
        assertTrue(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isInspection = false,
                reducedMotion = false,
            ),
        )
        assertTrue(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = 35,
                isInspection = false,
                reducedMotion = false,
            ),
        )
        assertFalse(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = Build.VERSION_CODES.S_V2,
                isInspection = false,
                reducedMotion = false,
            ),
        )
        assertFalse(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = Build.VERSION_CODES.Q,
                isInspection = false,
                reducedMotion = false,
            ),
        )
        assertFalse(
            canApplyProgressiveBlur(
                enabled = false,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isInspection = false,
                reducedMotion = false,
            ),
        )
        assertFalse(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isInspection = true,
                reducedMotion = false,
            ),
        )
        assertFalse(
            canApplyProgressiveBlur(
                enabled = true,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                isInspection = false,
                reducedMotion = true,
            ),
        )
    }
}

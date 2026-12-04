@file:Suppress("MagicNumber")

package com.example.imagefeed.android.designsystem

import android.os.Build
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SatinProgressiveBlurTest {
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

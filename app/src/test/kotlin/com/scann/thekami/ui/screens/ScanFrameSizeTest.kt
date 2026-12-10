package com.scann.thekami.ui.screens

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanFrameSizeTest {

    private fun assertSize(expectedDp: Float, actual: Dp) {
        assertEquals(expectedDp, actual.value, 0.5f)
    }

    @Test
    fun compactWindowsKeepOriginalPhoneFrame() {
        // 360dp wide phone with the system/nav insets already removed.
        assertSize(260f, scanFrameSize(usableWidth = 360.dp, usableHeight = 696.dp, compactWidth = true))
    }

    @Test
    fun smallCompactWindowShrinksFrameToFit() {
        assertSize(252f, scanFrameSize(usableWidth = 280.dp, usableHeight = 300.dp, compactWidth = true))
    }

    @Test
    fun tabletPortraitScalesFrameUp() {
        assertSize(420f, scanFrameSize(usableWidth = 800.dp, usableHeight = 1100.dp, compactWidth = false))
    }

    @Test
    fun smallTabletUsesHalfTheViewport() {
        assertSize(330f, scanFrameSize(usableWidth = 600.dp, usableHeight = 600.dp, compactWidth = false))
    }

    @Test
    fun tabletLandscapeIsCappedAtMaximum() {
        assertSize(420f, scanFrameSize(usableWidth = 1280.dp, usableHeight = 776.dp, compactWidth = false))
    }

    @Test
    fun frameNeverExceedsNinetyPercentOfViewport() {
        val tiny = scanFrameSize(usableWidth = 300.dp, usableHeight = 200.dp, compactWidth = true)

        assertSize(180f, tiny)
    }
}

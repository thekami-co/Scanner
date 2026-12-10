package com.scann.thekami.ui.adaptive

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowSizeTest {

    @Test
    fun widthClassesFollowMaterialBreakpoints() {
        assertEquals(WindowWidthClass.COMPACT, scannWindowSizeForWidth(599.dp).widthClass)
        assertEquals(WindowWidthClass.MEDIUM, scannWindowSizeForWidth(600.dp).widthClass)
        assertEquals(WindowWidthClass.EXPANDED, scannWindowSizeForWidth(840.dp).widthClass)
        assertEquals(WindowWidthClass.LARGE, scannWindowSizeForWidth(1200.dp).widthClass)
        assertEquals(WindowWidthClass.EXTRA_LARGE, scannWindowSizeForWidth(1600.dp).widthClass)
    }

    @Test
    fun phonesKeepBottomNavigation() {
        val phone = scannWindowSizeForWidth(360.dp)

        assertTrue(phone.isCompactWidth)
        assertFalse(phone.useNavigationRail)
    }

    @Test
    fun tabletsUseRailInPortraitAndLandscape() {
        // 800dp portrait and 1280dp landscape both choose the rail, so rotating a tablet
        // never swaps the navigation arrangement.
        assertTrue(scannWindowSizeForWidth(800.dp).useNavigationRail)
        assertTrue(scannWindowSizeForWidth(1280.dp).useNavigationRail)
    }

    @Test
    fun narrowSplitWindowFallsBackToPhoneLayout() {
        val splitWindow = scannWindowSizeForWidth(500.dp)

        assertTrue(splitWindow.isCompactWidth)
        assertFalse(splitWindow.useNavigationRail)
    }
}

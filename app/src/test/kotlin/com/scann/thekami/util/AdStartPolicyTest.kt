package com.scann.thekami.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdStartPolicyTest {
    @Test
    fun freshProcessInitializesTheSdkAndShowsAppOpen() {
        val decision = decideAdStart(adsInitialized = false, isFreshLaunch = true)
        assertTrue(decision.initializeSdk)
        assertTrue(decision.showAppOpen)
    }

    @Test
    fun restoredProcessInitializesTheSdkWithoutShowingAppOpen() {
        val decision = decideAdStart(adsInitialized = false, isFreshLaunch = false)
        assertTrue(decision.initializeSdk)
        assertFalse(decision.showAppOpen)
    }

    @Test
    fun repeatedStartDoesNotInitializeTheSdkAgain() {
        val decision = decideAdStart(adsInitialized = true, isFreshLaunch = false)
        assertFalse(decision.initializeSdk)
        assertFalse(decision.showAppOpen)
    }

    @Test
    fun coldStartAfterInitializationKeepsAppOpenButDoesNotReinitialize() {
        val decision = decideAdStart(adsInitialized = true, isFreshLaunch = true)
        assertFalse(decision.initializeSdk)
        assertTrue(decision.showAppOpen)
    }
}

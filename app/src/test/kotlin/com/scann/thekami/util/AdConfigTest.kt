package com.scann.thekami.util

import com.scann.thekami.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdConfigTest {
    private val testRewarded = "ca-app-pub-3940256099942544/5224354917"
    private val liveRewarded = "ca-app-pub-4015145068033513/5023441868"
    private val liveAppId = "ca-app-pub-4015145068033513~7229239399"

    private fun gradleText(): String =
        listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).first { it.exists() }.readText()

    @Test
    fun debugBuildUsesGoogleTestRewardedId() {
        assertTrue("Run unit tests against the debug variant", BuildConfig.DEBUG)
        assertEquals(testRewarded, BuildConfig.ADMOB_REWARDED_ID)
    }

    @Test
    fun releaseConfigUsesLiveRewardedIdAndDebugNeverDoes() {
        val text = gradleText()
        val debugBlock = text.substringAfter("debug {").substringBefore("release {")
        val releaseBlock = text.substringAfter("release {").substringBefore("compileOptions")

        assertTrue(debugBlock.contains("ADMOB_REWARDED_ID"))
        assertTrue(debugBlock.contains(testRewarded))
        assertFalse(debugBlock.contains(liveRewarded))

        assertTrue(releaseBlock.contains("ADMOB_REWARDED_ID"))
        assertTrue(releaseBlock.contains(liveRewarded))
        assertFalse(releaseBlock.contains(testRewarded))
        assertTrue(releaseBlock.contains(liveAppId))
    }
}

package com.magdytawfik.adshield

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.magdytawfik.adshield.data.StatsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Walks the real app and saves a screenshot of every screen from the running UI.
 *
 * The statistics are seeded through the real repository so the screens show plausible numbers
 * instead of an empty state; everything else is the actual build.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface StatsEntryPoint {
        fun statsRepository(): StatsRepository
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(700)
        val bitmap: Bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "$name.png")
        FileOutputStream(file).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    private fun seedStats() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, StatsEntryPoint::class.java)
        val stats = entryPoint.statsRepository()
        val apps = listOf(
            "com.instagram.android" to 214,
            "com.facebook.katana" to 168,
            "com.zhiliaoapp.musically" to 132,
            "com.spotify.music" to 96,
            "com.twitter.android" to 61
        )
        val hosts = listOf(
            "googleads.g.doubleclick.net",
            "graph.facebook.com.ads",
            "api.applovin.com",
            "unityads.unity3d.com",
            "ads.vungle.com",
            "sdk.ironsrc.com",
            "api.pangle.io",
            "hkg1.mintegral.com"
        )
        runBlocking {
            for ((pkg, count) in apps) {
                repeat(count) { stats.record(hosts[it % hosts.size], pkg, StatsRepository.Source.VPN, true) }
            }
            Thread.sleep(1500)
        }
    }

    @Test
    fun captureEveryScreen() {
        // Onboarding, three pages.
        composeRule.waitForIdle()
        capture("01-onboarding")
        composeRule.onNodeWithTag("onboarding_action").performClick()
        composeRule.waitForIdle()
        capture("02-onboarding-2")
        composeRule.onNodeWithTag("onboarding_action").performClick()
        composeRule.waitForIdle()
        capture("03-onboarding-3")
        composeRule.onNodeWithTag("onboarding_action").performClick()
        composeRule.waitForIdle()

        seedStats()

        composeRule.waitForIdle()
        capture("04-home")

        composeRule.onNodeWithTag("nav_lists").performClick()
        composeRule.waitForIdle()
        Thread.sleep(1200)
        capture("05-lists")

        composeRule.onNodeWithTag("nav_stats").performClick()
        composeRule.waitForIdle()
        Thread.sleep(1200)
        capture("06-stats")

        composeRule.onNodeWithTag("nav_browser").performClick()
        composeRule.waitForIdle()
        Thread.sleep(1500)
        capture("07-browser")

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        Thread.sleep(800)
        capture("08-settings")

        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
        Thread.sleep(800)
        capture("09-home-after")
    }
}

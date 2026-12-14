package com.magdytawfik.adshield

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

/**
 * The bottom navigation has to bring the user back to the home screen from anywhere, in every
 * state. This test walks the tabs the way a person does -- tap a tab, tap الرئيسية, check that
 * home is really on screen -- instead of trusting that the navigation code looks right.
 */
class BottomNavTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun exists(tag: String): Boolean =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun clickText(text: String): Boolean {
        val nodes = rule.onAllNodesWithText(text).fetchSemanticsNodes()
        if (nodes.isEmpty()) return false
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
        Thread.sleep(400)
        return true
    }

    private fun waitFor(tag: String, timeoutMs: Long = 20_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (exists(tag)) return
            Thread.sleep(250)
            rule.waitForIdle()
        }
        throw AssertionError("screen '$tag' never appeared")
    }

    private fun tap(tag: String) {
        waitFor(tag, 10_000)
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
        Thread.sleep(700)
    }

    /** On a fresh install the app starts on onboarding; walk through it like the screenshot run. */
    private fun skipOnboardingIfNeeded() {
        var waited = 0
        while (waited < 6_000 && !exists("nav_home")) {
            Thread.sleep(300)
            rule.waitForIdle()
            waited += 300
        }
        if (exists("nav_home")) return
        repeat(3) {
            clickText("التالي")
            clickText("Next")
        }
        clickText("يلا نبدأ")
        clickText("Get started")
        rule.waitForIdle()
    }

    @Test
    fun everyTabComesBackHome() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")

        for ((tabTag, screenTag) in listOf(
            "nav_lists" to "screen_lists",
            "nav_stats" to "screen_stats",
            "nav_settings" to "screen_settings"
        )) {
            tap(tabTag)
            waitFor(screenTag)
            tap("nav_home")
            waitFor("screen_home")

            // And the same round trip a second time, because a broken back stack often only
            // shows up once it has been walked twice.
            tap(tabTag)
            waitFor(screenTag)
            tap("nav_home")
            waitFor("screen_home")
        }
    }

    @Test
    fun homeComesBackAfterASubScreen() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")

        tap("nav_settings")
        waitFor("screen_settings")
        clickText("عن التطبيق")
        clickText("About")
        waitFor("screen_about", 10_000)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        Thread.sleep(600)
        waitFor("screen_settings", 10_000)

        tap("nav_home")
        waitFor("screen_home")
    }

    @Test
    fun homeComesBackAfterRotation() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")

        tap("nav_stats")
        waitFor("screen_stats")
        rule.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        rule.waitForIdle()
        Thread.sleep(1_500)
        rule.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        rule.waitForIdle()
        Thread.sleep(1_500)

        tap("nav_home")
        waitFor("screen_home")
    }
}

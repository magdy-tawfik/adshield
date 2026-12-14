package com.magdytawfik.adshield

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
        // The same label can appear on more than one card (the home screen has two "افتح القوائم"
        // buttons), so this clicks the first match instead of demanding a single node.
        val nodes = rule.onAllNodesWithText(text)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        runCatching { nodes[0].performClick() }
        rule.waitForIdle()
        Thread.sleep(400)
        return true
    }

    /**
     * Clicks a label that may sit below the fold. The home screen scrolls, and adding a card above
     * this one is enough to push it out of view, which is exactly what happened to the "افتح
     * القوائم" button when the VPN card landed above the lists card.
     */
    private fun clickTextScrolled(text: String): Boolean {
        val nodes = rule.onAllNodesWithText(text)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        runCatching { nodes[0].performScrollTo() }
        rule.waitForIdle()
        runCatching { nodes[0].performClick() }
        rule.waitForIdle()
        Thread.sleep(500)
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

    /** Clicks a control that may be below the fold inside a scrolling screen. */
    private fun tapScrolled(tag: String) {
        waitFor(tag, 10_000)
        runCatching { rule.onNodeWithTag(tag).performScrollTo() }
        rule.waitForIdle()
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
        Thread.sleep(700)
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
    fun homeComesBackFromASubScreen() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")

        // The bar used to vanish on these two screens, so home was reachable only by pressing
        // back. It stays now, and tapping it has to land on home from there as well.
        tap("nav_settings")
        waitFor("screen_settings")
        tapScrolled("open_about")
        waitFor("screen_about", 10_000)
        tap("nav_home")
        waitFor("screen_home")

        tap("nav_settings")
        waitFor("screen_settings")
        tapScrolled("open_whitelist")
        waitFor("screen_whitelist", 10_000)
        tap("nav_home")
        waitFor("screen_home")

        // And the back button still leaves the sub-screen where it belongs.
        tap("nav_settings")
        waitFor("screen_settings")
        tapScrolled("open_about")
        waitFor("screen_about", 10_000)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        Thread.sleep(600)
        waitFor("screen_settings", 10_000)
        tap("nav_home")
        waitFor("screen_home")
    }

    @Test
    fun homeComesBackAfterOpeningListsFromTheHomeCard() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")

        // The card on the home screen pushes lists directly, without the tab's popUpTo, so the
        // back stack looks different from the tab path.
        if (!clickTextScrolled("افتح القوائم")) clickTextScrolled("Open lists")
        waitFor("screen_lists", 15_000)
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

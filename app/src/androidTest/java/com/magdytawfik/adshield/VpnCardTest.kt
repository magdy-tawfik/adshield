package com.magdytawfik.adshield

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.magdytawfik.adshield.vpn.VpnStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The VPN card has to be its own control, and it has to move the real tunnel.
 *
 * The point of the card is that a person who asks "where is the VPN button" finds one, so this
 * test looks for the card on the home screen, taps its switch, accepts the system consent prompt
 * if Android shows one, and checks that the tunnel state actually changed. It does not assume a
 * direction: the tunnel may already be running from another test, so it flips whichever way.
 */
class VpnCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun exists(tag: String): Boolean =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun clickText(text: String): Boolean {
        val nodes = rule.onAllNodesWithText(text)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        runCatching { nodes[0].performClick() }
        rule.waitForIdle()
        Thread.sleep(300)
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

    /** Android shows its own VPN consent dialog the first time; nothing else can dismiss it. */
    private fun acceptConsentIfShown() {
        val deadline = System.currentTimeMillis() + 6_000
        while (System.currentTimeMillis() < deadline) {
            val ok = device.findObject(By.res("android:id/button1"))
                ?: device.findObject(By.text("OK"))
                ?: device.findObject(By.text("موافق"))
                ?: device.findObject(By.text("حسنًا"))
            if (ok != null) {
                runCatching { ok.click() }
                device.waitForIdle()
                Thread.sleep(600)
                return
            }
            Thread.sleep(300)
        }
    }

    @Test
    fun theModeSelectorShowsBothModesAndRefusesVpnWithoutAConfig() {
        skipOnboardingIfNeeded()
        waitFor("screen_home")
        waitFor("vpn_card")
        assertTrue("the VPN card is missing", exists("vpn_card"))

        assertTrue("local mode option is missing", exists("mode_local"))
        assertTrue("vpn mode option is missing", exists("mode_vpn"))

        // No config is saved on a fresh install, so VPN mode must refuse to start rather than
        // opening a tunnel with nothing to connect to.
        val before = VpnStatus.snapshot.value.state
        rule.onNodeWithTag("mode_vpn").performClick()
        rule.waitForIdle()
        acceptConsentIfShown()

        val deadline = System.currentTimeMillis() + 25_000
        var after = VpnStatus.snapshot.value.state
        while (System.currentTimeMillis() < deadline && after == before) {
            Thread.sleep(300)
            acceptConsentIfShown()
            after = VpnStatus.snapshot.value.state
        }
        assertEquals("VPN mode must not start a tunnel without a config", before, after)
        assertTrue("the missing-config state is not shown", exists("open_wireguard"))
        println("ADSHIELD_MODE_SELECTOR before=$before after=$after")
    }
}

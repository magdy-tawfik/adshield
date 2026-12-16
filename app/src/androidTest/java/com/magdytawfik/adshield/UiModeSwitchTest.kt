package com.magdytawfik.adshield

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.magdytawfik.adshield.di.AppEntryPoint
import com.magdytawfik.adshield.vpn.VpnStatus
import com.magdytawfik.adshield.vpn.WireGuardTunnel
import dagger.hilt.android.EntryPointAccessors
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

/**
 * Switches modes through the app's own screens, with no copy of the switch logic.
 *
 * Every mode tap is followed by a receipt: the test records, as booleans only, whether the app
 * reacted at all and which way. Three outcomes are distinguished and reported by name:
 * the app asked for consent, the handler ran and saw a saved config, or the handler ran and found
 * no config. A tap with no reaction is reported as exactly that, never as a lost tap and never as a
 * tunnel failure. Nothing here prints or screenshots config contents, keys or the endpoint.
 */
@RunWith(AndroidJUnit4::class)
class UiModeSwitchTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    private val testConfig = """
        [Interface]
        PrivateKey = ERERERERERERERERERERERERERERERERERERERERERE=
        Address = 10.9.0.2/32
        MTU = 1420

        [Peer]
        PublicKey = D6poTtKIZ7l/Smot7l34zpdOdrcBjj8iocTPJnhXDyA=
        AllowedIPs = 0.0.0.0/0
        Endpoint = 10.0.2.2:51820
    """.trimIndent()

    private fun shell(command: String): String {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        return FileInputStream(fd.fileDescriptor).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun entryPoint(): AppEntryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)

    private fun exists(tag: String): Boolean =
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun visibleText(text: String): Boolean =
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(tag: String, timeoutMs: Long = 20_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (exists(tag)) return true
            Thread.sleep(250)
            rule.waitForIdle()
        }
        return false
    }

    private fun tap(tag: String): Boolean {
        if (!exists(tag)) return false
        runCatching { rule.onNodeWithTag(tag).performClick() }
        rule.waitForIdle()
        Thread.sleep(600)
        return true
    }

    /** One tap, with the node checked first and no retry: a retry would hide a missed tap. */
    private fun tapMode(tag: String, what: String) {
        assertTrue("the $what half of the mode selector was not on screen", exists(tag))
        rule.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun bannerVisible(): Boolean = visibleText("VPN محتاج إعداد WireGuard")

    private fun configPresent(): Boolean = runCatching {
        entryPoint().settingsRepository().current.wireGuardConfig.isNotBlank()
    }.getOrDefault(false)

    /** The keyboard would swallow an injected tap, so its state is measured, not assumed. */
    private fun keyboardShown(): Boolean =
        shell("dumpsys input_method | grep mInputShown").contains("mInputShown=true")

    private fun dismissKeyboard(): Boolean {
        repeat(2) {
            if (!keyboardShown()) return true
            device.pressBack()
            device.waitForIdle()
            Thread.sleep(800)
        }
        return !keyboardShown()
    }

    private fun acceptDialogOnce(): Boolean {
        for (label in listOf("OK", "موافق", "Allow", "السماح")) {
            val button = device.findObject(By.text(label))
            if (button != null) {
                runCatching { button.click() }
                device.waitForIdle()
                Thread.sleep(400)
                return true
            }
        }
        val buttons = runCatching { device.findObjects(By.clazz("android.widget.Button")) }.getOrNull()
        if (!buttons.isNullOrEmpty()) {
            runCatching { buttons.last().click() }
            device.waitForIdle()
            Thread.sleep(400)
            return true
        }
        return false
    }

    /**
     * The receipt for a tap towards VPN. Booleans only, no config material.
     *
     * The app's own first moves make the three cases separable: a switch with a config stops the
     * local filter first; a switch without one sets the missing-config flag and stops nothing; a
     * request that needs consent raises the system dialog.
     */
    private fun classifyVpnTap(timeoutMs: Long = 15_000): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.pkg("com.android.vpndialogs"))) {
                val accepted = acceptDialogOnce()
                return "$RECEIPT_CONSENT(accepted=$accepted)"
            }
            if (VpnStatus.snapshot.value.state != VpnStatus.State.RUNNING ||
                WireGuardTunnel.snapshot.value.state != WireGuardTunnel.State.DOWN
            ) {
                return RECEIPT_CONFIG_PRESENT
            }
            if (bannerVisible()) return RECEIPT_BLANK_CONFIG
            Thread.sleep(250)
            rule.waitForIdle()
        }
        return RECEIPT_NOT_OBSERVED
    }

    /** Waits for the local filter to leave RUNNING after a tap towards local. */
    private fun classifyLocalTap(timeoutMs: Long = 15_000): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.pkg("com.android.vpndialogs"))) {
                val accepted = acceptDialogOnce()
                return "$RECEIPT_CONSENT(accepted=$accepted)"
            }
            if (VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING ||
                WireGuardTunnel.snapshot.value.state != WireGuardTunnel.State.UP
            ) {
                return RECEIPT_HANDLED
            }
            Thread.sleep(250)
            rule.waitForIdle()
        }
        return RECEIPT_NOT_OBSERVED
    }

    private fun shot(name: String) {
        runCatching { device.takeScreenshot(File(context.filesDir, "$name.png")) }
    }

    private fun adDomainBlockedNow(): Boolean {
        val output = shell("ping -c 1 -W 3 doubleclick.net")
        return output.contains("(127.0.0.1)") || output.contains("(0.0.0.0)")
    }

    private fun awaitPeer(timeoutMs: Long = 40_000): Pair<Boolean, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            last = shell("ping -c 1 -W 3 10.9.0.1")
            if (last.contains("1 received") || last.contains("1 packets received")) return true to "ok"
            Thread.sleep(900)
        }
        return false to last.trim()
    }

    private fun awaitBlocked(timeoutMs: Long = 60_000): Pair<Boolean, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            last = shell("ping -c 1 -W 3 doubleclick.net")
            if (last.contains("(127.0.0.1)") || last.contains("(0.0.0.0)")) return true to "blocked"
            Thread.sleep(900)
        }
        return false to last.trim()
    }

    /** State only: no config contents, no keys, no endpoint. */
    private fun failureBundle(): String {
        val engine = runCatching { entryPoint().filterEngine().stats().blockedDomains }.getOrDefault(-1)
        val status = VpnStatus.snapshot.value
        val vpnNetwork = runCatching { entryPoint().vpnController().anyVpnActive() }.getOrNull()
        val pendingConsent = runCatching { entryPoint().vpnController().consentIntent() != null }.getOrNull()
        return "vpnStatus=${status.state} vpnMsg=${status.message} wg=${WireGuardTunnel.snapshot.value.state} " +
            "engineDomains=$engine vpnNetwork=$vpnNetwork pendingConsent=$pendingConsent " +
            "configPresent=${configPresent()} banner=${bannerVisible()} ime=${keyboardShown()}"
    }

    /** Imports the config on the real screen, with no picture of that screen while it holds text. */
    private fun importConfigThroughTheUi() {
        tapMode("mode_vpn", "VPN")
        val receipt = classifyVpnTap()
        android.util.Log.i("ADSHIELD", "UI RECEIPT import-tap=$receipt configPresent=${configPresent()}")
        assertTrue("the import action never appeared (receipt=$receipt)", waitFor("open_wireguard", 20_000))
        assertTrue("the import action could not be tapped", tap("open_wireguard"))
        assertTrue("the import screen never opened", waitFor("screen_wireguard", 20_000))
        assertTrue("the config field was not on the import screen", exists("wg_config_field"))
        rule.onNodeWithTag("wg_config_field").performTextInput(testConfig)
        rule.waitForIdle()
        assertTrue("the save button was not on the import screen", tap("wg_save"))
        assertTrue("the app never confirmed the config was saved", waitFor("wg_saved", 20_000))
        assertTrue(
            "the import screen shows no stored summary after saving",
            visibleText("الطرف الآخر")
        )
        assertTrue("could not leave the import screen", tap("wg_back"))
        assertTrue("the home screen never came back", waitFor("screen_home", 20_000))
        assertTrue("the app does not see the saved config after import", configPresent())
    }

    private fun leg(name: String) {
        // Baseline: local mode, no leftover banner, keyboard gone, filter running and blocking.
        tapMode("mode_local", "local protection")
        classifyLocalTap()
        val blockedBefore = awaitBlocked(60_000)
        assertTrue(
            "local protection was not blocking before the switch ($name): ${blockedBefore.second}",
            blockedBefore.first
        )
        assertTrue("the keyboard was still up before the VPN tap ($name)", dismissKeyboard())
        assertTrue("the missing-config banner was still up before the VPN tap ($name)", !bannerVisible())
        val before = "configPresent=${configPresent()} ime=${keyboardShown()} " +
            "vpn=${VpnStatus.snapshot.value.state} wg=${WireGuardTunnel.snapshot.value.state}"
        android.util.Log.i("ADSHIELD", "UI BEFORE $name $before")

        tapMode("mode_vpn", "VPN")
        val receipt = classifyVpnTap()
        android.util.Log.i("ADSHIELD", "UI RECEIPT $name toVpn=$receipt")
        if (receipt == RECEIPT_BLANK_CONFIG || receipt == RECEIPT_NOT_OBSERVED) {
            shot("$name-$receipt")
            assertTrue(
                "the VPN tap did not start a switch: $receipt (before: $before) (after: ${failureBundle()})",
                false
            )
        }
        val peer = awaitPeer()
        shot("$name-vpn")
        assertTrue(
            "VPN mode never carried traffic ($name) after receipt=$receipt: peer=${peer.second} || ${failureBundle()}",
            peer.first
        )
        tapMode("mode_local", "local protection")
        val toLocal = classifyLocalTap()
        val blocked = awaitBlocked()
        shot("$name-local")
        assertTrue(
            "returning to local protection did not block a fresh query ($name) after receipt=$toLocal: " +
                "${blocked.second} || ${failureBundle()}",
            blocked.first
        )
        android.util.Log.i("ADSHIELD", "UI LEG $name ok toVpn=$receipt toLocal=$toLocal")
    }

    @Test
    fun modeSelectorSwitchesBothWaysOnAFreshStartAndAfterPriorUse() {
        rule.waitForIdle()
        assertTrue("the home screen never appeared", waitFor("screen_home", 30_000))
        importConfigThroughTheUi()
        leg("20-ui-mode-fresh")
        leg("21-ui-mode-second")
    }

    private companion object {
        const val RECEIPT_CONSENT = "handler-consent"
        const val RECEIPT_CONFIG_PRESENT = "handler-entered-config-present"
        const val RECEIPT_BLANK_CONFIG = "handler-entered-blank-config"
        const val RECEIPT_HANDLED = "handler-handled"
        const val RECEIPT_NOT_OBSERVED = "handler-not-observed"
    }
}

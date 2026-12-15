package com.magdytawfik.adshield

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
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
 * Switches modes the way a person does: import a config on the real import screen, tap the real
 * mode selector, and let the app's own controller do the work. Nothing here copies the switch.
 *
 * Before the first tap on VPN, the test proves two things: the app shows the endpoint it stored,
 * and local protection is actually blocking a fresh query. If either is missing the run fails as a
 * setup failure, so a missing config can never be read as a failed switch again.
 *
 * Then the switch runs twice in one process: once from a fresh start, and once after the tunnel
 * has already been used.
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

    /**
     * One tap on a mode half, with the node checked first, and no retry: a second tap would hide
     * whether the first was received.
     */
    private fun tapMode(tag: String, what: String) {
        assertTrue("the $what half of the mode selector was not on screen", exists(tag))
        rule.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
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
     * Waits for the app to show that it received the tap, and says which reaction it was. Two
     * reactions count: the system consent dialog the app launches in response to a mode request, or
     * the service transition the switch starts with. Anything else is "no observed response", which
     * is not the same as proof that the tap was lost.
     */
    private fun awaitResponse(
        direction: String,
        extra: (() -> Boolean)? = null,
        timeoutMs: Long = 15_000
    ): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.pkg("com.android.vpndialogs"))) {
                val accepted = acceptDialogOnce()
                return "consent(dialogAccepted=$accepted)"
            }
            if (extra?.invoke() == true) return "ui"
            if (direction == "toVpn" && VpnStatus.snapshot.value.state != VpnStatus.State.RUNNING) {
                return "service(local left running)"
            }
            if (direction == "toLocal" && WireGuardTunnel.snapshot.value.state != WireGuardTunnel.State.UP) {
                return "service(tunnel left up)"
            }
            Thread.sleep(250)
            rule.waitForIdle()
        }
        shot(if (direction == "toVpn") "22-ui-no-response-vpn" else "23-ui-no-response-local")
        assertTrue(
            "no observed response to the tap towards $direction; this is not proof that the tap " +
                "was lost: ${failureBundle()}",
            false
        )
        return "none"
    }

    private fun entryPoint(): AppEntryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)

    private fun appOp(): String = shell("appops get ${context.packageName} ACTIVATE_VPN").trim()

    private fun vpnLines(): String =
        shell("dumpsys connectivity | grep -i vpn | head -4").trim().replace("\n", " ; ")

    /** Every piece of text on screen, so a red run says what the user was looking at. */
    private fun screenTexts(): String {
        val file = File(context.filesDir, "window.xml")
        return try {
            device.dumpWindowHierarchy(file)
            val xml = file.readText()
            Regex("text=\"([^\"]{1,60})\"").findAll(xml)
                .map { it.groupValues[1] }
                .filter { it.isNotBlank() }
                .take(20)
                .joinToString(" | ")
        } catch (error: Exception) {
            "unreadable"
        } finally {
            file.delete()
        }
    }

    /**
     * Android asks for permission the first time any VPN service starts. The test accepts it the way
     * a person would, and records that it happened, instead of assuming the emulator's app-op grant
     * covered it.
     */
    private fun acceptSystemConsentIfShown(timeoutMs: Long = 12_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.pkg("com.android.vpndialogs"))) {
                for (label in listOf("OK", "موافق", "Allow", "السماح")) {
                    val button = device.findObject(By.text(label))
                    if (button != null) {
                        runCatching { button.click() }
                        device.waitForIdle()
                        Thread.sleep(500)
                        return true
                    }
                }
                val buttons = runCatching { device.findObjects(By.clazz("android.widget.Button")) }.getOrNull()
                if (!buttons.isNullOrEmpty()) {
                    runCatching { buttons.last().click() }
                    device.waitForIdle()
                    Thread.sleep(500)
                    return true
                }
            }
            Thread.sleep(300)
        }
        return false
    }

    /** Everything needed to tell "no service" from "no rules" from "no consent", in one line. */
    private fun failureBundle(): String {
        val engine = runCatching { entryPoint().filterEngine().stats().blockedDomains }.getOrDefault(-1)
        val status = VpnStatus.snapshot.value
        val vpnNetwork = runCatching { entryPoint().vpnController().anyVpnActive() }.getOrNull()
        val pendingConsent = runCatching { entryPoint().vpnController().consentIntent() != null }.getOrNull()
        return "vpnStatus=${status.state} vpnMsg=${status.message} wg=${WireGuardTunnel.snapshot.value.state} " +
            "engineDomains=$engine vpnNetwork=$vpnNetwork pendingConsent=$pendingConsent " +
            "appop=${appOp()} vpnLines=${vpnLines()} screen=${screenTexts()}"
    }

    private fun shot(name: String) {
        runCatching { device.takeScreenshot(File(context.filesDir, "$name.png")) }
    }

    private fun peerAnswers(): Boolean {
        val output = shell("ping -c 1 -W 3 10.9.0.1")
        return output.contains("1 received") || output.contains("1 packets received")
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

    private fun awaitBlocked(timeoutMs: Long = 45_000): Pair<Boolean, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            last = shell("ping -c 1 -W 3 doubleclick.net")
            if (last.contains("(127.0.0.1)") || last.contains("(0.0.0.0)")) return true to "blocked"
            Thread.sleep(900)
        }
        return false to last.trim()
    }

    /**
     * Imports the config through the real screens: choose VPN with no config, the app asks for one,
     * open the import screen, paste, save, and confirm the endpoint the app read back.
     */
    private fun importConfigThroughTheUi() {
        tapMode("mode_vpn", "VPN")
        val receipt = awaitResponse("toVpn", extra = { exists("open_wireguard") })
        android.util.Log.i("ADSHIELD", "UI RECEIPT import-tap=$receipt")
        assertTrue(
            "the app never offered the import action after VPN was chosen with no config (receipt=$receipt)",
            waitFor("open_wireguard", 20_000)
        )
        assertTrue("the import action could not be tapped", tap("open_wireguard"))
        assertTrue("the import screen never opened", waitFor("screen_wireguard", 20_000))
        assertTrue("the config field was not on the import screen", exists("wg_config_field"))
        rule.onNodeWithTag("wg_config_field").performTextInput(testConfig)
        rule.waitForIdle()
        assertTrue("the save button was not on the import screen", tap("wg_save"))
        assertTrue("the app never confirmed the config was saved", waitFor("wg_saved", 20_000))
        assertTrue(
            "the import screen does not show a stored summary after saving",
            visibleText("الطرف الآخر")
        )
        // Clear the field before the picture: the pasted config must never end up in a screenshot.
        runCatching { rule.onNodeWithTag("wg_config_field").performTextClearance() }
        rule.waitForIdle()
        Thread.sleep(400)
        shot("19-ui-import-saved")
        assertTrue("could not leave the import screen", tap("wg_back"))
        assertTrue("the home screen never came back", waitFor("screen_home", 20_000))
    }

    /** Local protection has to be on and actually blocking before the first switch. */
    private fun ensureLocalBlocking(): String {
        var consent = false
        if (!adDomainBlockedNow()) {
            assertTrue("the start control was not on screen", tap("gauge"))
            consent = acceptSystemConsentIfShown()
        }
        val blocked = awaitBlocked(60_000)
        if (!blocked.first) {
            shot("20-ui-start-failed")
            assertTrue(
                "local protection was not blocking before the first tap on VPN " +
                    "(consentDialog=$consent): ${blocked.second} || ${failureBundle()}",
                false
            )
        }
        return "local=blocking consent=$consent"
    }

    private fun leg(name: String) {
        tapMode("mode_vpn", "VPN")
        val toVpn = awaitResponse("toVpn")
        android.util.Log.i("ADSHIELD", "UI RECEIPT $name toVpn=$toVpn")
        val peer = awaitPeer()
        shot("$name-vpn")
        assertTrue(
            "VPN mode never carried traffic ($name) after the tap was received as $toVpn: peer=${peer.second} || ${failureBundle()}",
            peer.first
        )
        tapMode("mode_local", "local protection")
        val toLocal = awaitResponse("toLocal")
        android.util.Log.i("ADSHIELD", "UI RECEIPT $name toLocal=$toLocal")
        val blocked = awaitBlocked()
        shot("$name-local")
        assertTrue(
            "returning to local protection did not block a fresh query ($name) after the tap was received as $toLocal: ${blocked.second} || ${failureBundle()}",
            blocked.first
        )
        android.util.Log.i("ADSHIELD", "UI LEG $name peer=ok local=blocking toVpn=$toVpn toLocal=$toLocal")
    }

    @Test
    fun modeSelectorSwitchesBothWaysOnAFreshStartAndAfterPriorUse() {
        rule.waitForIdle()
        assertTrue("the home screen never appeared", waitFor("screen_home", 30_000))
        importConfigThroughTheUi()
        ensureLocalBlocking()
        leg("20-ui-mode-fresh")
        leg("21-ui-mode-second")
    }
}

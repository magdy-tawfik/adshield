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
import com.magdytawfik.adshield.vpn.VpnStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

/**
 * Setup only. No mode switch, no tunnel.
 *
 * Two preconditions that the switching tests kept failing on, proven here on their own:
 * 1. the import flow returns to Home with the keyboard gone, before any tap on the selector;
 * 2. the app's own start control takes protection from stopped to RUNNING and a fresh query is
 *    then blocked.
 *
 * Nothing here prints or captures config contents, keys or the endpoint.
 */
@RunWith(AndroidJUnit4::class)
class SetupPreconditionsTest {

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

    private fun tapText(text: String): Boolean {
        val nodes = rule.onAllNodesWithText(text)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        runCatching { nodes[0].performClick() }
        rule.waitForIdle()
        Thread.sleep(700)
        return true
    }

    private fun keyboardShown(): Boolean =
        shell("dumpsys input_method | grep mInputShown").contains("mInputShown=true")

    private fun acceptDialogIfShown(timeoutMs: Long = 8_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.pkg("com.android.vpndialogs"))) {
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
            }
            Thread.sleep(250)
        }
        return false
    }

    private fun awaitRunning(timeoutMs: Long = 45_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING) return true
            Thread.sleep(400)
        }
        return false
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

    private fun shot(name: String) {
        runCatching { device.takeScreenshot(File(context.filesDir, "$name.png")) }
    }

    @Test
    fun importReturnsHomeWithoutKeyboardAndTheStartControlBlocks() {
        rule.waitForIdle()
        Thread.sleep(1500)
        if (!exists("screen_home")) {
            // First launch on a fresh emulator: walk onboarding the way the screenshot test does.
            tapText("التالي")
            tapText("التالي")
            tapText("يلا نبدأ")
        }
        assertTrue("the home screen never appeared", waitFor("screen_home", 30_000))
        android.util.Log.i("ADSHIELD", "SETUP home reached keyboard=${keyboardShown()}")

        // 1. Import through the real screens.
        assertTrue("the VPN half of the selector was not on screen", exists("mode_vpn"))
        rule.onNodeWithTag("mode_vpn").assertIsDisplayed().assertHasClickAction()
        rule.onNodeWithTag("mode_vpn").performClick()
        rule.waitForIdle()
        assertTrue("the import action never appeared", waitFor("open_wireguard", 20_000))
        assertTrue("the import action could not be tapped", tap("open_wireguard"))
        assertTrue("the import screen never opened", waitFor("screen_wireguard", 20_000))
        assertTrue("the config field was not on screen", exists("wg_config_field"))
        rule.onNodeWithTag("wg_config_field").performTextInput(testConfig)
        rule.waitForIdle()
        Thread.sleep(600)
        val imeAfterTyping = keyboardShown()
        android.util.Log.i("ADSHIELD", "SETUP imeAfterTyping=$imeAfterTyping")
        assertTrue("the save button was not on screen", tap("wg_save"))
        assertTrue("the app never confirmed the config was saved", waitFor("wg_saved", 20_000))

        // One back closes the keyboard; the screen has to survive it.
        if (keyboardShown()) {
            device.pressBack()
            device.waitForIdle()
            Thread.sleep(900)
        }
        val imeAfterBack = keyboardShown()
        android.util.Log.i("ADSHIELD", "SETUP imeAfterBack=$imeAfterBack stillOnImportScreen=${exists("screen_wireguard")}")
        assertTrue("the keyboard was still up after one back press", !imeAfterBack)
        assertTrue("the back press left the import screen", exists("screen_wireguard"))

        assertTrue("could not leave the import screen", tap("wg_back"))
        assertTrue("the home screen never came back", waitFor("screen_home", 20_000))
        val imeOnHome = keyboardShown()
        android.util.Log.i("ADSHIELD", "SETUP imeOnHome=$imeOnHome")
        assertTrue("the keyboard was still up on the home screen after the import flow", !imeOnHome)

        // 2. The app's own start control has to take protection to RUNNING, and then block.
        val before = VpnStatus.snapshot.value.state
        if (before != VpnStatus.State.RUNNING) {
            assertTrue("the start control was not on screen", tap("gauge"))
            acceptDialogIfShown()
        }
        val running = awaitRunning()
        assertTrue("protection never reached RUNNING (was $before)", running)
        val blocked = awaitBlocked()
        assertTrue("protection is running but a fresh query was not blocked: ${blocked.second}", blocked.first)
        shot("30-setup-home")
        android.util.Log.i(
            "ADSHIELD",
            "SETUP ok imeAfterTyping=$imeAfterTyping imeAfterBack=$imeAfterBack imeOnHome=$imeOnHome " +
                "before=${before.name} running=$running blocked=${blocked.first}"
        )
    }
}

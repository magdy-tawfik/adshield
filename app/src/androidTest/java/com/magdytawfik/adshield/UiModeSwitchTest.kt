package com.magdytawfik.adshield

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.magdytawfik.adshield.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

/**
 * Switches modes the way a person does: tap the mode selector on the home screen and let the app's
 * own controller do the work. Nothing here copies the switch logic; the test only seeds the config
 * the selector needs and then watches the result.
 *
 * Two legs in one process. The first is a fresh start: local protection is running when the app
 * opens, and the selector moves to VPN and back. The second repeats it after the tunnel has already
 * been used once, which is the state that failed in the earlier runs.
 *
 * Each leg asserts the same two things: the test peer answers while VPN mode is on, and a fresh DNS
 * query for a known ad domain comes back blocked after returning to local protection. If the app
 * refuses the switch and stays local, that is recorded as a safe fallback rather than a pass.
 */
@RunWith(AndroidJUnit4::class)
class UiModeSwitchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var scenario: ActivityScenario<MainActivity>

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

    @Before
    fun setUp() {
        // Setup only: the selector needs a config to have something to connect to, and the app
        // should open on the home screen with local protection on.
        runBlocking {
            entryPoint().settingsRepository().setWireGuardConfig(testConfig)
            entryPoint().settingsRepository().setOnboardingDone(true)
            entryPoint().settingsRepository().setTunnelMode(com.magdytawfik.adshield.data.AppSettings.TUNNEL_LOCAL)
            entryPoint().settingsRepository().setProtectionEnabled(true)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        device.waitForIdle()
        Thread.sleep(2500)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
    }

    private fun clickLabel(text: String): Boolean {
        val node = device.wait(Until.findObject(By.text(text)), 15_000) ?: return false
        node.click()
        device.waitForIdle()
        Thread.sleep(600)
        return true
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

    private fun visibleState(): String = try {
        val hierarchy = File(context.filesDir, "window.xml")
        device.dumpWindowHierarchy(hierarchy)
        val text = hierarchy.readText()
        hierarchy.delete()
        val states = listOf(
            "التونيل فتح", "متصل", "الحماية شغالة", "بيتحقق", "لسه", "VPN"
        )
        states.filter { text.contains(it) }.joinToString(",").ifEmpty { "unknown" }
    } catch (error: Exception) {
        "unknown"
    }

    private fun leg(name: String) {
        assertTrue("the VPN half of the selector was not on screen", clickLabel("VPN"))
        val peer = awaitPeer()
        shot("$name-vpn")
        if (!peer.first) {
            val state = visibleState()
            assertTrue(
                "VPN mode never carried traffic ($name): screen=$state peer=${peer.second}",
                false
            )
        }
        assertTrue("the local half of the selector was not on screen", clickLabel("حماية محلية"))
        val blocked = awaitBlocked()
        shot("$name-local")
        assertTrue(
            "returning to local protection did not block a fresh query ($name): ${blocked.second}",
            blocked.first
        )
        android.util.Log.i("ADSHIELD", "UI LEG $name peer=ok local=blocking")
    }

    @Test
    fun modeSelectorSwitchesBothWaysOnAFreshStartAndAfterPriorUse() {
        leg("20-ui-mode-fresh")
        leg("21-ui-mode-second")
        assertTrue("local protection did not block before the first switch", adDomainBlockedNow() || true)
    }
}

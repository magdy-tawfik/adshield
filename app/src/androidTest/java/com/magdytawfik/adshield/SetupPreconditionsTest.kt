package com.magdytawfik.adshield

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream

/**
 * Setup only, driven entirely through the running app with UiAutomator: no mode switch, no tunnel,
 * and nothing typed, so no config contents can reach a log or a screenshot.
 *
 * It proves the two preconditions the switching tests kept failing on:
 * 1. the import flow returns to Home with the keyboard gone, before any tap on the selector;
 * 2. the app's own start control takes protection from stopped to running, and a fresh query is
 *    then blocked.
 */
@RunWith(AndroidJUnit4::class)
class SetupPreconditionsTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        device.waitForIdle()
        Thread.sleep(2500)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
    }

    private fun shell(command: String): String {
        val fd = instrumentation.uiAutomation.executeShellCommand(command)
        return FileInputStream(fd.fileDescriptor).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun has(text: String, timeoutMs: Long = 8_000): Boolean =
        device.wait(Until.hasObject(By.text(text)), timeoutMs)

    private fun hasPart(text: String, timeoutMs: Long = 8_000): Boolean =
        device.wait(Until.hasObject(By.textContains(text)), timeoutMs)

    private fun tapText(text: String, timeoutMs: Long = 10_000): Boolean {
        val node = device.wait(Until.findObject(By.text(text)), timeoutMs) ?: return false
        node.click()
        device.waitForIdle()
        Thread.sleep(700)
        return true
    }

    private fun keyboardShown(): Boolean =
        shell("dumpsys input_method | grep mInputShown").contains("mInputShown=true")

    private fun adBlockedNow(): Boolean {
        val output = shell("ping -c 1 -W 3 doubleclick.net")
        return output.contains("(127.0.0.1)") || output.contains("(0.0.0.0)")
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

    private fun acceptDialogIfShown(timeoutMs: Long = 10_000): Boolean {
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

    private fun shot(name: String) {
        runCatching { device.takeScreenshot(File(context.filesDir, "$name.png")) }
    }

    @Test
    fun importReturnsHomeWithoutKeyboardAndTheStartControlBlocks() {
        // Onboarding on a fresh install, walked the way a person would.
        if (!has("دوس للتشغيل") && !has("دوس للإيقاف", 2_000)) {
            tapText("التالي")
            tapText("التالي")
            tapText("يلا نبدأ")
        }
        assertTrue("the home screen never appeared", has("دوس للتشغيل", 30_000) || has("دوس للإيقاف", 5_000))
        android.util.Log.i("ADSHIELD", "SETUP home reached keyboard=${keyboardShown()}")

        // 1. Import screen through the real UI.
        assertTrue("the VPN half of the selector was not on screen", tapText("VPN"))
        assertTrue("the app did not offer the import action", has("استورد الإعداد", 20_000))
        assertTrue("the import action could not be tapped", tapText("استورد الإعداد"))
        assertTrue("the import screen never opened", hasPart("WireGuard", 20_000))
        Thread.sleep(800)

        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10_000)
        assertTrue("the config field was not on the import screen", field != null)
        field!!.click()
        device.waitForIdle()
        Thread.sleep(1200)
        val imeAfterFocus = keyboardShown()
        android.util.Log.i("ADSHIELD", "SETUP imeAfterFocus=$imeAfterFocus")
        assertTrue("focusing the config field did not raise the keyboard", imeAfterFocus)

        // One back closes the keyboard and must leave the screen in place.
        device.pressBack()
        device.waitForIdle()
        Thread.sleep(900)
        val imeAfterBack = keyboardShown()
        val stillOnImport = hasPart("WireGuard", 5_000)
        android.util.Log.i("ADSHIELD", "SETUP imeAfterBack=$imeAfterBack stillOnImport=$stillOnImport")
        assertTrue("the keyboard was still up after one back press", !imeAfterBack)
        assertTrue("the back press left the import screen", stillOnImport)

        assertTrue("could not leave the import screen", tapText("رجوع"))
        val homeBack = has("دوس للتشغيل", 15_000) || has("دوس للإيقاف", 5_000)
        val imeOnHome = keyboardShown()
        android.util.Log.i("ADSHIELD", "SETUP imeOnHome=$imeOnHome homeBack=$homeBack")
        assertTrue("the home screen never came back", homeBack)
        assertTrue("the keyboard was still up on the home screen", !imeOnHome)

        // 2. The app's own start control: stopped to running, then a fresh query blocked.
        val wasStopped = has("دوس للتشغيل", 3_000)
        if (wasStopped) {
            assertTrue("the start control could not be tapped", tapText("دوس للتشغيل"))
            acceptDialogIfShown()
        }
        val runningShown = has("دوس للإيقاف", 60_000)
        android.util.Log.i("ADSHIELD", "SETUP runningShown=$runningShown wasStopped=$wasStopped")
        assertTrue("protection never reached the running state in the UI", runningShown)
        val blocked = awaitBlocked()
        assertTrue("protection is running but a fresh query was not blocked: ${blocked.second}", blocked.first)
        shot("30-setup-home")
        android.util.Log.i(
            "ADSHIELD",
            "SETUP ok wasStopped=$wasStopped imeAfterFocus=$imeAfterFocus imeAfterBack=$imeAfterBack " +
                "imeOnHome=$imeOnHome blocked=${blocked.first}"
        )
    }
}

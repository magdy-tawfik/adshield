package com.magdytawfik.adshield

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.di.AppEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks the real app with UiAutomator and saves a full-screen screenshot of every screen.
 *
 * UiAutomator rather than the Compose test API on purpose: these are the pictures the user sees,
 * so they should include the real window, not a detached composition. The statistics are seeded
 * through the real repository first, so the screens show plausible numbers instead of empty states.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        device.waitForIdle()
        Thread.sleep(1500)
    }

    @After
    fun tearDown() {
        runCatching { scenario.close() }
    }

    /** The emulator's launcher ANRs under software rendering; that dialog covers the app. */
    private fun dismissBlockingDialog() {
        // Notification permission prompt (Arabic or English), shown right after onboarding.
        val permissionIds = listOf(
            "com.android.permissioncontroller:id/permission_allow_button",
            "com.android.permissioncontroller:id/permission_allow_foreground_only_button"
        )
        for (id in permissionIds) {
            device.findObject(By.res(id))?.let {
                runCatching { it.click() }
                device.waitForIdle()
                Thread.sleep(400)
            }
        }
        for (label in listOf("سماح", "السماح", "Allow")) {
            device.findObject(By.text(label))?.let {
                runCatching { it.click() }
                device.waitForIdle()
                Thread.sleep(400)
            }
        }
        val anr = device.findObject(By.textContains("isn't responding"))
            ?: device.findObject(By.textContains("لا يستجيب"))
        if (anr != null) {
            val wait = device.findObject(By.text("Wait"))
                ?: device.findObject(By.text("انتظار"))
                ?: device.findObject(By.text("Close app"))
            runCatching { wait?.click() }
            device.waitForIdle()
            Thread.sleep(700)
        }
        device.findObject(By.res("android:id/button1"))?.let {
            runCatching { it.click() }
            device.waitForIdle()
        }
    }

    private fun shot(name: String) {
        dismissBlockingDialog()
        device.waitForIdle()
        Thread.sleep(900)
        val file = File(context.filesDir, "$name.png")
        device.takeScreenshot(file)
        println("ADSHIELD_SHOT $name ${file.length()} bytes")
    }

    private fun clickText(vararg candidates: String, timeout: Long = 8_000): Boolean {
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            dismissBlockingDialog()
            for (candidate in candidates) {
                val node = device.findObject(By.text(candidate))
                if (node != null) {
                    node.click()
                    device.waitForIdle()
                    Thread.sleep(500)
                    return true
                }
            }
            Thread.sleep(300)
        }
        return false
    }

    /**
     * Clicks the bottom navigation item with this label. A web page can contain the same word
     * (Google's footer has "الإعدادات"), so the bottom-most match wins.
     */
    private fun clickBottomNav(vararg labels: String, timeout: Long = 10_000): Boolean {
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            dismissBlockingDialog()
            for (label in labels) {
                val matches = device.findObjects(By.text(label))
                if (matches.isNotEmpty()) {
                    val lowest = matches.maxByOrNull { it.visibleBounds.top }
                    lowest?.click()
                    device.waitForIdle()
                    Thread.sleep(600)
                    return true
                }
            }
            Thread.sleep(300)
        }
        return false
    }

    private fun dismissSystemDialogs() {
        val ids = listOf(
            "com.android.permissioncontroller:id/permission_allow_button",
            "com.android.permissioncontroller:id/permission_allow_foreground_only_button",
            "android:id/button1"
        )
        for (id in ids) {
            device.findObject(By.res(id))?.let {
                it.click()
                device.waitForIdle()
                Thread.sleep(400)
            }
        }
    }

    private fun seedStats() {
        val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)
        val stats: StatsRepository = entryPoint.statsRepository()
        val apps = listOf(
            "com.instagram.android" to 214,
            "com.facebook.katana" to 168,
            "com.zhiliaoapp.musically" to 132,
            "com.spotify.music" to 96,
            "com.twitter.android" to 61
        )
        val hosts = listOf(
            "googleads.g.doubleclick.net",
            "api.applovin.com",
            "unityads.unity3d.com",
            "ads.vungle.com",
            "sdk.ironsrc.com",
            "api.pangle.io",
            "hkg1.mintegral.com",
            "ads.chartboost.com"
        )
        runBlocking {
            for ((pkg, count) in apps) {
                repeat(count) { stats.record(hosts[it % hosts.size], pkg, StatsRepository.Source.VPN, true) }
            }
        }
        Thread.sleep(2500)
    }

    /** Turns protection on through the real consent flow so the shot shows the app working. */
    private fun startProtection() {
        val engine = EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)
            .filterEngine()
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && engine.stats().lists == 0) {
            Thread.sleep(500)
        }
        println("ADSHIELD_TEST lists=${engine.stats().lists} domains=${engine.stats().blockedDomains}")

        val consent = android.net.VpnService.prepare(context)
        if (consent != null) {
            context.startActivity(consent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            val ok = device.wait(Until.findObject(By.res("android:id/button1")), 15_000)
                ?: device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("(?i)ok|allow|موافق|سماح|السماح"))), 5_000)
            runCatching { ok?.click() }
            device.waitForIdle()
            Thread.sleep(1_500)
        }
        context.startForegroundService(
            android.content.Intent(context, com.magdytawfik.adshield.vpn.AdShieldVpnService::class.java)
                .setAction(com.magdytawfik.adshield.vpn.AdShieldVpnService.ACTION_START)
        )
        val runningDeadline = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < runningDeadline &&
            com.magdytawfik.adshield.vpn.VpnStatus.snapshot.value.state != com.magdytawfik.adshield.vpn.VpnStatus.State.RUNNING
        ) {
            Thread.sleep(400)
        }
        println("ADSHIELD_TEST vpn=${com.magdytawfik.adshield.vpn.VpnStatus.snapshot.value.state}")
        Thread.sleep(2_500)
    }

    @Test
    fun captureEveryScreen() {
        shot("01-onboarding")
        clickText("التالي", "Next")
        shot("02-onboarding-2")
        clickText("التالي", "Next")
        shot("03-onboarding-3")
        clickText("يلا نبدأ", "Get started")
        dismissSystemDialogs()

        runCatching { seedStats() }
        runCatching { startProtection() }

        device.waitForIdle()
        Thread.sleep(1200)
        shot("04-home")

        // The mode selector, in both states: local protection selected, then VPN with no config
        // saved, which is the state a new install sees first.
        // Compose test tags are not resource ids, so these are driven by their visible Arabic
        // labels; clicking by resource id silently did nothing and produced duplicate shots.
        clickText("VPN")
        Thread.sleep(1200)
        shot("04b-vpn-mode-no-config")
        clickText("استورد الإعداد", "Import config")
        Thread.sleep(1200)
        shot("04c-wireguard-import")
        runCatching { device.pressBack() }
        device.waitForIdle()
        Thread.sleep(600)
        clickText("حماية محلية", "Local protection")
        Thread.sleep(1200)

        assertTrue("lists tab not found", clickBottomNav("القوائم", "Lists"))
        Thread.sleep(1200)
        shot("05-lists")

        // The trackers group sits below the ad lists; scroll to it so the shot shows it.
        repeat(3) {
            device.swipe(360, 1200, 360, 380, 24)
            device.waitForIdle()
            Thread.sleep(500)
        }
        shot("05b-lists-trackers")

        // Down to the extended group, so the shot shows the threat feed and the big lists with
        // their real counts instead of only the top of the page.
        repeat(7) {
            device.swipe(360, 1200, 360, 380, 20)
            device.waitForIdle()
            Thread.sleep(400)
        }
        shot("05c-lists-extended")

        clickBottomNav("الإحصائيات", "Stats")
        Thread.sleep(1200)
        shot("06-stats")

        clickBottomNav("الإعدادات", "Settings")
        Thread.sleep(1000)
        shot("07-settings")

        // Ask the system to add the Quick Settings tile, confirm its prompt, then open the panel
        // so the screenshot shows the real tile with the real state.
        if (clickText("أضف زر في الإعدادات السريعة", "Add the Quick Settings tile")) {
            Thread.sleep(1500)
            clickText("إضافة", "Add", "إضافة الزر", "Add tile")
            Thread.sleep(1500)
        }
        // The Quick Settings panel is captured from the shell instead: `cmd statusbar` needs
        // shell rights, which an instrumentation test does not have.

        clickBottomNav("الرئيسية", "Home")
        Thread.sleep(1000)
        shot("08-home-after")
    }
}

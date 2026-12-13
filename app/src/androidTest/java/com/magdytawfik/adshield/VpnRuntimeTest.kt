package com.magdytawfik.adshield

import android.content.Intent
import android.net.VpnService
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import com.magdytawfik.adshield.di.AppEntryPoint
import com.magdytawfik.adshield.vpn.AdShieldVpnService
import com.magdytawfik.adshield.vpn.VpnStatus
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Starts the real tunnel on the device so the CI script can query DNS from outside the app and
 * prove that a blocked host comes back as 0.0.0.0. The test then holds the tunnel open long
 * enough for those external checks to run, and asserts the engine really has the lists loaded.
 */
@RunWith(AndroidJUnit4::class)
class VpnRuntimeTest {

    /** The system consent dialog is the one thing appops cannot always bypass; click it. */
    private fun grantVpnConsent(context: android.content.Context) {
        val consent = VpnService.prepare(context) ?: return
        context.startActivity(consent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ok = device.wait(Until.findObject(By.res("android:id/button1")), 12_000)
            ?: device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("(?i)ok|allow|موافق|السماح"))), 5_000)
        ok?.click()
        device.waitForIdle()
        Thread.sleep(1_500)
    }

    @Test
    fun tunnelStartsAndBlocksKnownAdHosts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            AppEntryPoint::class.java
        )

        runBlocking { entryPoint.listRepository().initialize() }
        val engine = entryPoint.filterEngine()
        val stats = engine.stats()
        println("ADSHIELD_TEST lists=${stats.lists} domains=${stats.blockedDomains} rules=${stats.rules}")
        assertTrue("lists did not load", stats.lists > 0)
        assertTrue("no domains compiled", stats.blockedDomains > 1000)

        // Engine-level proof before the tunnel is even up.
        val blockedHosts = listOf(
            "googleads.g.doubleclick.net",
            "ads.vungle.com",
            "api.applovin.com",
            "sdk.ironsrc.com",
            "api.pangle.io"
        )
        for (host in blockedHosts) {
            assertTrue("engine should block $host", engine.isBlocked(host))
        }
        assertTrue(!engine.isBlocked("wikipedia.org"))

        grantVpnConsent(context)
        context.startForegroundService(
            Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_START)
        )

        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && VpnStatus.snapshot.value.state != VpnStatus.State.RUNNING) {
            Thread.sleep(250)
        }
        assertEquals(
            "tunnel did not reach RUNNING",
            VpnStatus.State.RUNNING,
            VpnStatus.snapshot.value.state
        )
        println("ADSHIELD_TEST tunnel running")

        // Hold the tunnel open while the CI script resolves names from the shell.
        Thread.sleep(70_000)
        println("ADSHIELD_TEST queries=${VpnStatus.snapshot.value.queriesTotal} blocked=${VpnStatus.snapshot.value.queriesBlocked}")
    }
}

package com.magdytawfik.adshield

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.magdytawfik.adshield.di.AppEntryPoint
import com.magdytawfik.adshield.vpn.VpnStatus
import com.magdytawfik.adshield.vpn.WireGuardTunnel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream

/**
 * Switching modes has to be proven in both directions, and "the tunnel went down" is not the same
 * question as "ad blocking came back".
 *
 * Phase 1: local protection only, so a known ad domain resolves to loopback and the test peer is
 * unreachable. Phase 2: the tunnel up, which takes the VPN slot, so the peer answers and the local
 * filter is out of the path. Phase 3: switch back the way the app does, stop the tunnel and start
 * the filter, and both facts have to flip back.
 */
@RunWith(AndroidJUnit4::class)
class ModeSwitchTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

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

    /** True when the ad domain comes back as loopback, which is what the DNS filter does. */
    private fun adDomainBlocked(): Boolean {
        val output = shell("ping -c 1 -W 3 doubleclick.net")
        return output.contains("(127.0.0.1)") || output.contains("(0.0.0.0)")
    }

    private fun peerReachable(): Boolean {
        val output = shell("ping -c 1 -W 3 10.9.0.1")
        return output.contains("1 received") || output.contains("1 packets received")
    }

    private fun entryPoint(): AppEntryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)

    private fun startLocal() {
        entryPoint().vpnController().start()
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline &&
            VpnStatus.snapshot.value.state != VpnStatus.State.RUNNING
        ) {
            Thread.sleep(400)
        }
    }

    @Test
    fun switchingBackToLocalRestoresDnsBlocking() = runBlocking {
        startLocal()
        assertTrue("local protection never came up", VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING)
        assertTrue("local filter did not block a known ad domain", adDomainBlocked())
        assertTrue("the test peer was reachable while only the filter ran", !peerReachable())
        println("ADSHIELD_SWITCH phase1 local=blocking peer=unreachable")

        // The app's own order for going to VPN mode: stop the filter first, then bring the tunnel up.
        entryPoint().vpnController().stop()
        assertTrue("the tunnel did not come up", WireGuardTunnel.connect(context, testConfig))
        Thread.sleep(2500)
        assertTrue("the peer was unreachable with the tunnel up", peerReachable())
        assertTrue("the local filter was still in the path while the tunnel was up", !adDomainBlocked())
        println("ADSHIELD_SWITCH phase2 tunnel=up peer=reachable local_filter=out")

        // And back: drop the tunnel, then start the filter again.
        WireGuardTunnel.disconnect()
        startLocal()
        Thread.sleep(1500)
        assertTrue("the peer still answered after switching back", !peerReachable())
        assertTrue("local DNS blocking did not resume after switching back", adDomainBlocked())
        println("ADSHIELD_SWITCH phase3 local=blocking peer=unreachable")
    }
}

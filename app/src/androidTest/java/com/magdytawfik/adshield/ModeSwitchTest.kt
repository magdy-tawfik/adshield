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

    private fun engineDomains(): Int = try {
        entryPoint().filterEngine().stats().blockedDomains
    } catch (error: Exception) {
        -1
    }

    /** One fresh DNS query. Nothing is cached, so a stale answer cannot pass for protection. */
    private fun dnsAnswer(host: String): String = shell("ping -c 1 -W 3 $host")

    private fun answerIsBlocked(output: String): Boolean =
        output.contains("(127.0.0.1)") || output.contains("(0.0.0.0)")

    private fun adDomainBlockedNow(): Boolean = answerIsBlocked(dnsAnswer("doubleclick.net"))

    /**
     * Waits, bounded, for a settled state: the engine must report rules loaded and a fresh query
     * must come back as loopback. The tunnel reports RUNNING before the compiled lists finish
     * building, so a single immediate query measures that gap rather than the protection.
     */
    private fun awaitBlocking(timeoutMs: Long = 25_000): Pair<Boolean, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            val domains = engineDomains()
            if (domains > 0) {
                last = dnsAnswer("doubleclick.net")
                if (answerIsBlocked(last)) return true to "domains=$domains"
            }
            Thread.sleep(500)
        }
        return false to "domains=${engineDomains()} lastAnswer=${last.trim()}"
    }

    private fun peerReachable(): Boolean {
        val output = shell("ping -c 1 -W 3 10.9.0.1")
        return output.contains("1 received") || output.contains("1 packets received")
    }

    /** Waits, bounded, for the peer to answer through the tunnel instead of assuming a sleep. */
    private fun awaitPeer(timeoutMs: Long = 25_000): Pair<Boolean, String> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            last = shell("ping -c 1 -W 3 10.9.0.1")
            if (last.contains("1 received") || last.contains("1 packets received")) {
                return true to "ok"
            }
            Thread.sleep(700)
        }
        return false to "wg=${WireGuardTunnel.diagnostics()} last=${last.trim()}"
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

    /**
     * Everything a failure report needs, printed before every assertion so the log carries the
     * state instead of just the assertion text. If the local filter fails to start here, these
     * lines say whether the WireGuard side still held the slot, whether the system wanted consent,
     * or whether the filter errored on its own.
     */
    private fun dumpState(tag: String) {
        val vpn = entryPoint().vpnController()
        android.util.Log.i(
            "ADSHIELD",
            "STATE $tag local=${VpnStatus.snapshot.value.state} " +
                "localMsg=${VpnStatus.snapshot.value.message} " +
                "wg=${WireGuardTunnel.diagnostics()} prepare=${vpn.consentIntent() != null}"
        )
    }

    @Test
    fun switchingBackToLocalRestoresDnsBlocking(): Unit = runBlocking {
        // Inter-test cleanup, kept separate from the transition under test: if another test left
        // something running, that is recorded as cleanup and not as the app's behaviour.
        val vpn = entryPoint().vpnController()
        if (VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING ||
            WireGuardTunnel.snapshot.value.state == WireGuardTunnel.State.UP
        ) {
            android.util.Log.i("ADSHIELD", "CLEANUP something was still running before the test")
            vpn.stop()
            vpn.awaitStopped()
            WireGuardTunnel.disconnect()
            WireGuardTunnel.awaitDown()
        }
        // The app loads the lists from RootViewModel the moment MainActivity starts. This test
        // drives the service directly, so it has to do the same first; without it the engine is
        // empty and the failure reads like a blocking bug when it is a missing setup step.
        entryPoint().listRepository().initialize()
        dumpState("start")
        startLocal()
        dumpState("after-local-start")
        assertTrue("local protection never came up: local=${VpnStatus.snapshot.value.state} msg=${VpnStatus.snapshot.value.message} ${WireGuardTunnel.diagnostics()} prepare=${entryPoint().vpnController().consentIntent() != null}", VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING)
        val firstCheck = awaitBlocking()
        assertTrue("local filter did not block a known ad domain: ${firstCheck.second}", firstCheck.first)
        assertTrue("the test peer was reachable while only the filter ran", !peerReachable())
        android.util.Log.i("ADSHIELD", "SWITCH phase1 local=blocking peer=unreachable")

        // The app's own order for going to VPN mode: stop the filter first, then bring the tunnel up.
        vpn.stop()
        vpn.awaitStopped()
        assertTrue("the tunnel did not come up", WireGuardTunnel.connect(context, testConfig))
        // Recorded at the moment of connect: whether a VPN network was still present, which is the
        // difference the peer-side comparison turned up. It says nothing about who owns it.
        val vpnNetworkAtConnect = vpn.anyVpnActive()
        android.util.Log.i("ADSHIELD", "SWITCH phase2 connect vpnNetwork=$vpnNetworkAtConnect")
        val peerUp = awaitPeer()
        assertTrue(
            "the peer was unreachable with the tunnel up (vpnNetworkAtConnect=$vpnNetworkAtConnect): ${peerUp.second}",
            peerUp.first
        )
        // The peer answering is the traffic. This is the backend's own byte counter agreeing with
        // it, so "up" alone can never pass for a working tunnel.
        assertTrue(
            "the peer answered but the tunnel reports no received bytes: ${WireGuardTunnel.diagnostics()}",
            WireGuardTunnel.traffic() == WireGuardTunnel.Traffic.FLOWING
        )
        assertTrue("the local filter was still in the path while the tunnel was up", !adDomainBlockedNow())
        android.util.Log.i("ADSHIELD", "SWITCH phase2 tunnel=up peer=reachable local_filter=out")

        // And back: drop the tunnel, wait for it to release the slot, then start the filter again.
        WireGuardTunnel.disconnect()
        assertTrue("the tunnel never released the slot", WireGuardTunnel.awaitDown())
        dumpState("after-tunnel-down")
        startLocal()
        dumpState("after-switch-back")
        Thread.sleep(1500)
        assertTrue("the peer still answered after switching back", !peerReachable())
        val backCheck = awaitBlocking()
        assertTrue("local DNS blocking did not resume after switching back: ${backCheck.second}", backCheck.first)
        android.util.Log.i("ADSHIELD", "SWITCH phase3 local=blocking peer=unreachable")
        Unit
    }
}

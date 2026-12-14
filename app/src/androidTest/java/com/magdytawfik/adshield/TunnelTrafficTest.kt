package com.magdytawfik.adshield

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.magdytawfik.adshield.vpn.WireGuardTunnel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream

/**
 * Proves the tunnel carries traffic, not just that an interface came up.
 *
 * The peer is the disposable userspace WireGuard server the CI script starts on the runner
 * (ci/wgpeer): it owns 10.9.0.1 inside its own netstack and nothing else. The checks run as the
 * shell user through UiAutomation, a different UID from the app, so the packets really have to go
 * through the tunnel: while it is up the address answers, and after it is disconnected it stops.
 * The keys are fixed synthetic values that exist only on the test runner.
 */
@RunWith(AndroidJUnit4::class)
class TunnelTrafficTest {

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

    private fun peerAnswers(): Boolean {
        val output = shell("ping -c 1 -W 3 10.9.0.1")
        return output.contains("1 received") || output.contains("1 packets received")
    }

    @Test
    fun trafficFlowsThroughTheTunnelAndStopsWhenItIsDisconnected() = runBlocking {
        assertTrue("the peer must not be reachable before the tunnel is up", !peerAnswers())

        val up = WireGuardTunnel.connect(context, testConfig)
        assertTrue("the tunnel did not come up: ${WireGuardTunnel.snapshot.value.message}", up)
        Thread.sleep(2000)

        assertTrue("no traffic reached the peer through the tunnel", peerAnswers())
        println("ADSHIELD_TUNNEL traffic=ok state=${WireGuardTunnel.snapshot.value.state}")

        WireGuardTunnel.disconnect()
        Thread.sleep(1500)
        assertTrue("traffic still reached the peer after disconnecting", !peerAnswers())
        println("ADSHIELD_TUNNEL disconnect=clean")
    }
}

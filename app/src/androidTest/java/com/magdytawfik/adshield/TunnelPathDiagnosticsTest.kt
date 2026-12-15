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
 * One controlled comparison, diagnostic only. No product behaviour is exercised here beyond
 * starting and stopping what the app already starts and stops.
 *
 * Case "clean": the tunnel comes up in a fresh process with nothing else having taken the VPN slot.
 * Case "transition": local protection starts, stops the way the app stops it, and then the same
 * tunnel comes up against the same peer.
 *
 * Both cases print the client's transmitted and received byte counts plus whether the peer
 * answered, and the runner writes a marker into the peer's own log before each case. Together
 * those say whether the peer saw WireGuard datagrams at all, which is the question that separates
 * "the tunnel never sent anything" from "the peer never answered".
 */
@RunWith(AndroidJUnit4::class)
class TunnelPathDiagnosticsTest {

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

    /** Pings the peer, bounded, and records the client counters and the VPN network state. */
    private fun probe(case: String, timeoutMs: Long = 20_000): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        var answered = false
        var last = ""
        while (System.currentTimeMillis() < deadline) {
            last = shell("ping -c 1 -W 3 10.9.0.1")
            if (last.contains("1 received") || last.contains("1 packets received")) {
                answered = true
                break
            }
            Thread.sleep(700)
        }
        val vpnNetwork = runCatching { entryPoint().vpnController().anyVpnActive() }.getOrNull()
        val line = "CASE=$case answered=$answered ${WireGuardTunnel.diagnostics()} vpnNetwork=$vpnNetwork"
        android.util.Log.i("ADSHIELD", "PATH $line")
        println("ADSHIELD_PATH $line")
        return line
    }

    @Test
    fun cleanStart(): Unit = runBlocking {
        entryPoint().listRepository().initialize()
        val up = WireGuardTunnel.connect(context, testConfig)
        assertTrue("the tunnel did not come up in the clean case: ${WireGuardTunnel.snapshot.value.message}", up)
        val line = probe("clean")
        WireGuardTunnel.disconnect()
        WireGuardTunnel.awaitDown()
        assertTrue("no traffic through the tunnel in the clean case: $line", line.contains("answered=true"))
    }

    @Test
    fun afterLocalFilter(): Unit = runBlocking {
        entryPoint().listRepository().initialize()
        startLocal()
        val localState = "local=${VpnStatus.snapshot.value.state}"
        assertTrue(
            "local protection never came up before the transition: $localState",
            VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING
        )
        entryPoint().vpnController().stop()
        entryPoint().vpnController().awaitStopped()
        val up = WireGuardTunnel.connect(context, testConfig)
        assertTrue(
            "the tunnel did not come up after the local filter: ${WireGuardTunnel.snapshot.value.message}",
            up
        )
        val line = probe("transition")
        WireGuardTunnel.disconnect()
        WireGuardTunnel.awaitDown()
        assertTrue("no traffic through the tunnel after the local filter ($localState): $line", line.contains("answered=true"))
    }
}

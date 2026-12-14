package com.magdytawfik.adshield

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.magdytawfik.adshield.vpn.WireGuardTunnel
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on the device because the WireGuard library decodes keys with android.util.Base64, which
 * does not exist on the JVM unit-test classpath. The keys here are a placeholder base64 of zeros
 * and a placeholder peer key: enough for the parser, worthless on a network.
 */
@RunWith(AndroidJUnit4::class)
class WireGuardConfigTest {

    // Synthetic, non-zero, and the same pair the tunnel traffic test uses. An all-zero private key
    // is not a usable X25519 key and the parser rejects it, which is what the first version of this
    // test got wrong: the fixture was invalid, not the app.
    private val placeholderKey = "ERERERERERERERERERERERERERERERERERERERERERE="
    private val placeholderPeer = "D6poTtKIZ7l/Smot7l34zpdOdrcBjj8iocTPJnhXDyA="

    private val goodConfig = """
        [Interface]
        PrivateKey = $placeholderKey
        Address = 10.9.0.2/32
        DNS = 1.1.1.1
        MTU = 1280

        [Peer]
        PublicKey = $placeholderPeer
        AllowedIPs = 0.0.0.0/0, ::/0
        Endpoint = 198.51.100.7:51820
    """.trimIndent()

    @Test
    fun aWellFormedConfigIsAccepted() {
        val reason = WireGuardTunnel.validate(goodConfig)
        println("ADSHIELD_WG_VALIDATE reason=$reason")
        assertNull("a well formed config must be accepted, got: $reason", reason)
    }

    @Test
    fun garbageIsRefused() {
        val text = WireGuardTunnel.validate("hello, this is not a config")
        val empty = WireGuardTunnel.validate("   ")
        println("ADSHIELD_WG_GARBAGE reason=$text empty=$empty")
        assertNotNull(text)
        assertNotNull(empty)
    }

    @Test
    fun theSummaryShowsTheEndpointAndNeverAKey() {
        val summary = WireGuardTunnel.summarize(goodConfig)
        assertNotNull(summary)
        assertTrue("summary should name the endpoint", summary!!.contains("198.51.100.7"))
        assertTrue("summary must not leak the private key", !summary.contains(placeholderKey))
        assertTrue("summary must not leak the peer key", !summary.contains(placeholderPeer))
    }
}

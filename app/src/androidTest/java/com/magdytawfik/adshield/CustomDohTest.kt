package com.magdytawfik.adshield

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.vpn.DohValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A custom DoH endpoint is only saved if it answers a real DNS query. These tests point the
 * validator at a working endpoint, at a plain-HTTP URL, and at an HTTPS URL that serves a web page
 * instead of DNS, and check that only the first one is accepted.
 */
@RunWith(AndroidJUnit4::class)
class CustomDohTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun rejectsUrlsThatAreNotHttps() {
        val result = DohValidator.check("http://cloudflare-dns.com/dns-query")
        assertTrue("plain HTTP must be refused", result is DohValidator.Result.Failed)
        val reason = (result as DohValidator.Result.Failed).reason
        println("ADSHIELD_TEST plain-http rejected: $reason")
    }

    @Test
    fun rejectsAnHttpsPageThatIsNotADnsEndpoint() {
        val result = DohValidator.check("https://example.com/")
        assertTrue("an HTML page must not pass as a DoH endpoint", result is DohValidator.Result.Failed)
        println("ADSHIELD_TEST html-endpoint rejected: ${(result as DohValidator.Result.Failed).reason}")
    }

    @Test
    fun acceptsAWorkingEndpointAndStoresItsAddress() {
        val result = DohValidator.check("https://cloudflare-dns.com/dns-query")
        assertTrue(
            "a real DoH endpoint must be accepted, got: $result",
            result is DohValidator.Result.Ok
        )
        val ok = result as DohValidator.Result.Ok
        assertTrue("it should report how long the check took", ok.millis >= 0)
        assertTrue("it should resolve the endpoint host for the bootstrap", ok.addresses.isNotEmpty())
        println("ADSHIELD_TEST doh ok host=${ok.host} addrs=${ok.addresses} ${ok.millis}ms")

        // And the settings it saves are the ones the resolver will read.
        val settings = SettingsRepository(context, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        runBlocking {
            settings.setCustomDohUrl(ok.endpoint)
            settings.setCustomDohAddresses(ok.addresses.joinToString(","))
            Thread.sleep(400)
        }
        assertEquals(ok.endpoint, settings.current.customDohUrl)
        assertTrue(settings.current.customDohAddresses.contains(ok.addresses.first()))
        println("ADSHIELD_TEST saved url=${settings.current.customDohUrl}")

        // Leave the app on the default endpoint so later tests are not affected by this one.
        runBlocking {
            settings.setCustomDohUrl("")
            settings.setCustomDohAddresses("")
        }
    }
}

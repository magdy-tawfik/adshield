package com.magdytawfik.adshield

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.magdytawfik.adshield.vpn.ProtectionControl
import com.magdytawfik.adshield.widget.AdShieldWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The home-screen widget is a RemoteViews object the launcher inflates, so this test inflates that
 * exact object, reads the text a person would see, and draws it to a PNG as evidence. It also
 * drives the widget's own toggle broadcast, which is what a tap sends.
 */
@RunWith(AndroidJUnit4::class)
class QuickToggleTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun inflate(views: android.widget.RemoteViews): View {
        val parent = FrameLayout(context)
        val view = views.apply(context, parent)
        val width = (300 * context.resources.displayMetrics.density).toInt()
        val height = (80 * context.resources.displayMetrics.density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        return view
    }

    private fun stateText(view: View): String =
        (view.findViewById<TextView>(R.id.widget_state))?.text?.toString().orEmpty()

    private fun save(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(context.filesDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("ADSHIELD_SHOT $name ${file.length()} bytes")
    }

    private fun waitFor(condition: () -> Boolean, timeoutMs: Long = 20_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(250)
        }
        return false
    }

    @Test
    fun widgetShowsTheStateAndItsTapTogglesProtection() {
        // Off state first: stop through the same control the widget uses.
        ProtectionControl.stop(context)
        assertTrue("protection should be off", waitFor({ !ProtectionControl.isOn() }, 10_000))

        val offView = inflate(AdShieldWidgetProvider.buildViews(context))
        assertEquals(context.getString(R.string.widget_off), stateText(offView))
        save(offView, "10-widget-off")

        // A tap on the widget sends this broadcast to the provider.
        context.sendBroadcast(
            Intent(context, AdShieldWidgetProvider::class.java)
                .setAction(AdShieldWidgetProvider.ACTION_TOGGLE)
        )
        assertTrue(
            "the widget's own tap should turn protection on",
            waitFor({ ProtectionControl.isOn() }, 30_000)
        )
        assertTrue(
            "the tunnel should reach RUNNING",
            waitFor({ com.magdytawfik.adshield.vpn.VpnStatus.snapshot.value.state == com.magdytawfik.adshield.vpn.VpnStatus.State.RUNNING }, 30_000)
        )

        val onView = inflate(AdShieldWidgetProvider.buildViews(context))
        assertEquals(context.getString(R.string.widget_on), stateText(onView))
        save(onView, "10-widget-on")

        // And the same tap turns it back off, so the widget is not one-way.
        context.sendBroadcast(
            Intent(context, AdShieldWidgetProvider::class.java)
                .setAction(AdShieldWidgetProvider.ACTION_TOGGLE)
        )
        assertTrue(
            "a second tap should turn protection off again",
            waitFor({ !ProtectionControl.isOn() }, 20_000)
        )
        assertFalse(ProtectionControl.isOn())
    }

    @Test
    fun theQuickSettingsTileIsDeclaredAndBound() {
        val pm = context.packageManager
        val services = pm.queryIntentServices(
            Intent("android.service.quicksettings.action.QS_TILE").setPackage(context.packageName),
            0
        )
        val names = services.mapNotNull { it.serviceInfo?.name }
        assertTrue(
            "no Quick Settings tile service is declared: $names",
            names.any { it.contains("AdShieldTileService") }
        )
        val info = services.first { it.serviceInfo.name.contains("AdShieldTileService") }
        assertEquals(
            "the tile service must require the system binding permission",
            "android.permission.BIND_QUICK_SETTINGS_TILE",
            info.serviceInfo.permission
        )
        println("ADSHIELD_TEST tile=${info.serviceInfo.name} permission=${info.serviceInfo.permission}")
    }

    @Test
    fun theWidgetProviderIsRegisteredForUpdates() {
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val provider = android.content.ComponentName(context, AdShieldWidgetProvider::class.java)
        // Asking for the ids also proves the provider component resolves from the manifest.
        val ids = manager.getAppWidgetIds(provider)
        println("ADSHIELD_TEST widgetIds=${ids.size}")
        val receivers = context.packageManager.queryBroadcastReceivers(
            Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName),
            0
        )
        assertTrue(
            "the widget provider is not registered",
            receivers.any { it.activityInfo?.name?.contains("AdShieldWidgetProvider") == true }
        )
    }
}

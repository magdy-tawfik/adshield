package com.magdytawfik.adshield.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.magdytawfik.adshield.MainActivity
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.vpn.ProtectionControl

/**
 * The home-screen switch. It shows the current state and toggles protection on tap, without
 * opening the app; tapping the state line opens the app.
 */
class AdShieldWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            manager.updateAppWidget(id, buildViews(context))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE -> {
                ProtectionControl.toggle(context)
                refreshAll(context)
            }
            ProtectionControl.ACTION_STATE_CHANGED -> refreshAll(context)
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_TOGGLE = "com.magdytawfik.adshield.action.WIDGET_TOGGLE"

        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, AdShieldWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val views = buildViews(context)
                for (id in ids) manager.updateAppWidget(id, views)
            }
        }

        /** The real RemoteViews the launcher shows; the test renders this exact object. */
        fun buildViews(context: Context): RemoteViews {
            val on = ProtectionControl.isOn()
            val views = RemoteViews(context.packageName, R.layout.widget_protection)
            views.setTextViewText(
                R.id.widget_state,
                context.getString(if (on) R.string.widget_on else R.string.widget_off)
            )
            views.setTextViewText(
                R.id.widget_hint,
                context.getString(if (on) R.string.widget_hint_on else R.string.widget_hint_off)
            )
            views.setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (on) R.drawable.widget_bg_on else R.drawable.widget_bg_off
            )
            // An ImageView, not a plain View: RemoteViews only inflates a whitelist of classes
            // and android.view.View is not on it, which the emulator test caught as an
            // InflateException that would have hit the launcher too.
            views.setImageViewResource(
                R.id.widget_dot,
                if (on) R.drawable.widget_dot_on else R.drawable.widget_dot_off
            )

            val toggle = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, AdShieldWidgetProvider::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_toggle, toggle)

            val open = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_state, open)
            return views
        }
    }
}

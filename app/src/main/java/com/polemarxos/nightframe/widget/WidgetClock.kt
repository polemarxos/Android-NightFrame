package com.polemarxos.nightframe.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId

/**
 * Keeps the widgets right when the background scheduler is held back (Xiaomi/HyperOS and other battery savers):
 * an alarm just after midnight (so "tomorrow" becomes "today"), and a refresh after a restart, an app update
 * or a change of time or time zone. The launcher's own half-hourly update (updatePeriodMillis) adds a third way.
 */
class WidgetClock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                Widgets.updateAll(context)
                WidgetStyles.scheduleRefresh(context)
            } catch (_: Exception) {
            } finally { pending.finish() }
        }.start()
    }

    companion object {
        /** Sets the alarm for one minute past the next midnight (inexact is fine; it may run while the phone dozes). */
        fun scheduleMidnight(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val zone = ZoneId.systemDefault()
            val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).plusMinutes(1).toInstant().toEpochMilli()
            val pi = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, WidgetClock::class.java).setAction("com.polemarxos.nightframe.MIDNIGHT"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
        }

        /** True when the phone's battery saver may hold back background refreshes. */
        fun restricted(ctx: Context): Boolean =
            ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == false

        val isXiaomi: Boolean get() = Build.MANUFACTURER.equals("Xiaomi", true) || Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

        /** Asks to let NightFrame run without battery restrictions. */
        fun openBatterySetting(ctx: Context) {
            val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
            val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            for (i in listOf(ask, list, appDetails(ctx))) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }

        /** Xiaomi's Autostart list, where NightFrame must be switched on for background refreshes. */
        fun openAutostart(ctx: Context) {
            val miui = Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            for (i in listOf(miui, appDetails(ctx))) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }

        private fun appDetails(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    }
}

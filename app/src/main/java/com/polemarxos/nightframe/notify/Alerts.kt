package com.polemarxos.nightframe.notify

import com.polemarxos.nightframe.i18n.tr
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.polemarxos.nightframe.R
import com.polemarxos.nightframe.astro.Eclipses
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Scoring
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.SkyEvents
import com.polemarxos.nightframe.astro.SunDay
import com.polemarxos.nightframe.astro.Visibility
import com.polemarxos.nightframe.data.Forecast
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.ui.MainActivity
import com.polemarxos.nightframe.widget.Widgets
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** One reminder to post at [at]. */
data class Planned(val key: String, val at: Long, val kind: String, val title: String, val text: String, val tab: String)

object Alerts {
    const val CHANNEL = "alerts"
    private const val PLANNER = "nightframe-planner"

    /** Runs the planner now and every 6 hours (it also refreshes the widgets). */
    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork(PLANNER, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<PlannerWorker>(6, TimeUnit.HOURS).build())
        wm.enqueueUniqueWork("$PLANNER-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<PlannerWorker>().build())
    }

    /** Every reminder due in the next 30 hours (pure, testable apart from the forecast). */
    fun plan(p: Prefs, now: Long, zone: ZoneId): List<Planned> {
        val place = p.place ?: return emptyList()
        val until = now + 30 * 3_600_000L
        val lead = p.leadMinutes * 60_000L
        val today = LocalDate.now(zone)
        val out = mutableListOf<Planned>()
        if (p.notifyGoodNight) {
            for (d in listOf(today, today.plusDays(1))) {
                val at = d.atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
                // Opened after 16:00: check tonight right away (until 21:00)
                val whenMs = if (at < now && d == today && now < d.atTime(21, 0).atZone(zone).toInstant().toEpochMilli()) now + 60_000 else at
                if (whenMs in now until until) out += Planned("good-$d", whenMs, "good", "", d.toString(), "Tonight")
            }
        }
        if (p.notifyFullMoon) {
            MoonCalc.phases(now - 2 * 86_400_000L, 6, zone).filter { it.quarter == Quarter.Full }.forEach { full ->
                val rise = MoonCalc.events(place, full.ms - 30 * 3_600_000L, full.ms + 30 * 3_600_000L)
                    .filter { it.rise }.minByOrNull { kotlin.math.abs(it.ms - full.ms) } ?: return@forEach
                val at = rise.ms - lead
                if (at in now until until) out += Planned("fullrise-${full.ms / 60_000}", at, "plain",
                    tr("{0} rises at {1}", full.title, hm(rise.ms, zone)),
                    tr("Look {0} ({1}°). It's most striking low over the horizon, in the first 20 minutes.", Sky.compass(rise.az), rise.az.toInt()), "Moon")
            }
        }
        if (p.notifyEclipse) {
            Eclipses.all(now - 86_400_000L, 1, place).filter { it.visibility != Visibility.None }.forEach { e ->
                val start = e.partialStart ?: e.penumbralStart ?: e.peak
                val dayBefore = Sky.localDate(start, zone).minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
                if (dayBefore in now until until) out += Planned("ecl1-${e.peak / 60_000}", dayBefore, "plain",
                    tr("Tomorrow: {0}", e.title), tr("{0}. Starts {1}, maximum {2}.", e.localSummary, hm(start, zone), hm(e.localPeak, zone)), "Events")
                val hour = start - 3_600_000L
                if (hour in now until until) out += Planned("ecl2-${e.peak / 60_000}", hour, "plain",
                    tr("{0} in one hour", e.title), tr("{0}. Maximum at {1}.", e.localSummary, hm(e.localPeak, zone)) +
                        if (e.solar) " " + tr("Never look at the Sun without eclipse glasses.") else "", "Events")
            }
        }
        if (p.notifyMeteors) {
            SkyEvents.showerPeaks(now - 2 * 86_400_000L, 5, place).forEach { s ->
                val evening = Sky.localDate(s.peak - 6 * 3_600_000L, zone).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
                if (evening in now until until) out += Planned("meteor-${s.shower.en}-${Sky.localDate(s.peak, zone).year}", evening, "plain",
                    tr("{0} peak tonight", s.shower.name), tr("About {0} meteors per hour from here", s.expected) +
                        (s.bestMs?.let { tr(", best around {0}", hm(it, zone)) } ?: "") + ". " + tr("Moon {0}% lit.", (s.moonIllumination * 100).toInt()), "Events")
            }
        }
        if (p.notifyGolden) {
            for (d in listOf(today, today.plusDays(1))) {
                val sd = SunDay.of(d, zone, place)
                val g = sd.eveningGolden.start ?: continue
                val at = g - lead
                if (at in now until until) out += Planned("golden-$d", at, "plain", tr("Golden hour at {0}", hm(g, zone)),
                    tr("Golden light until {0}, then blue hour until {1}. Sunset {2}.", hm(sd.eveningGolden.end ?: g, zone), hm(sd.eveningBlue.end ?: g, zone), hm(sd.sunset ?: g, zone)), "Tonight")
            }
        }
        return out
    }

    fun hm(ms: Long, zone: ZoneId): String = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { String.format(java.util.Locale.US, "%02d:%02d", it.hour, it.minute) }

    fun post(ctx: Context, id: Int, title: String, text: String, tab: String) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Sky alerts"), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr("Good nights, full moon rises, eclipses, meteor showers and golden hour")
        })
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
    }
}

/** Plans the reminders of the next 30 hours and refreshes the widgets. */
class PlannerWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Widgets.updateAll(ctx)
        val now = System.currentTimeMillis()
        val wm = WorkManager.getInstance(ctx)
        for (p in Alerts.plan(Prefs(ctx), now, ZoneId.systemDefault())) {
            val req = OneTimeWorkRequestBuilder<AlertWorker>()
                .setInitialDelay((p.at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf("key" to p.key, "kind" to p.kind, "title" to p.title, "text" to p.text, "tab" to p.tab))
                .build()
            wm.enqueueUniqueWork("alert-${p.key}", ExistingWorkPolicy.KEEP, req)
        }
        return Result.success()
    }
}

/** Posts one reminder; the "good night" one first checks the forecast. */
class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val d = inputData
        val key = d.getString("key") ?: return Result.success()
        val prefs = Prefs(ctx)
        val id = key.hashCode()
        when (d.getString("kind")) {
            "good" -> {
                if (!prefs.notifyGoodNight) return Result.success()
                val place = prefs.place ?: return Result.success()
                val zone = ZoneId.systemDefault()
                val date = LocalDate.parse(d.getString("text"))
                val clouds = Forecast.get(ctx, place) ?: return Result.success()
                val s = Scoring.night(date, zone, place, clouds)
                if (!s.withClouds || s.score < prefs.goodScore) return Result.success()
                val core = MilkyWay.night(date, zone, place)
                val extra = if (core.moonFree.ok) " " + tr("Milky Way core {0}–{1}, {2}.", Alerts.hm(core.moonFree.start!!, zone), Alerts.hm(core.moonFree.end!!, zone), Sky.compass(core.bestAz)) else ""
                Alerts.post(ctx, id, tr("Tonight looks great: {0}/100", s.score),
                    tr("{0}: {1}% clouds in the dark hours", s.label, s.avgCloud ?: 0) + (s.bestMs?.let { tr(", best around {0}", Alerts.hm(it, zone)) } ?: "") + "." + extra, "Tonight")
            }
            else -> Alerts.post(ctx, id, d.getString("title") ?: "NightFrame", d.getString("text") ?: "", d.getString("tab") ?: "Tonight")
        }
        return Result.success()
    }
}

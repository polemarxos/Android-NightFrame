package com.polemarxos.nightframe.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.widget.RemoteViews
import com.polemarxos.nightframe.R
import com.polemarxos.nightframe.astro.Eclipses
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Scoring
import com.polemarxos.nightframe.astro.Visibility
import com.polemarxos.nightframe.data.Forecast
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sqrt

/** What the widgets show, worked out once. */
data class WidgetData(
    val phaseAngle: Double,
    val phaseName: String,
    val percent: Int,
    val south: Boolean,
    val nextFull: String,
    val eclipse: String,
    val milkyWay: String,
    val score: String?,
    val place: String,
)

object Widgets {
    fun data(ctx: Context): WidgetData? {
        val prefs = Prefs(ctx)
        val place = prefs.place ?: return null
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val m = MoonCalc.now(now, place)
        val full = MoonCalc.phases(now, 40, zone).firstOrNull { it.quarter == Quarter.Full }
        val day = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(day)
        fun inDays(ms: Long): String {
            val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(zone), Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())
            return when (days) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $days days" }
        }
        val e = Eclipses.all(now - 6 * 3_600_000L, 3, place).firstOrNull { it.visibility != Visibility.None && (it.partialEnd ?: it.penumbralEnd ?: it.peak) > now }
        val core = MilkyWay.night(LocalDate.now(zone), zone, place, stepMin = 10)
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        fun t(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).format(hm) } ?: "—"
        val clouds = Forecast.cached(ctx, place)
        val score = clouds?.let { Scoring.night(LocalDate.now(zone), zone, place, it) }?.takeIf { it.withClouds }
        return WidgetData(
            m.phaseAngle, m.phaseName, m.percent, place.lat < 0,
            full?.let { "${if (it.supermoon) "Supermoon" else "Full moon"} ${d(it.ms)} · ${inDays(it.ms)}" } ?: "",
            e?.let { "${it.title.substringBefore(" · ")} · ${d(it.peak)}" } ?: "No eclipse visible here in 3 years",
            when {
                core.moonFree.ok -> "Milky Way ${t(core.moonFree.start)}–${t(core.moonFree.end)}"
                core.visible -> "Milky Way ${t(core.window.start)}–${t(core.window.end)} (moon up)"
                else -> "Milky Way not visible tonight"
            },
            score?.let { "Tonight ${it.score}/100 · ${it.label}" },
            place.name,
        )
    }

    /** The Moon drawn as lit tonight. */
    fun moonBitmap(px: Int, phaseAngle: Double, south: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = px / 2f * 0.92f
        val cx = px / 2f; val cy = px / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFF4A5068.toInt(); c.drawCircle(cx, cy, r, paint)
        val a = Math.toRadians(((phaseAngle % 360) + 360) % 360)
        val k = cos(a).toFloat()
        val right = (a < Math.PI) != south
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val y = -r + 2 * r * i / steps; val x = sqrt((r * r - y * y).coerceAtLeast(0f)) * if (right) 1 else -1
            if (i == 0) path.moveTo(cx + x, cy + y) else path.lineTo(cx + x, cy + y)
        }
        for (i in steps downTo 0) {
            val y = -r + 2 * r * i / steps; val x = sqrt((r * r - y * y).coerceAtLeast(0f)) * k * if (right) 1 else -1
            path.lineTo(cx + x, cy + y)
        }
        path.close()
        paint.color = 0xFFEDEAE0.toInt(); c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, r * 0.05f); paint.color = 0xFF8A90A6.toInt()
        c.drawCircle(cx, cy, r, paint)
        return bmp
    }

    private fun open(ctx: Context, tab: String, code: Int) = PendingIntent.getActivity(ctx, code,
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun moonViews(ctx: Context, d: WidgetData?): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_moon).apply {
        if (d == null) { setTextViewText(R.id.w_phase, "Open NightFrame"); setTextViewText(R.id.w_pct, "to set your location"); setTextViewText(R.id.w_next, "") }
        else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(240, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, d.phaseName)
            setTextViewText(R.id.w_pct, "${d.percent}% lit")
            setTextViewText(R.id.w_next, d.nextFull)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Moon", 31))
    }

    fun skyViews(ctx: Context, d: WidgetData?): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_sky).apply {
        if (d == null) { setTextViewText(R.id.w_phase, "Open NightFrame to set your location"); listOf(R.id.w_full, R.id.w_eclipse, R.id.w_mw, R.id.w_score).forEach { setTextViewText(it, "") } }
        else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(200, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, "${d.phaseName} · ${d.percent}%")
            setTextViewText(R.id.w_full, d.nextFull)
            setTextViewText(R.id.w_eclipse, d.eclipse)
            setTextViewText(R.id.w_mw, d.milkyWay)
            setTextViewText(R.id.w_score, d.score ?: d.place)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Tonight", 32))
    }

    /** Recomputes and redraws every NightFrame widget (call from a background thread). */
    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val moonIds = mgr.getAppWidgetIds(ComponentName(ctx, MoonWidget::class.java))
        val skyIds = mgr.getAppWidgetIds(ComponentName(ctx, SkyWidget::class.java))
        if (moonIds.isEmpty() && skyIds.isEmpty()) return
        val d = try { data(ctx) } catch (_: Exception) { null }
        if (moonIds.isNotEmpty()) mgr.updateAppWidget(moonIds, moonViews(ctx, d))
        if (skyIds.isNotEmpty()) mgr.updateAppWidget(skyIds, skyViews(ctx, d))
    }
}

/** Updates in the background: the sums take a moment. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try { Widgets.updateAll(context) } finally { pending.finish() }
        }.start()
    }
}

class MoonWidget : BaseWidget()
class SkyWidget : BaseWidget()

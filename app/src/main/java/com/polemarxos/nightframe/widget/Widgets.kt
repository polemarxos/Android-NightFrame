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
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.polemarxos.nightframe.R
import com.polemarxos.nightframe.astro.Eclipse
import com.polemarxos.nightframe.astro.Eclipses
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Scoring
import com.polemarxos.nightframe.astro.SkyEvents
import com.polemarxos.nightframe.astro.SunDay
import com.polemarxos.nightframe.data.Forecast
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.i18n.Lang
import com.polemarxos.nightframe.i18n.tr
import com.polemarxos.nightframe.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.cos
import kotlin.math.sqrt

/** One upcoming event for the widgets: title, a detail line, its date and how far off it is. */
data class WEvent(val title: String, val detail: String, val date: String, val countdown: String, val color: Int)

/** Everything the widgets show, worked out once per update. */
data class WidgetData(
    val phaseAngle: Double,
    val phaseName: String,
    val percent: Int,
    val south: Boolean,
    val moonRiseSet: String,
    val fullLabel: String,
    val fullDate: String,
    val fullIn: String,
    val score: Int?,
    val scoreLabel: String,
    val scoreSub: String,
    val sunset: String,
    val golden: String,
    val milkyWay: String,
    val milkyWayShort: String,
    val solar: WEvent?,
    val lunar: WEvent?,
    val shower: WEvent?,
    val full: WEvent?,
)

object Widgets {
    private const val GOLD = 0xFFFFC266.toInt()
    private const val MOON = 0xFFEDEAE0.toInt()
    private const val RED = 0xFFFF8A8A.toInt()
    private const val TEAL = 0xFF4FD1C5.toInt()
    private const val GREEN = 0xFF6EE7A0.toInt()
    private const val YELLOW = 0xFFFACC15.toInt()
    private const val VIOLET = 0xFFC4A8FF.toInt()

    fun scoreColor(s: Int) = when { s >= 60 -> GREEN; s >= 40 -> YELLOW; else -> RED }

    fun data(ctx: Context, now: Long = System.currentTimeMillis()): WidgetData? {
        val place = Prefs(ctx).place ?: return null
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale)
        val dayYear = DateTimeFormatter.ofPattern("d MMM yyyy", Lang.locale)
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(day)
        fun dy(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(dayYear)
        fun t(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).format(hm) } ?: "—"
        fun inDays(ms: Long): String = when (val n = ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())) {
            0L -> tr("today"); 1L -> tr("tomorrow"); else -> tr("in {0} days", n)
        }

        val m = MoonCalc.now(now, place)
        val full = MoonCalc.phases(now, 40, zone).firstOrNull { it.quarter == Quarter.Full }
        val ev = MoonCalc.eventsForNight(today, zone, place)
        val rise = ev.firstOrNull { it.rise && it.ms > now - 3_600_000L }
        val set = ev.firstOrNull { !it.rise && it.ms > now - 3_600_000L }
        val sun = SunDay.of(today, zone, place)
        val core = MilkyWay.night(today, zone, place, stepMin = 10)
        val clouds = Forecast.cached(ctx, place)
        val score = clouds?.let { Scoring.night(today, zone, place, it) }?.takeIf { it.withClouds }
        val dark = Scoring.night(today, zone, place, null)
        val ecl = Eclipses.all(now - 6 * 3_600_000L, 12, place).filter { (it.partialEnd ?: it.penumbralEnd ?: it.peak) > now }
        fun eclEvent(e: Eclipse) = WEvent(e.title, e.localSummary, dy(e.peak), inDays(e.peak), if (e.solar) GOLD else if (e.bloodMoon) RED else MOON)
        val shower = SkyEvents.showerPeaks(now - 12 * 3_600_000L, 365, place).firstOrNull()

        return WidgetData(
            m.phaseAngle, m.phaseName, m.percent, place.lat < 0,
            listOfNotNull(rise?.let { tr("Rise {0}", t(it.ms)) }, set?.let { tr("Set {0}", t(it.ms)) }).joinToString(" · "),
            if (full?.supermoon == true) tr("Supermoon") else tr("Full moon"),
            full?.let { d(it.ms) } ?: "—", full?.let { inDays(it.ms) } ?: "",
            score?.score, (score ?: dark).label,
            if (score != null) tr("{0}% clouds", score.avgCloud ?: 0) else tr("Moon and darkness only"),
            t(sun.sunset), if (sun.eveningGolden.ok) "${t(sun.eveningGolden.start)}–${t(sun.eveningGolden.end)}" else "—",
            when {
                core.moonFree.ok -> "${t(core.moonFree.start)}–${t(core.moonFree.end)}"
                core.visible -> "${t(core.window.start)}–${t(core.window.end)}"
                else -> tr("Not visible")
            },
            when {
                core.moonFree.ok -> tr("Milky Way {0}–{1}", t(core.moonFree.start), t(core.moonFree.end))
                core.visible -> tr("Milky Way {0}–{1}", t(core.window.start), t(core.window.end))
                else -> tr("Milky Way not visible tonight")
            },
            ecl.firstOrNull { it.solar }?.let(::eclEvent),
            ecl.firstOrNull { !it.solar }?.let(::eclEvent),
            shower?.let { WEvent(it.shower.name, tr("about {0} per hour", it.expected) + " · " + it.rating, d(it.peak), inDays(it.peak), TEAL) },
            full?.let { WEvent(it.title, tr("{0}% lit now", m.percent), d(it.ms), inDays(it.ms), MOON) },
        )
    }

    /** The Moon as lit tonight: soft lit side, visible shadowed side and a thin rim. */
    fun moonBitmap(px: Int, phaseAngle: Double, south: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = px / 2f * 0.9f
        val cx = px / 2f; val cy = px / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(cx, cy, px / 2f, intArrayOf(0x33EDEAE0, 0x00EDEAE0), floatArrayOf(0.85f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, px / 2f, paint)
        paint.shader = null
        paint.color = 0xFF3C4260.toInt(); c.drawCircle(cx, cy, r, paint)
        val a = Math.toRadians(((phaseAngle % 360) + 360) % 360)
        val k = cos(a).toFloat()
        val right = (a < Math.PI) != south
        val path = Path()
        val steps = 72
        for (i in 0..steps) {
            val y = -r + 2 * r * i / steps; val x = sqrt((r * r - y * y).coerceAtLeast(0f)) * if (right) 1 else -1
            if (i == 0) path.moveTo(cx + x, cy + y) else path.lineTo(cx + x, cy + y)
        }
        for (i in steps downTo 0) {
            val y = -r + 2 * r * i / steps; val x = sqrt((r * r - y * y).coerceAtLeast(0f)) * k * if (right) 1 else -1
            path.lineTo(cx + x, cy + y)
        }
        path.close()
        paint.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.4f, 0xFFF8F5EC.toInt(), 0xFFCFCABC.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, r * 0.025f); paint.color = 0x668A90A6
        c.drawCircle(cx, cy, r, paint)
        return bmp
    }

    private fun open(ctx: Context, tab: String, code: Int) = PendingIntent.getActivity(ctx, code,
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun RemoteViews.noData(textId: Int) = setTextViewText(textId, tr("Open NightFrame to set your location"))

    // ---------------- Moon phase ----------------
    fun moonSmall(ctx: Context, d: WidgetData?) = RemoteViews(ctx.packageName, R.layout.widget_moon_small).apply {
        if (d == null) noData(R.id.w_pct) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(240, d.phaseAngle, d.south))
            setTextViewText(R.id.w_pct, "${d.percent}%")
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Moon", 31))
    }

    fun moonSquare(ctx: Context, d: WidgetData?) = RemoteViews(ctx.packageName, R.layout.widget_moon).apply {
        if (d == null) noData(R.id.w_phase) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(320, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, d.phaseName)
            setTextViewText(R.id.w_pct, tr("{0}% lit", d.percent))
            setTextViewText(R.id.w_next_label, d.fullLabel)
            setTextViewText(R.id.w_next_date, d.fullDate)
            setTextViewText(R.id.w_next_in, d.fullIn)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Moon", 31))
    }

    fun moonWide(ctx: Context, d: WidgetData?) = RemoteViews(ctx.packageName, R.layout.widget_moon_wide).apply {
        if (d == null) noData(R.id.w_phase) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(320, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, d.phaseName)
            setTextViewText(R.id.w_pct, tr("{0}% lit", d.percent))
            setTextViewText(R.id.w_rise, d.moonRiseSet)
            setTextViewText(R.id.w_next_label, d.fullLabel)
            setTextViewText(R.id.w_next_date, d.fullDate)
            setTextViewText(R.id.w_next_in, d.fullIn)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Moon", 31))
    }

    // ---------------- Tonight's sky ----------------
    fun tonightSmall(ctx: Context, d: WidgetData?) = RemoteViews(ctx.packageName, R.layout.widget_tonight_small).apply {
        setTextViewText(R.id.t_title, tr("TONIGHT"))
        if (d == null) noData(R.id.t_label) else {
            setTextViewText(R.id.t_score, d.score?.toString() ?: "—")
            setTextColor(R.id.t_score, d.score?.let(::scoreColor) ?: MOON)
            setTextViewText(R.id.t_label, d.scoreLabel)
            setTextViewText(R.id.t_sub, d.scoreSub)
            setImageViewBitmap(R.id.t_moon, moonBitmap(96, d.phaseAngle, d.south))
            setTextViewText(R.id.t_mw, d.milkyWayShort)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Tonight", 32))
    }

    /** [rows]: 4 for the normal size, up to 7 when the widget is taller. */
    fun tonight(ctx: Context, d: WidgetData?, rows: Int) = RemoteViews(ctx.packageName, R.layout.widget_tonight).apply {
        setTextViewText(R.id.t_title, tr("TONIGHT'S SKY"))
        val l = intArrayOf(R.id.t_l1, R.id.t_l2, R.id.t_l3, R.id.t_l4, R.id.t_l5, R.id.t_l6, R.id.t_l7)
        val v = intArrayOf(R.id.t_v1, R.id.t_v2, R.id.t_v3, R.id.t_v4, R.id.t_v5, R.id.t_v6, R.id.t_v7)
        val r = intArrayOf(R.id.t_r1, R.id.t_r2, R.id.t_r3, R.id.t_r4, R.id.t_r5, R.id.t_r6, R.id.t_r7)
        if (d == null) {
            noData(R.id.t_l1); setViewVisibility(R.id.t_badge, View.GONE)
            for (i in 1 until 7) setViewVisibility(r[i], View.GONE)
        } else {
            if (d.score != null) {
                setViewVisibility(R.id.t_badge, View.VISIBLE)
                setTextViewText(R.id.t_badge, "${d.score} · ${d.scoreLabel}")
                setTextColor(R.id.t_badge, scoreColor(d.score))
            } else setViewVisibility(R.id.t_badge, View.GONE)
            val items = listOf(
                tr("Sunset") to d.sunset,
                tr("Golden hour") to d.golden,
                tr("Milky Way") to d.milkyWay,
                "${d.phaseName} · ${d.percent}%" to d.moonRiseSet.ifEmpty { "—" },
                d.fullLabel to "${d.fullDate} · ${d.fullIn}",
                tr("Solar eclipse") to (d.solar?.let { "${it.date} · ${it.countdown}" } ?: "—"),
                tr("Lunar eclipse") to (d.lunar?.let { "${it.date} · ${it.countdown}" } ?: "—"),
            )
            items.forEachIndexed { i, (label, value) ->
                setTextViewText(l[i], label); setTextViewText(v[i], value)
                setViewVisibility(r[i], if (i < rows) View.VISIBLE else View.GONE)
            }
            setTextColor(v[1], GOLD)
            setTextColor(v[2], VIOLET)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Tonight", 32))
    }

    // ---------------- Eclipses & events ----------------
    fun eventsSmall(ctx: Context, d: WidgetData?) = RemoteViews(ctx.packageName, R.layout.widget_events_small).apply {
        setTextViewText(R.id.e_title, tr("NEXT SOLAR ECLIPSE"))
        val e = d?.solar
        when {
            d == null -> noData(R.id.e_t1)
            e == null -> setTextViewText(R.id.e_t1, tr("None in the next 12 years"))
            else -> {
                setTextViewText(R.id.e_t1, e.title); setTextViewText(R.id.e_s1, e.detail)
                setTextViewText(R.id.e_d1, e.date); setTextViewText(R.id.e_i1, e.countdown)
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Events", 33))
    }

    /** Solar eclipse, lunar eclipse, full moon and meteor shower; [rows] of them fit. */
    fun events(ctx: Context, d: WidgetData?, rows: Int) = RemoteViews(ctx.packageName, R.layout.widget_events).apply {
        setTextViewText(R.id.e_title, tr("ECLIPSES & EVENTS"))
        val ids = listOf(
            intArrayOf(R.id.e_r1, R.id.e_dot1, R.id.e_t1, R.id.e_s1, R.id.e_d1, R.id.e_i1),
            intArrayOf(R.id.e_r2, R.id.e_dot2, R.id.e_t2, R.id.e_s2, R.id.e_d2, R.id.e_i2),
            intArrayOf(R.id.e_r3, R.id.e_dot3, R.id.e_t3, R.id.e_s3, R.id.e_d3, R.id.e_i3),
            intArrayOf(R.id.e_r4, R.id.e_dot4, R.id.e_t4, R.id.e_s4, R.id.e_d4, R.id.e_i4),
        )
        if (d == null) {
            noData(R.id.e_t1)
            for (i in 1 until 4) setViewVisibility(ids[i][0], View.GONE)
        } else {
            val list = listOfNotNull(d.solar, d.lunar, d.full, d.shower)
            ids.forEachIndexed { i, id ->
                val e = list.getOrNull(i)
                if (e == null || i >= rows) { setViewVisibility(id[0], View.GONE); return@forEachIndexed }
                setViewVisibility(id[0], View.VISIBLE)
                setInt(id[1], "setColorFilter", e.color)
                setTextViewText(id[2], e.title); setTextViewText(id[3], e.detail)
                setTextViewText(id[4], e.date); setTextViewText(id[5], e.countdown)
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, "Events", 33))
    }

    enum class Kind { Moon, Tonight, Events }

    /** The layout for a size in dp. */
    fun pick(ctx: Context, kind: Kind, d: WidgetData?, w: Float, h: Float): RemoteViews = when (kind) {
        Kind.Moon -> when { w < 100 || h < 100 -> moonSmall(ctx, d); w >= 200 && h < 170 -> moonWide(ctx, d); else -> moonSquare(ctx, d) }
        Kind.Tonight -> if (w < 200) tonightSmall(ctx, d) else tonight(ctx, d, when { h >= 230 -> 7; h >= 170 -> 5; else -> 4 })
        Kind.Events -> if (w < 200) eventsSmall(ctx, d) else events(ctx, d, when { h >= 230 -> 4; h >= 160 -> 3; else -> 2 })
    }

    /** Every size the launcher may show (Android 12+), else the current one. */
    fun views(ctx: Context, kind: Kind, d: WidgetData?, options: Bundle?): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            val sizes = when (kind) {
                Kind.Moon -> listOf(SizeF(50f, 50f), SizeF(100f, 100f), SizeF(200f, 80f), SizeF(200f, 170f))
                Kind.Tonight -> listOf(SizeF(100f, 100f), SizeF(200f, 100f), SizeF(200f, 170f), SizeF(200f, 230f))
                Kind.Events -> listOf(SizeF(100f, 100f), SizeF(200f, 100f), SizeF(200f, 160f), SizeF(200f, 230f))
            }
            return RemoteViews(sizes.associateWith { pick(ctx, kind, d, it.width, it.height) })
        }
        val w = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)?.takeIf { it > 0 }?.toFloat() ?: 250f
        val h = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)?.takeIf { it > 0 }?.toFloat() ?: 120f
        return pick(ctx, kind, d, w, h)
    }

    private val providers = mapOf(Kind.Moon to MoonWidget::class.java, Kind.Tonight to SkyWidget::class.java, Kind.Events to EventsWidget::class.java)

    /** Recomputes and redraws every NightFrame widget (call from a background thread). */
    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = providers.mapValues { (_, c) -> mgr.getAppWidgetIds(ComponentName(ctx, c)) }
        if (ids.values.all { it.isEmpty() }) return
        val d = try { data(ctx) } catch (_: Exception) { null }
        for ((kind, list) in ids) for (id in list) mgr.updateAppWidget(id, views(ctx, kind, d, mgr.getAppWidgetOptions(id)))
    }
}

/** Updates in the background: the sums take a moment. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = refresh(context)

    private fun refresh(context: Context) {
        val pending = goAsync()
        Thread {
            try { Widgets.updateAll(context) } catch (_: Exception) {} finally { pending.finish() }
        }.start()
    }
}

class MoonWidget : BaseWidget()
class SkyWidget : BaseWidget()
class EventsWidget : BaseWidget()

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
import com.polemarxos.nightframe.astro.Place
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
data class WEvent(
    val title: String, val detail: String, val date: String, val countdown: String, val color: Int,
    /** When it happens (for sorting). */
    val ms: Long,
    /** The picture and how much is covered (eclipses). */
    val art: com.polemarxos.nightframe.art.ArtKind, val cover: Double = 0.6,
    /** Short text for the compact rows: how it looks from here. */
    val short: String = detail,
    /** Extra line, e.g. the next eclipse that can be seen here. */
    val extra: String = "",
)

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
    /** The next solar eclipse that can be seen from here (may be the same as [solar]). */
    val solarHere: WEvent?,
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

    fun data(ctx: Context, at: Place? = Prefs(ctx).place, now: Long = System.currentTimeMillis()): WidgetData? {
        val place = at ?: return null
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale)
        val dayYear = DateTimeFormatter.ofPattern("d MMM yyyy", Lang.locale)
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(day)
        fun dy(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(dayYear)
        fun t(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).format(hm) } ?: "—"
        fun inDays(ms: Long): String = when (val n = ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(ms).atZone(zone).toLocalDate())) {
            // An event earlier today or just past (a shower's peak night) counts as today, never "in -1 days"
            in Long.MIN_VALUE..0L -> tr("today"); 1L -> tr("tomorrow"); else -> tr("in {0} days", n)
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
        fun eclEvent(e: Eclipse): WEvent {
            val here = e.visibility != com.polemarxos.nightframe.astro.Visibility.None
            // Short words for the small widgets
            val short = when {
                !here -> tr("Not visible here")
                e.solar -> when (e.localKind) {
                    io.github.cosinekitty.astronomy.EclipseKind.Total -> tr("Total here")
                    io.github.cosinekitty.astronomy.EclipseKind.Annular -> tr("Ring of fire here")
                    else -> tr("Partial here · {0}%", Math.round(e.localObscuration * 100))
                }
                e.visibility == com.polemarxos.nightframe.astro.Visibility.Full -> tr("Visible here")
                else -> tr("Partly visible here")
            }
            return WEvent(e.title, e.localSummary, dy(e.peak), inDays(e.peak), if (e.solar) GOLD else if (e.bloodMoon) RED else MOON, e.peak,
                com.polemarxos.nightframe.art.Art.kindOf(e), com.polemarxos.nightframe.art.Art.coverOf(e), short,
                if (here) tr("max {0}", t(e.localPeak)) else "")
        }
        // A shower stays on through its peak night (until 4 hours after its best hour), then the next one shows
        val shower = SkyEvents.showerPeaks(now - 2 * 86_400_000L, 365, place).firstOrNull { (it.bestMs ?: it.peak) + 4 * 3_600_000L > now }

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
            shower?.let { WEvent(it.shower.name, tr("about {0} per hour", it.expected) + " · " + it.rating, d(it.peak), inDays(it.peak), TEAL, it.peak,
                com.polemarxos.nightframe.art.ArtKind.Meteors, short = "${it.shower.name} · ~${it.expected}/${tr("h")}") },
            full?.let { WEvent(it.title, tr("{0}% lit now", m.percent), d(it.ms), inDays(it.ms), MOON, it.ms, com.polemarxos.nightframe.art.ArtKind.FullMoon,
                short = if (it.supermoon) tr("Supermoon") else tr(it.name ?: "Full moon"), extra = tr("Rises {0}", t(MoonCalc.events(place, it.ms - 20 * 3_600_000L, it.ms + 20 * 3_600_000L).firstOrNull { e -> e.rise }?.ms))) },
            ecl.firstOrNull { it.solar && it.visibility != com.polemarxos.nightframe.astro.Visibility.None }?.let(::eclEvent),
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

    /** Opens the app on the widget's page, or the one chosen in its settings. */
    private fun open(ctx: Context, st: WStyle, wid: Int, tab: String) = PendingIntent.getActivity(ctx, 1000 + wid,
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, st.tap.ifEmpty { tab }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private val GRAD = intArrayOf(R.drawable.widget_bg, R.drawable.widget_bg_r12, R.drawable.widget_bg_r0)
    private val SOLID = intArrayOf(R.drawable.widget_solid, R.drawable.widget_solid_r12, R.drawable.widget_solid_r0)
    private const val LIGHT_BG = 7

    /** The layout in the chosen text size, with the chosen background and text colours. */
    private fun rv(ctx: Context, st: WStyle, layout: Int) = RemoteViews(ctx.packageName, WidgetRes.layout(layout, st.size)).apply {
        val c = st.corners.coerceIn(0, 2)
        val bg = WStyle.BACKGROUNDS.getOrElse(st.bg) { 0 }
        if (bg == 0) setImageViewResource(R.id.w_bg, GRAD[c])
        else {
            setImageViewResource(R.id.w_bg, SOLID[c])
            val color = if (st.bg == WStyle.BG_SYSTEM) (if (Build.VERSION.SDK_INT >= 31) ctx.getColor(android.R.color.system_neutral1_900) else 0xFF121636.toInt()) else bg
            setInt(R.id.w_bg, "setColorFilter", color)
        }
        setInt(R.id.w_bg, "setImageAlpha", st.opacity.coerceIn(0, 100) * 255 / 100)
        textColors(ctx, st)?.let { (p, g, a) ->
            for (id in WidgetRes.primary) setTextColor(id, p)
            for (id in WidgetRes.secondary) setTextColor(id, g)
            for (id in WidgetRes.accent) setTextColor(id, a)
        }
        if (st.dates != 0) for (id in WidgetRes.countdown) setViewVisibility(id, View.GONE)
    }

    /** Main, grey and accent text colours; null keeps the designed colours. */
    fun textColors(ctx: Context, st: WStyle): Triple<Int, Int, Int>? {
        val t = when {
            // Light background: the designed white text would not show
            st.text == WStyle.TEXT_CLASSIC && st.bg == LIGHT_BG -> 4
            else -> st.text
        }
        return when (t) {
            WStyle.TEXT_CLASSIC -> null
            WStyle.TEXT_SYSTEM -> if (Build.VERSION.SDK_INT >= 31) Triple(ctx.getColor(android.R.color.system_accent1_50),
                ctx.getColor(android.R.color.system_accent2_200), ctx.getColor(android.R.color.system_accent1_200)) else null
            else -> WStyle.TEXTS[t].let { Triple(it[0], it[1], it[2]) }
        }
    }

    /** Colours that only apply with the designed (Classic) text colours. */
    private fun RemoteViews.tint(ctx: Context, st: WStyle, id: Int, color: Int) { if (textColors(ctx, st) == null) setTextColor(id, color) }

    private fun j(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "—" }

    /** Date and countdown as chosen: both, the date only, or the countdown only. */
    fun styled(d: WidgetData, st: WStyle): WidgetData {
        if (st.dates == 0) return d
        fun e(x: WEvent?) = x?.let { if (st.dates == 1) it.copy(countdown = "") else it.copy(date = it.countdown, countdown = "") }
        return d.copy(solar = e(d.solar), lunar = e(d.lunar), shower = e(d.shower), full = e(d.full), solarHere = e(d.solarHere),
            fullDate = if (st.dates == 1) d.fullDate else d.fullIn, fullIn = "")
    }

    /** What each widget can show or hide: key and English label. */
    fun items(kind: Kind) = WStyle.items(kind)

    private fun RemoteViews.noData(textId: Int) = setTextViewText(textId, tr("Open NightFrame to set your location"))

    // ---------------- Moon phase ----------------
    fun moonSmall(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_moon_small).apply {
        if (d == null) noData(R.id.w_pct) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(240, d.phaseAngle, d.south))
            setTextViewText(R.id.w_pct, "${d.percent}%")
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Moon"))
    }

    fun moonSquare(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_moon).apply {
        if (d == null) noData(R.id.w_phase) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(320, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, d.phaseName)
            setTextViewText(R.id.w_pct, tr("{0}% lit", d.percent))
            setTextViewText(R.id.w_next_label, d.fullLabel)
            setTextViewText(R.id.w_next_date, d.fullDate)
            setTextViewText(R.id.w_next_in, d.fullIn)
            if (!st.shows("full")) for (v in intArrayOf(R.id.w_next_label, R.id.w_next_date, R.id.w_next_in)) setViewVisibility(v, View.GONE)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Moon"))
    }

    fun moonWide(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_moon_wide).apply {
        if (d == null) noData(R.id.w_phase) else {
            setImageViewBitmap(R.id.w_moon, moonBitmap(320, d.phaseAngle, d.south))
            setTextViewText(R.id.w_phase, d.phaseName)
            setTextViewText(R.id.w_pct, tr("{0}% lit", d.percent))
            setTextViewText(R.id.w_rise, d.moonRiseSet)
            setTextViewText(R.id.w_next_label, d.fullLabel)
            setTextViewText(R.id.w_next_date, d.fullDate)
            setTextViewText(R.id.w_next_in, d.fullIn)
            if (!st.shows("full")) for (v in intArrayOf(R.id.w_next_label, R.id.w_next_date, R.id.w_next_in)) setViewVisibility(v, View.GONE)
            if (!st.shows("rise")) setViewVisibility(R.id.w_rise, View.GONE)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Moon"))
    }

    // ---------------- Tonight's sky ----------------
    fun tonightSmall(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_tonight_small).apply {
        setTextViewText(R.id.t_title, tr("TONIGHT"))
        if (d == null) noData(R.id.t_label) else {
            setTextViewText(R.id.t_score, d.score?.toString() ?: "—")
            setTextColor(R.id.t_score, d.score?.let(::scoreColor) ?: MOON)
            setTextViewText(R.id.t_label, d.scoreLabel)
            setTextViewText(R.id.t_sub, d.scoreSub)
            setImageViewBitmap(R.id.t_moon, moonBitmap(96, d.phaseAngle, d.south))
            setTextViewText(R.id.t_mw, d.milkyWayShort)
            if (!st.shows("milky")) setViewVisibility(R.id.t_mw, View.GONE)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Tonight"))
    }

    /** [rows]: 4 for the normal size, up to 7 when the widget is taller. */
    fun tonight(ctx: Context, d: WidgetData?, rows: Int, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_tonight).apply {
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
                Triple("sunset", tr("Sunset"), d.sunset),
                Triple("golden", tr("Golden hour"), d.golden),
                Triple("milky", tr("Milky Way"), d.milkyWay),
                Triple("moon", "${d.phaseName} · ${d.percent}%", d.moonRiseSet.ifEmpty { "—" }),
                Triple("full", d.fullLabel, j(d.fullDate, d.fullIn)),
                Triple("solar", tr("Solar eclipse"), d.solar?.let { j(it.date, it.countdown) } ?: "—"),
                Triple("lunar", tr("Lunar eclipse"), d.lunar?.let { j(it.date, it.countdown) } ?: "—"),
            ).filter { st.shows(it.first) }
            for (i in 0 until 7) {
                val it = items.getOrNull(i)
                if (it == null || i >= rows) { setViewVisibility(r[i], View.GONE); continue }
                setViewVisibility(r[i], View.VISIBLE)
                setTextViewText(l[i], it.second); setTextViewText(v[i], it.third)
                when (it.first) { "golden" -> tint(ctx, st, v[i], GOLD); "milky" -> tint(ctx, st, v[i], VIOLET) }
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Tonight"))
    }

    // ---------------- Eclipses & events ----------------
    /** How the event will look; on the light background it sits on a dark disc so that white meteors and moons show. */
    private fun art(e: WEvent, px: Int, st: WStyle = WStyle()) = synchronized(artCache) {
        // The same picture is reused by every size of a widget, so it is sent to the launcher only once
        artCache.getOrPut(listOf(e.art, e.cover, px, st.bg == LIGHT_BG)) {
            com.polemarxos.nightframe.art.Art.bitmap(px) { c, sz ->
                if (st.bg == LIGHT_BG) c.drawCircle(sz / 2f, sz / 2f, sz / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B2036.toInt() })
                com.polemarxos.nightframe.art.Art.draw(c, sz, e.art, e.cover)
            }
        }
    }
    private val artCache = HashMap<List<Any>, android.graphics.Bitmap>()

    /** The next solar eclipse, big picture. */
    fun eventsSmall(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_events_small).apply {
        // Solar eclipses switched off: the next event that is on
        val solar = st.shows("solar")
        setTextViewText(R.id.e_title, if (solar) tr("NEXT SOLAR ECLIPSE") else tr("NEXT EVENT"))
        if (!st.shows("title")) setViewVisibility(R.id.e_title, View.GONE)
        val e = if (solar) d?.solar else d?.let { eventList(it, st).firstOrNull() }
        when {
            d == null -> noData(R.id.e_s1)
            e == null -> setTextViewText(R.id.e_s1, tr("None in the next 12 years"))
            else -> {
                setImageViewBitmap(R.id.e_img1, art(e, 240, st))
                setTextViewText(R.id.e_d1, e.date); setTextViewText(R.id.e_i1, e.countdown); setTextViewText(R.id.e_s1, e.short)
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    /** Soonest first. */
    private fun eventList(d: WidgetData, st: WStyle = WStyle()) = listOfNotNull(
        d.solar?.takeIf { st.shows("solar") }, d.lunar?.takeIf { st.shows("lunar") },
        d.full?.takeIf { st.shows("full") }, d.shower?.takeIf { st.shows("meteors") },
    ).sortedBy { it.ms }

    /** Pictures instead of names: how each event will look, with what it means here and the date. */
    fun events(ctx: Context, d: WidgetData?, rows: Int, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_events).apply {
        setTextViewText(R.id.e_title, tr("ECLIPSES & EVENTS"))
        if (!st.shows("title")) setViewVisibility(R.id.e_title, View.GONE)
        val ids = listOf(
            intArrayOf(R.id.e_r1, R.id.e_img1, R.id.e_t1, R.id.e_d1, R.id.e_i1, R.id.e_c1),
            intArrayOf(R.id.e_r2, R.id.e_img2, R.id.e_t2, R.id.e_d2, R.id.e_i2, R.id.e_c2),
            intArrayOf(R.id.e_r3, R.id.e_img3, R.id.e_t3, R.id.e_d3, R.id.e_i3, R.id.e_c3),
            intArrayOf(R.id.e_r4, R.id.e_img4, R.id.e_t4, R.id.e_d4, R.id.e_i4, R.id.e_c4),
        )
        // Pictures only: no name, the date and days left sit next to the picture
        val names = st.shows("names")
        if (!names) for (id in ids) { setViewVisibility(id[2], View.GONE); setInt(id[5], "setGravity", android.view.Gravity.START) }
        if (d == null) {
            noData(R.id.e_t1)
            for (i in 1 until 4) setViewVisibility(ids[i][0], View.GONE)
        } else {
            val list = eventList(d, st)
            ids.forEachIndexed { i, id ->
                val e = list.getOrNull(i)
                if (e == null || i >= rows) { setViewVisibility(id[0], View.GONE); return@forEachIndexed }
                setViewVisibility(id[0], View.VISIBLE)
                setImageViewBitmap(id[1], art(e, 144, st))
                // One part per line; allowing exactly that many lines makes the text shrink rather than split a word
                val parts = listOf(e.short, if (e.art == com.polemarxos.nightframe.art.ArtKind.FullMoon) "" else e.extra).filter { it.isNotEmpty() }
                setTextViewText(id[2], parts.joinToString("\n"))
                setInt(id[2], "setMaxLines", parts.size.coerceAtLeast(1))
                tint(ctx, st, id[2], e.color)
                setTextViewText(id[3], e.date); setTextViewText(id[4], e.countdown)
            }
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    /** Pictures only, for widths under 150 dp: small pictures, the date without the weekday and days left, shrinking to fit. */
    fun eventsNarrow(ctx: Context, d: WidgetData?, rows: Int, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_events_narrow).apply {
        setTextViewText(R.id.q_title, tr("ECLIPSES & EVENTS"))
        if (!st.shows("title")) setViewVisibility(R.id.q_title, View.GONE)
        val ids = listOf(
            intArrayOf(R.id.q_r1, R.id.q_img1, R.id.q_d1, R.id.q_i1), intArrayOf(R.id.q_r2, R.id.q_img2, R.id.q_d2, R.id.q_i2),
            intArrayOf(R.id.q_r3, R.id.q_img3, R.id.q_d3, R.id.q_i3), intArrayOf(R.id.q_r4, R.id.q_img4, R.id.q_d4, R.id.q_i4),
        )
        val list = d?.let { eventList(it, st) }.orEmpty()
        ids.forEachIndexed { i, id ->
            val e = list.getOrNull(i)
            if (e == null || i >= rows) { if (i == 0 && d == null) noData(id[2]) else setViewVisibility(id[0], View.GONE); return@forEachIndexed }
            setImageViewBitmap(id[1], art(e, 96, st))
            setTextViewText(id[2], noWeekday(e.date)); setTextViewText(id[3], e.countdown)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    /** "Tue 22 Dec" → "22 Dec" (also Greek); other texts unchanged. */
    fun noWeekday(s: String) = s.replace(Regex("^\\p{L}+\\.?\\s+(?=\\d)"), "")

    /** The smallest wide size: four pictures side by side with their dates. */
    fun eventsStrip(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_events_strip).apply {
        val ids = listOf(
            intArrayOf(R.id.s_r1, R.id.s_img1, R.id.s_d1, R.id.s_i1), intArrayOf(R.id.s_r2, R.id.s_img2, R.id.s_d2, R.id.s_i2),
            intArrayOf(R.id.s_r3, R.id.s_img3, R.id.s_d3, R.id.s_i3), intArrayOf(R.id.s_r4, R.id.s_img4, R.id.s_d4, R.id.s_i4),
        )
        val list = d?.let { eventList(it, st) }.orEmpty()
        ids.forEachIndexed { i, id ->
            val e = list.getOrNull(i)
            if (e == null) { if (i == 0 && d == null) noData(id[2]) else setViewVisibility(id[0], View.GONE); return@forEachIndexed }
            setImageViewBitmap(id[1], art(e, 144, st))
            setTextViewText(id[2], e.date); setTextViewText(id[3], e.countdown)
        }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    // ---------------- Full moon & eclipse ----------------
    private fun RemoteViews.block(prefix: String, label: String, e: WEvent?, empty: String, ctx: Context, st: WStyle) {
        val ids = if (prefix == "n1") mapOf("label" to R.id.n1_label, "img" to R.id.n1_img, "date" to R.id.n1_date, "in" to R.id.n1_in, "short" to R.id.n1_short, "extra" to R.id.n1_extra)
        else mapOf("label" to R.id.n2_label, "img" to R.id.n2_img, "date" to R.id.n2_date, "in" to R.id.n2_in, "short" to R.id.n2_short, "extra" to R.id.n2_extra)
        val id = { n: String -> ids.getValue(n) }
        setTextViewText(id("label"), label)
        if (e == null) { setTextViewText(id("date"), "—"); setTextViewText(id("short"), empty); return }
        setImageViewBitmap(id("img"), art(e, 192, st))
        setTextViewText(id("date"), e.date)
        setTextViewText(id("in"), e.countdown)
        // One line each, shrinking to fit: words are never split
        setTextViewText(id("short"), e.short)
        setTextViewText(id("extra"), e.extra)
        setViewVisibility(id("extra"), if (e.extra.isEmpty()) View.GONE else View.VISIBLE)
    }

    /** The next full moon and the next solar eclipse, with whether it can be seen from here. */
    fun next(ctx: Context, d: WidgetData?, wide: Boolean, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, if (wide) R.layout.widget_next_wide else R.layout.widget_next).apply {
        if (d == null) { noData(R.id.n1_short); setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events")); return@apply }
        block("n1", tr("FULL MOON"), d.full, "", ctx, st)
        val solar = d.solar?.let { s ->
            // Not visible here: also say when one can be seen from here
            if (d.solarHere != null && d.solarHere.date != s.date) s.copy(extra = tr("Next here: {0}", d.solarHere.date))
            else if (d.solarHere == null && s.extra.isEmpty()) s.copy(extra = tr("None visible here in 12 years")) else s
        }
        block("n2", tr("SOLAR ECLIPSE"), solar, tr("None in the next 12 years"), ctx, st)
        // The square size has no room for the labels: the pictures say what each one is
        if (!wide) { setViewVisibility(R.id.n1_label, View.GONE); setViewVisibility(R.id.n2_label, View.GONE) }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    /** One row: the full moon and the solar eclipse side by side. */
    fun nextCompact(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_next_compact).apply {
        if (d == null) { noData(R.id.c1_short); setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events")); return@apply }
        fun put(e: WEvent?, img: Int, date: Int, inId: Int, short: Int, empty: String) {
            if (e == null) { setTextViewText(date, "—"); setTextViewText(short, empty); return }
            setImageViewBitmap(img, art(e, 128, st))
            setTextViewText(date, e.date); setTextViewText(inId, e.countdown); setTextViewText(short, e.short)
        }
        put(d.full, R.id.c1_img, R.id.c1_date, R.id.c1_in, R.id.c1_short, "")
        put(d.solar, R.id.c2_img, R.id.c2_date, R.id.c2_in, R.id.c2_short, tr("None in the next 12 years"))
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    /** Smallest size (2×1): just the two pictures with how many days are left. */
    fun nextMini(ctx: Context, d: WidgetData?, st: WStyle = WStyle(), wid: Int = 0) = rv(ctx, st, R.layout.widget_next_mini).apply {
        if (d == null) { noData(R.id.m1_in); setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events")); return@apply }
        d.full?.let { setImageViewBitmap(R.id.m1_img, art(it, 96, st)); setTextViewText(R.id.m1_in, it.countdown.ifEmpty { it.date }) }
        d.solar?.let { setImageViewBitmap(R.id.m2_img, art(it, 96, st)); setTextViewText(R.id.m2_in, it.countdown.ifEmpty { it.date }) }
        setOnClickPendingIntent(R.id.w_root, open(ctx, st, wid, "Events"))
    }

    enum class Kind { Moon, Tonight, Events, Next }

    /** The layout for a size in dp, in the widget's style. Large text counts as a smaller widget, so fewer lines show. */
    fun pick(ctx: Context, kind: Kind, data: WidgetData?, width: Float, height: Float, st: WStyle = WStyle(), wid: Int = 0): RemoteViews {
        val d = data?.let { styled(it, st) }
        val f = if (st.size == 2) 1.15f else 1f
        val w = width / f; val h = height / f
        return when (kind) {
            Kind.Moon -> when { w < 100 || h < 100 -> moonSmall(ctx, d, st, wid); w >= 200 && h < 170 -> moonWide(ctx, d, st, wid); else -> moonSquare(ctx, d, st, wid) }
            Kind.Tonight -> if (w < 200) tonightSmall(ctx, d, st, wid) else tonight(ctx, d, when { h >= 230 -> 7; h >= 170 -> 5; else -> 4 }, st, wid)
            Kind.Events -> {
                // Pictures only fits a narrow widget; without the title more rows fit
                val narrow = if (st.shows("names")) 200 else 110
                val t = if (st.shows("title")) 0 else 25
                val rows = when { h >= 230 - t -> 4; h >= 170 - t -> 3; else -> 2 }
                when { w < narrow -> eventsSmall(ctx, d, st, wid); h < 120 -> eventsStrip(ctx, d, st, wid)
                    !st.shows("names") && w < 150 -> eventsNarrow(ctx, d, rows, st, wid)
                    else -> events(ctx, d, rows, st, wid) }
            }
            Kind.Next -> when { h < 100 && w < 250 -> nextMini(ctx, d, st, wid); h < 100 -> nextCompact(ctx, d, st, wid); else -> next(ctx, d, w >= 250 && h < 150, st, wid) }
        }
    }

    /** Every size the launcher may show (Android 12+), else the current one. */
    fun views(ctx: Context, kind: Kind, d: WidgetData?, options: Bundle?, st: WStyle = WStyle(), wid: Int = 0): RemoteViews {
        if (Build.VERSION.SDK_INT >= 31) {
            val sizes = when (kind) {
                Kind.Moon -> listOf(SizeF(50f, 50f), SizeF(100f, 100f), SizeF(200f, 80f), SizeF(200f, 170f))
                Kind.Tonight -> listOf(SizeF(100f, 100f), SizeF(200f, 100f), SizeF(200f, 170f), SizeF(200f, 230f))
                // Narrow widths too: the pictures-only list fits from 110 dp; heights match the row steps with and without the title
                Kind.Events -> listOf(SizeF(100f, 100f), SizeF(200f, 60f)) +
                    listOf(110f, 200f).flatMap { w -> listOf(120f, 145f, 170f, 205f, 230f).map { SizeF(w, it) } }
                Kind.Next -> listOf(SizeF(100f, 40f), SizeF(250f, 40f), SizeF(100f, 100f), SizeF(250f, 100f), SizeF(250f, 150f))
            }
            synchronized(artCache) { if (artCache.size > 64) artCache.clear() }
            return RemoteViews(sizes.associateWith { pick(ctx, kind, d, it.width, it.height, st, wid) })
        }
        val w = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)?.takeIf { it > 0 }?.toFloat() ?: 250f
        val h = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)?.takeIf { it > 0 }?.toFloat() ?: 120f
        return pick(ctx, kind, d, w, h, st, wid)
    }

    val providers = mapOf(Kind.Moon to MoonWidget::class.java, Kind.Tonight to SkyWidget::class.java, Kind.Events to EventsWidget::class.java, Kind.Next to NextWidget::class.java)

    /** Recomputes and redraws every NightFrame widget (call from a background thread). */
    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = providers.mapValues { (_, c) -> mgr.getAppWidgetIds(ComponentName(ctx, c)) }
        if (ids.values.all { it.isEmpty() }) return
        val app = Prefs(ctx).place
        // Worked out once per place: widgets can follow the app or have a place of their own
        val cache = HashMap<Place?, WidgetData?>()
        for ((kind, list) in ids) for (id in list) {
            val st = WidgetStyles.get(ctx, id)
            val place = st.place ?: app
            val d = cache.getOrPut(place) { try { data(ctx, place) } catch (_: Exception) { null } }
            mgr.updateAppWidget(id, views(ctx, kind, d, mgr.getAppWidgetOptions(id), st, id))
        }
        // Next refresh just after midnight, whatever the background scheduler does
        if (ids.values.any { it.isNotEmpty() }) WidgetClock.scheduleMidnight(ctx)
    }

    /** Which widget an id belongs to. */
    fun kindOf(ctx: Context, id: Int): Kind? {
        val cls = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className ?: return null
        return providers.entries.firstOrNull { it.value.name == cls }?.key
    }
}

/** Updates in the background: the sums take a moment. */
abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = refresh(context)

    override fun onDeleted(context: Context, ids: IntArray) { for (id in ids) WidgetStyles.remove(context, id) }

    override fun onEnabled(context: Context) = WidgetStyles.scheduleRefresh(context)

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
class NextWidget : BaseWidget()

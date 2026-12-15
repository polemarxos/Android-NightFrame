package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import java.time.LocalDate
import java.time.ZoneId

/** How well the Milky Way core can be photographed on one night. */
data class CoreNight(
    val date: LocalDate,
    /** Dark sky (Sun below -18°) with the core above [MilkyWay.minAltitude]. */
    val window: Span,
    /** Part of the window when the Moon is also down (or a thin crescent under 15%). */
    val moonFree: Span,
    val bestMs: Long?,
    val bestAlt: Double,
    val bestAz: Double,
    val coreRise: Long?,
    val coreSet: Long?,
    val moonIllumination: Double,
    /** 0..100: minutes of moon-free dark core time, weighted by core height. */
    val rating: Int,
) {
    val visible get() = window.ok
    val label get() = when {
        !visible -> tr("Not visible")
        rating >= 70 -> tr("Excellent")
        rating >= 45 -> tr("Good")
        rating >= 20 -> tr("Fair")
        else -> tr("Poor")
    }
}

object MilkyWay {
    /** The core must clear the haze near the horizon. */
    const val minAltitude = 10.0
    /** A Moon lit less than this barely washes out the core. */
    const val faintMoon = 0.15

    /**
     * Scans the night that starts on [date] (local evening) to the next morning.
     * [stepMin] minutes between samples (5 for one night, 15 for a season scan).
     */
    fun night(date: LocalDate, zone: ZoneId, place: Place, stepMin: Int = 5): CoreNight {
        val start = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val end = start + 24 * 3_600_000L
        val step = stepMin * 60_000L
        var winStart: Long? = null; var winEnd: Long? = null
        var freeStart: Long? = null; var freeEnd: Long? = null
        var bestMs: Long? = null; var bestAlt = -90.0; var bestAz = 0.0
        var anyMs: Long? = null; var anyAlt = -90.0; var anyAz = 0.0
        var score = 0.0
        var illum = 0.0
        var t = start
        while (t <= end) {
            val sun = Sky.altAz(Target.Sun, t, place, refraction = false).alt
            if (sun < -18) {
                val core = Sky.altAz(Target.Core, t, place)
                if (core.alt >= minAltitude) {
                    if (winStart == null) winStart = t
                    winEnd = t
                    val moon = Sky.altAz(Target.Moon, t, place, refraction = false).alt
                    val ill = Sky.moonIllumination(t)
                    illum = maxOf(illum, ill)
                    val moonOk = moon < -0.5 || ill < faintMoon
                    if (moonOk) {
                        if (freeStart == null) freeStart = t
                        freeEnd = t
                        // More credit for a higher core
                        score += stepMin * (0.5 + 0.5 * minOf(core.alt, 35.0) / 35.0)
                        if (core.alt > bestAlt) { bestAlt = core.alt; bestAz = core.az; bestMs = t }
                    }
                    if (core.alt > anyAlt) { anyAlt = core.alt; anyAz = core.az; anyMs = t }
                }
            }
            t += step
        }
        if (illum == 0.0) illum = Sky.moonIllumination(start + 12 * 3_600_000L)
        val rise = Sky.riseSet(Target.Core, place, true, start, 1.0)
        val set = Sky.riseSet(Target.Core, place, false, start, 1.0)
        // 240 weighted moon-free minutes or more = 100
        val rating = (score / 240.0 * 100).toInt().coerceIn(0, 100)
        // Best moment: the highest core while the Moon is down; with the Moon up all night, simply the highest core
        if (bestMs == null) { bestMs = anyMs; bestAlt = anyAlt; bestAz = anyAz }
        return CoreNight(date, Span(winStart, winEnd), Span(freeStart, freeEnd), bestMs, bestAlt, bestAz, rise, set, illum, rating)
    }

    /** Every night from [from] for [days] nights (coarse scan). */
    fun season(from: LocalDate, days: Int, zone: ZoneId, place: Place): List<CoreNight> =
        (0 until days).map { night(from.plusDays(it.toLong()), zone, place, stepMin = 15) }

    /** The best nights of a season list (visible, moon-free), best first. */
    fun bestNights(nights: List<CoreNight>, count: Int = 12): List<CoreNight> =
        nights.filter { it.rating > 0 }.sortedByDescending { it.rating }.take(count).sortedBy { it.date }
}

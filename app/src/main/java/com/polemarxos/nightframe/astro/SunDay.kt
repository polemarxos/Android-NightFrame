package com.polemarxos.nightframe.astro

import java.time.LocalDate
import java.time.ZoneId

/** A stretch of time (epoch ms); either end may be missing near the poles. */
data class Span(val start: Long?, val end: Long?) {
    val ok get() = start != null && end != null && end > start
    val minutes get() = if (ok) ((end!! - start!!) / 60_000).toInt() else 0
}

/**
 * Sun times of one local day plus the following night.
 * Golden hour: Sun between -4° and +6°; blue hour: between -6° and -4° (the usual photographers' limits).
 */
data class SunDay(
    val date: LocalDate,
    val sunrise: Long?,
    val sunset: Long?,
    val noon: Long?,
    val noonAltitude: Double,
    val astroDawn: Long?,
    val nauticalDawn: Long?,
    val civilDawn: Long?,
    val civilDusk: Long?,
    val nauticalDusk: Long?,
    val astroDusk: Long?,
    val morningBlue: Span,
    val morningGolden: Span,
    val eveningGolden: Span,
    val eveningBlue: Span,
    /** Full darkness tonight: astronomical dusk to the next astronomical dawn. */
    val night: Span,
    val sunriseAz: Double?,
    val sunsetAz: Double?,
) {
    val dayLengthMinutes get() = if (sunrise != null && sunset != null) ((sunset - sunrise) / 60_000).toInt() else null

    companion object {
        const val GOLDEN_TOP = 6.0
        const val GOLDEN_BOTTOM = -4.0
        const val BLUE_BOTTOM = -6.0

        fun of(date: LocalDate, zone: ZoneId, place: Place): SunDay {
            val (start, end) = Sky.dayBounds(date, zone)
            val s = Target.Sun
            fun up(alt: Double, from: Long = start) = Sky.crossing(s, place, true, alt, from, 1.0)?.takeIf { it < end }
            fun down(alt: Double, from: Long = start) = Sky.crossing(s, place, false, alt, from, 1.0)?.takeIf { it < end }

            val sunrise = Sky.riseSet(s, place, true, start)?.takeIf { it < end }
            val sunset = Sky.riseSet(s, place, false, start)?.takeIf { it < end }
            // Solar noon: highest point of the day, found by a coarse then fine scan
            var noon: Long? = null
            var best = -91.0
            var t = start
            while (t < end) {
                val a = Sky.altAz(s, t, place, refraction = false).alt
                if (a > best) { best = a; noon = t }
                t += 20 * 60_000L
            }
            noon?.let { n ->
                var tt = n - 20 * 60_000L
                while (tt <= n + 20 * 60_000L) {
                    val a = Sky.altAz(s, tt, place, refraction = false).alt
                    if (a >= best) { best = a; noon = tt }
                    tt += 60_000L
                }
            }
            val astroDawn = up(-18.0); val nautDawn = up(-12.0); val civDawn = up(-6.0)
            val civDusk = down(-6.0); val nautDusk = down(-12.0); val astroDusk = down(-18.0)
            val mGoldStart = up(GOLDEN_BOTTOM); val mGoldEnd = up(GOLDEN_TOP)
            val eGoldStart = down(GOLDEN_TOP); val eGoldEnd = down(GOLDEN_BOTTOM)
            // The night: from tonight's astronomical dusk to the next dawn
            val nightStart = astroDusk
            val nightEnd = nightStart?.let { Sky.crossing(s, place, true, -18.0, it, 1.0) }
            return SunDay(
                date, sunrise, sunset, noon, best,
                astroDawn, nautDawn, civDawn, civDusk, nautDusk, astroDusk,
                Span(civDawn, mGoldStart), Span(mGoldStart, mGoldEnd), Span(eGoldStart, eGoldEnd), Span(eGoldEnd, civDusk),
                Span(nightStart, nightEnd),
                sunrise?.let { Sky.altAz(s, it, place).az }, sunset?.let { Sky.altAz(s, it, place).az },
            )
        }
    }
}

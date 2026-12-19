package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.EquatorEpoch
import io.github.cosinekitty.astronomy.constellation
import io.github.cosinekitty.astronomy.equator
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.searchSunLongitude
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A yearly meteor shower; the peak is found from the Sun's longitude, the radiant is J2000. */
data class Shower(val en: String, val sunLon: Double, val zhr: Int, val raHours: Double, val dec: Double, private val parentEn: String) {
    val name: String get() = tr(en)
    /** "Comet Halley" → "Κομήτης Halley" */
    val parent: String get() = parentEn.replace("Comet", tr("Comet")).replace("Asteroid", tr("Asteroid"))
}

data class ShowerPeak(
    val shower: Shower,
    val peak: Long,
    val moonIllumination: Double,
    /** Highest radiant altitude in the dark hours of the peak night. */
    val radiantAlt: Double,
    /** When the radiant is highest in the dark (best time to watch). */
    val bestMs: Long?,
) {
    val rating get() = when {
        radiantAlt < 10 -> tr("Poor from here")
        moonIllumination > 0.6 -> tr("Bright moon")
        moonIllumination > 0.3 -> tr("Fair")
        else -> tr("Good")
    }
    /** Meteors per hour you could expect under a dark sky (ZHR reduced by radiant height and moonlight). */
    val expected: Int get() {
        val h = Math.sin(Math.toRadians(radiantAlt.coerceAtLeast(0.0)))
        return (shower.zhr * h * (1 - 0.6 * moonIllumination)).toInt()
    }
}

/** One planet tonight. */
data class PlanetNight(
    val target: Target,
    val magnitude: Double,
    val constellation: String,
    val rise: Long?,
    val set: Long?,
    /** Highest altitude while the sky is dark enough (Sun below -6°) and when. */
    val bestAlt: Double,
    val bestMs: Long?,
    val bestAz: Double,
) {
    val visible get() = bestAlt > 5
}

/** Two bodies close together in the sky. */
data class Conjunction(val a: Target, val b: Target, val ms: Long, val separation: Double, val visible: Boolean)

object SkyEvents {
    val showers = listOf(
        Shower("Quadrantids", 283.15, 110, 15.33, 49.5, "Asteroid 2003 EH1"),
        Shower("Lyrids", 32.32, 18, 18.07, 33.3, "Comet Thatcher"),
        Shower("Eta Aquariids", 45.5, 50, 22.53, -1.0, "Comet Halley"),
        Shower("Southern Delta Aquariids", 127.0, 25, 22.67, -16.4, "Comet 96P/Machholz"),
        Shower("Perseids", 140.0, 100, 3.2, 58.0, "Comet Swift–Tuttle"),
        Shower("Draconids", 195.4, 10, 17.47, 54.0, "Comet Giacobini–Zinner"),
        Shower("Orionids", 208.0, 20, 6.33, 15.6, "Comet Halley"),
        Shower("Leonids", 235.27, 15, 10.13, 21.6, "Comet Tempel–Tuttle"),
        Shower("Geminids", 262.2, 150, 7.47, 32.5, "Asteroid 3200 Phaethon"),
        Shower("Ursids", 270.7, 10, 14.47, 75.3, "Comet Tuttle"),
    )

    /** Peak time of [s] in calendar year [year] (UTC). */
    /** The constellation of a J2000 position, in the app language. */
    fun constellationOf(raHours: Double, dec: Double): String = tr(constellation(raHours, dec).name)

    fun peak(s: Shower, year: Int): Long? {
        val doy = ((s.sunLon - 280.0 + 360.0) % 360.0) / 360.0 * 365.2422
        val start = LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + ((doy - 12) * 86_400_000L).toLong()
        return try { searchSunLongitude(s.sunLon, Sky.time(start), 24.0)?.let(Sky::ms) } catch (_: Exception) { null }
    }

    /** Meteor shower peaks from [fromMs] for [days] days, with how they look from [place]. */
    fun showerPeaks(fromMs: Long, days: Int, place: Place): List<ShowerPeak> {
        val end = fromMs + days * 86_400_000L
        val y0 = Sky.localDate(fromMs, ZoneOffset.UTC).year
        val peaks = (y0..y0 + days / 365 + 1).flatMap { y -> showers.mapNotNull { s -> peak(s, y)?.let { s to it } } }
            .filter { it.second in (fromMs - 86_400_000L) until end }.sortedBy { it.second }
        return peaks.map { (s, p) ->
            // Scan the 24 h around the peak for dark hours with the radiant up
            var bestAlt = -90.0; var bestMs: Long? = null
            var t = p - 12 * 3_600_000L
            while (t <= p + 12 * 3_600_000L) {
                if (Sky.altAz(Target.Sun, t, place, refraction = false).alt < -12) {
                    val a = Sky.altAzOf(s.raHours, s.dec, t, place).alt
                    if (a > bestAlt) { bestAlt = a; bestMs = t }
                }
                t += 20 * 60_000L
            }
            ShowerPeak(s, p, Sky.moonIllumination(p), bestAlt, bestMs)
        }
    }

    /** The bright planets on the night of [date]. */
    fun planets(date: LocalDate, zone: ZoneId, place: Place): List<PlanetNight> {
        val start = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val mid = start + 12 * 3_600_000L
        return Target.planets.map { p ->
            var bestAlt = -90.0; var bestMs: Long? = null; var bestAz = 0.0
            var t = start
            while (t <= start + 24 * 3_600_000L) {
                if (Sky.altAz(Target.Sun, t, place, refraction = false).alt < -6) {
                    val h = Sky.altAz(p, t, place)
                    if (h.alt > bestAlt) { bestAlt = h.alt; bestMs = t; bestAz = h.az }
                }
                t += 15 * 60_000L
            }
            val eq = equator(p.body, Sky.time(mid), place.observer, EquatorEpoch.J2000, Aberration.Corrected)
            PlanetNight(
                p, illumination(p.body, Sky.time(mid)).mag, constellation(eq.ra, eq.dec).name,
                Sky.riseSet(p, place, true, start), Sky.riseSet(p, place, false, start), bestAlt, bestMs, bestAz,
            )
        }
    }

    /**
     * Close pairings (Moon–planet under 4°, planet–planet under 2.5°) from [fromMs] for [days] days.
     * Visible = both above 5° while the Sun is below -6° within a few hours of the closest moment.
     */
    fun conjunctions(fromMs: Long, days: Int, place: Place): List<Conjunction> {
        val bodies = listOf(Target.Moon) + Target.planets
        val pairs = bodies.flatMapIndexed { i, a -> bodies.drop(i + 1).map { a to it } }
        val step = 3 * 3_600_000L
        val n = (days * 24 / 3)
        val times = (0..n).map { fromMs + it * step }
        // Geocentric directions (J2000) once per sample time
        val dirs = bodies.associateWith { b ->
            times.map { t ->
                val e = equator(b.body, Sky.time(t), place.observer, EquatorEpoch.J2000, Aberration.Corrected)
                e.ra to e.dec
            }
        }
        fun sep(a: Pair<Double, Double>, b: Pair<Double, Double>) =
            Sky.separation(AltAz(a.second, a.first * 15), AltAz(b.second, b.first * 15))
        val out = mutableListOf<Conjunction>()
        for ((a, b) in pairs) {
            val limit = if (a == Target.Moon) 4.0 else 2.5
            val da = dirs.getValue(a); val db = dirs.getValue(b)
            val s = times.indices.map { sep(da[it], db[it]) }
            for (i in 1 until s.size - 1) {
                if (s[i] < limit && s[i] <= s[i - 1] && s[i] < s[i + 1]) {
                    val t = times[i]
                    val visible = (-4..4).any { h ->
                        val tt = t + h * 3_600_000L
                        Sky.altAz(Target.Sun, tt, place, refraction = false).alt < -6 &&
                            Sky.altAz(a, tt, place).alt > 5 && Sky.altAz(b, tt, place).alt > 5
                    }
                    out += Conjunction(a, b, t, s[i], visible)
                }
            }
        }
        return out.sortedBy { it.ms }
    }
}

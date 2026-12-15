package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import io.github.cosinekitty.astronomy.Aberration
import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.Direction
import io.github.cosinekitty.astronomy.EquatorEpoch
import io.github.cosinekitty.astronomy.KM_PER_AU
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Refraction
import io.github.cosinekitty.astronomy.Spherical
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.defineStar
import io.github.cosinekitty.astronomy.equator
import io.github.cosinekitty.astronomy.horizon
import io.github.cosinekitty.astronomy.rotationEqjHor
import io.github.cosinekitty.astronomy.rotationGalEqj
import io.github.cosinekitty.astronomy.searchAltitude
import io.github.cosinekitty.astronomy.searchRiseSet
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/** A place on Earth. */
data class Place(val lat: Double, val lon: Double, val elevation: Double = 0.0, val name: String = "") {
    val observer get() = Observer(lat, lon, elevation)
}

/** Altitude and azimuth in degrees (azimuth from north, clockwise). */
data class AltAz(val alt: Double, val az: Double)

/** What is drawn and searched: the Sun, the Moon, the Milky Way core and the bright planets. */
enum class Target(val body: Body, private val en: String) {
    Sun(Body.Sun, "Sun"),
    Moon(Body.Moon, "Moon"),
    Core(Body.Star1, "Milky Way core"),
    Mercury(Body.Mercury, "Mercury"),
    Venus(Body.Venus, "Venus"),
    Mars(Body.Mars, "Mars"),
    Jupiter(Body.Jupiter, "Jupiter"),
    Saturn(Body.Saturn, "Saturn");

    val label: String get() = tr(en)

    companion object {
        val planets = listOf(Mercury, Venus, Mars, Jupiter, Saturn)
    }
}

/** Thin, testable layer over Astronomy Engine. All times are epoch milliseconds (UTC). */
object Sky {
    /** Galactic centre (Sgr A*), J2000. */
    const val CORE_RA_H = 17.76033
    const val CORE_DEC = -29.00781

    init {
        defineStar(Body.Star1, CORE_RA_H, CORE_DEC, 26_000.0)
    }

    /** Makes sure the Milky Way core is defined (the object's init does it). */
    fun ready() = Unit

    fun time(ms: Long): Time = Time.fromMillisecondsSince1970(ms)
    fun ms(t: Time): Long = t.toMillisecondsSince1970()

    fun altAz(target: Target, ms: Long, place: Place, refraction: Boolean = true): AltAz {
        ready()
        val t = time(ms)
        val obs = place.observer
        val eq = equator(target.body, t, obs, EquatorEpoch.OfDate, Aberration.Corrected)
        val h = horizon(t, obs, eq.ra, eq.dec, if (refraction) Refraction.Normal else Refraction.None)
        return AltAz(h.altitude, h.azimuth)
    }

    /** Altitude/azimuth of any J2000 RA (hours) / Dec (degrees) point, e.g. a meteor radiant. */
    fun altAzOf(raHours: Double, dec: Double, ms: Long, place: Place): AltAz {
        val t = time(ms)
        val v = Spherical(dec, raHours * 15.0, 1.0).toVector(t)
        val h = rotationEqjHor(t, place.observer).rotate(v).toHorizontal(Refraction.Normal)
        return AltAz(h.lat, h.lon)
    }

    /** Points of the galactic plane (the Milky Way band), b = 0, every [step] degrees of galactic longitude. */
    fun galacticPlane(ms: Long, place: Place, step: Int = 5): List<Pair<Int, AltAz>> {
        val t = time(ms)
        val rot = rotationGalEqj() combine rotationEqjHor(t, place.observer)
        return (0 until 360 step step).map { l ->
            val h = rot.rotate(Spherical(0.0, l.toDouble(), 1.0).toVector(t)).toHorizontal(Refraction.None)
            l to AltAz(h.lat, h.lon)
        }
    }

    /** Next rise (dir = +1) or set (dir = -1) after [fromMs] within [limitDays]; null if none. */
    fun riseSet(target: Target, place: Place, rise: Boolean, fromMs: Long, limitDays: Double = 1.0): Long? {
        ready()
        return try {
            searchRiseSet(target.body, place.observer, if (rise) Direction.Rise else Direction.Set, time(fromMs), limitDays)?.let(::ms)
        } catch (_: Exception) { null }
    }

    /** When the target crosses [altitude] going up (rise) or down. Altitude is geometric (no refraction). */
    fun crossing(target: Target, place: Place, rise: Boolean, altitude: Double, fromMs: Long, limitDays: Double = 1.0): Long? {
        ready()
        return try {
            searchAltitude(target.body, place.observer, if (rise) Direction.Rise else Direction.Set, time(fromMs), limitDays, altitude)?.let(::ms)
        } catch (_: Exception) { null }
    }

    /** Geocentric Moon distance in km. */
    fun moonDistanceKm(ms: Long): Double = io.github.cosinekitty.astronomy.geoMoon(time(ms)).length() * KM_PER_AU

    /** Moon phase angle: 0 new, 90 first quarter, 180 full, 270 last quarter. */
    fun moonPhaseAngle(ms: Long): Double = io.github.cosinekitty.astronomy.moonPhase(time(ms))

    /** Lit fraction of the Moon, 0..1. */
    fun moonIllumination(ms: Long): Double = io.github.cosinekitty.astronomy.illumination(Body.Moon, time(ms)).phaseFraction

    /** Angular distance between two directions, degrees. */
    fun separation(a: AltAz, b: AltAz): Double {
        val r = Math.PI / 180
        val c = sin(a.alt * r) * sin(b.alt * r) + cos(a.alt * r) * cos(b.alt * r) * cos((a.az - b.az) * r)
        return acos(c.coerceIn(-1.0, 1.0)) / r
    }

    /** Local midnight-to-midnight bounds of [date] in [zone]. */
    fun dayBounds(date: LocalDate, zone: ZoneId): Pair<Long, Long> =
        date.atStartOfDay(zone).toInstant().toEpochMilli() to date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun localDate(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** 16-point compass name of an azimuth. */
    fun compass(az: Double): String {
        val names = if (com.polemarxos.nightframe.i18n.Lang.greek)
            arrayOf("Β", "ΒΒΑ", "ΒΑ", "ΑΒΑ", "Α", "ΑΝΑ", "ΝΑ", "ΝΝΑ", "Ν", "ΝΝΔ", "ΝΔ", "ΔΝΔ", "Δ", "ΔΒΔ", "ΒΔ", "ΒΒΔ")
        else arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val a = ((az % 360) + 360) % 360
        return names[((a + 11.25) / 22.5).toInt() % 16]
    }

    fun nearlyEqual(a: Double, b: Double, eps: Double) = abs(a - b) <= eps
}

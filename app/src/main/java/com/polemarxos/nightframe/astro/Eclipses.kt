package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import io.github.cosinekitty.astronomy.EclipseKind
import io.github.cosinekitty.astronomy.globalSolarEclipsesAfter
import io.github.cosinekitty.astronomy.lunarEclipsesAfter
import io.github.cosinekitty.astronomy.searchLocalSolarEclipse
import kotlin.math.roundToInt

enum class Visibility(private val en: String) {
    Full("Visible from here"), Partly("Partly visible"), None("Not visible from here");
    val label: String get() = tr(en)
}

/** A lunar or solar eclipse and how it looks from the chosen place. */
data class Eclipse(
    val solar: Boolean,
    val kind: EclipseKind,
    val peak: Long,
    /** Lunar: fraction of the Moon in the umbra at peak (obscuration); solar: global obscuration. */
    val obscuration: Double,
    /** Local contact times (start/end of the visible phases). */
    val partialStart: Long?,
    val partialEnd: Long?,
    val totalStart: Long?,
    val totalEnd: Long?,
    val penumbralStart: Long?,
    val penumbralEnd: Long?,
    /** Local view. */
    val visibility: Visibility,
    val localKind: EclipseKind?,
    val localObscuration: Double,
    /** Altitude of the Moon (lunar) or the Sun (solar) at the local peak. */
    val localAltitude: Double,
    val localPeak: Long,
    /** Solar total/annular eclipses: where the shadow's centre is at the peak. */
    val centerLat: Double?,
    val centerLon: Double?,
) {
    val title: String get() = when {
        solar -> when (kind) {
            EclipseKind.Total -> tr("Total solar eclipse")
            EclipseKind.Annular -> tr("Annular solar eclipse")
            else -> tr("Partial solar eclipse")
        }
        else -> when (kind) {
            EclipseKind.Total -> tr("Total lunar eclipse · Blood moon")
            EclipseKind.Partial -> tr("Partial lunar eclipse")
            else -> tr("Penumbral lunar eclipse")
        }
    }

    /** "Partial here: 64% of the Sun covered" */
    val localSummary: String get() = when {
        visibility == Visibility.None -> tr("Not visible from here")
        solar -> {
            val pct = (localObscuration * 100).roundToInt()
            when (localKind) {
                EclipseKind.Total -> tr("Total here")
                EclipseKind.Annular -> tr("Ring of fire here ({0}% covered)", pct)
                else -> tr("Partial here: {0}% of the Sun covered", pct)
            }
        }
        else -> visibility.label
    }

    val bloodMoon get() = !solar && kind == EclipseKind.Total
}

object Eclipses {
    private const val MIN = 60_000L

    /** Lunar eclipses after [fromMs] for [years]. */
    fun lunar(fromMs: Long, years: Int, place: Place): List<Eclipse> {
        val end = fromMs + (years * 365.25 * 86_400_000L).toLong()
        return lunarEclipsesAfter(Sky.time(fromMs)).takeWhile { Sky.ms(it.peak) < end }.map { e ->
            val peak = Sky.ms(e.peak)
            fun at(sd: Double, sign: Int): Long? = if (sd > 0) peak + sign * (sd * MIN).toLong() else null
            val pS = at(e.sdPartial, -1); val pE = at(e.sdPartial, 1)
            val tS = at(e.sdTotal, -1); val tE = at(e.sdTotal, 1)
            val nS = at(e.sdPenum, -1); val nE = at(e.sdPenum, 1)
            // Visible when the Moon is above the horizon during the main phase (umbral if any, else penumbral)
            val mainS = tS ?: pS ?: nS ?: peak
            val mainE = tE ?: pE ?: nE ?: peak
            val samples = (0..12).map { mainS + (mainE - mainS) * it / 12 }
            val up = samples.count { Sky.altAz(Target.Moon, it, place).alt > 0 }
            val vis = when (up) { samples.size -> Visibility.Full; 0 -> Visibility.None; else -> Visibility.Partly }
            Eclipse(
                false, e.kind, peak, e.obscuration, pS, pE, tS, tE, nS, nE,
                vis, if (vis == Visibility.None) null else e.kind, e.obscuration, Sky.altAz(Target.Moon, peak, place).alt, peak, null, null,
            )
        }.toList()
    }

    /** Solar eclipses after [fromMs] for [years], with the local circumstances when the Sun is up. */
    fun solar(fromMs: Long, years: Int, place: Place): List<Eclipse> {
        val end = fromMs + (years * 365.25 * 86_400_000L).toLong()
        return globalSolarEclipsesAfter(Sky.time(fromMs)).takeWhile { Sky.ms(it.peak) < end }.map { g ->
            val peak = Sky.ms(g.peak)
            // Local view: the first eclipse seen from here after a day before the global peak, if it is this one
            val local = try {
                searchLocalSolarEclipse(Sky.time(peak - 86_400_000L), place.observer).takeIf { kotlin.math.abs(Sky.ms(it.peak.time) - peak) < 86_400_000L }
            } catch (_: Exception) { null }
            if (local == null) {
                Eclipse(true, g.kind, peak, g.obscuration, null, null, null, null, null, null, Visibility.None, null, 0.0,
                    Sky.altAz(Target.Sun, peak, place).alt, peak, g.latitude.takeIf { g.kind != EclipseKind.Partial }, g.longitude.takeIf { g.kind != EclipseKind.Partial })
            } else {
                val begin = local.partialBegin; val fin = local.partialEnd
                val vis = when {
                    local.peak.altitude <= 0 && begin.altitude <= 0 && fin.altitude <= 0 -> Visibility.None
                    local.peak.altitude > 0 && begin.altitude > 0 && fin.altitude > 0 -> Visibility.Full
                    else -> Visibility.Partly
                }
                Eclipse(
                    true, g.kind, peak, g.obscuration,
                    Sky.ms(begin.time), Sky.ms(fin.time), local.totalBegin?.time?.let(Sky::ms), local.totalEnd?.time?.let(Sky::ms), null, null,
                    vis, if (vis == Visibility.None) null else local.kind, local.obscuration, local.peak.altitude, Sky.ms(local.peak.time),
                    g.latitude.takeIf { g.kind != EclipseKind.Partial }, g.longitude.takeIf { g.kind != EclipseKind.Partial },
                )
            }
        }.toList()
    }

    fun all(fromMs: Long, years: Int, place: Place): List<Eclipse> = (lunar(fromMs, years, place) + solar(fromMs, years, place)).sortedBy { it.peak }
}

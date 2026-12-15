package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import io.github.cosinekitty.astronomy.ApsisKind
import io.github.cosinekitty.astronomy.lunarApsidesAfter
import io.github.cosinekitty.astronomy.moonQuartersAfter
import io.github.cosinekitty.astronomy.searchMoonPhase
import java.time.LocalDate
import java.time.ZoneId

/** The Moon at one moment, seen from a place. */
data class MoonNow(
    val ms: Long,
    val phaseAngle: Double,
    val illumination: Double,
    val ageDays: Double,
    val distanceKm: Double,
    val pos: AltAz,
) {
    val waxing get() = phaseAngle < 180
    val phaseName get() = tr(MoonCalc.phaseName(phaseAngle))
    val percent get() = (illumination * 100).let { if (it > 99.5 && it < 100) 99 else Math.round(it).toInt() }
}

enum class Quarter(private val en: String) {
    New("New moon"), First("First quarter"), Full("Full moon"), Last("Last quarter");
    val label: String get() = tr(en)
}

/** One main phase of the Moon; full moons carry their extra names. */
data class PhaseEvent(
    val quarter: Quarter,
    val ms: Long,
    val distanceKm: Double,
    val supermoon: Boolean = false,
    val micromoon: Boolean = false,
    val blueMoon: Boolean = false,
    val name: String? = null,
) {
    /** "Full moon · Supermoon · Blue moon" */
    val title: String get() = buildList {
        add(name?.let { tr(it) } ?: quarter.label)
        if (supermoon) add(tr("Supermoon"))
        if (micromoon) add(tr("Micromoon"))
        if (blueMoon) add(tr("Blue moon"))
    }.joinToString(" · ")
}

/** A moonrise or moonset. */
data class MoonEvent(val rise: Boolean, val ms: Long, val az: Double)

object MoonCalc {
    /** Supermoon: a full moon closer than about 363,000 km (within ~10% of the closest approach); micromoon: farther than 405,000 km. */
    const val SUPER_KM = 363_000.0
    const val MICRO_KM = 405_000.0
    const val SYNODIC = 29.530588853

    fun now(ms: Long, place: Place): MoonNow {
        val angle = Sky.moonPhaseAngle(ms)
        val lastNew = searchMoonPhase(0.0, Sky.time(ms - 31L * 86_400_000), 31.0)?.let(Sky::ms)
        // The search returns the first new moon after the start: step forward until the last one before [ms].
        var age = angle / 360.0 * SYNODIC
        if (lastNew != null) {
            var n: Long = lastNew
            while (true) {
                val next = searchMoonPhase(0.0, Sky.time(n + 86_400_000), 31.0)?.let(Sky::ms) ?: break
                if (next > ms) break
                n = next
            }
            if (n <= ms) age = (ms - n) / 86_400_000.0
        }
        return MoonNow(ms, angle, Sky.moonIllumination(ms), age, Sky.moonDistanceKm(ms), Sky.altAz(Target.Moon, ms, place))
    }

    fun phaseName(angle: Double): String {
        val a = ((angle % 360) + 360) % 360
        return when {
            a < 6 || a >= 354 -> "New moon"
            a < 84 -> "Waxing crescent"
            a < 96 -> "First quarter"
            a < 174 -> "Waxing gibbous"
            a < 186 -> "Full moon"
            a < 264 -> "Waning gibbous"
            a < 276 -> "Last quarter"
            else -> "Waning crescent"
        }
    }

    /** Traditional (northern hemisphere) name of a full moon by month; Harvest Moon = the one closest to the September equinox. */
    fun fullMoonName(ms: Long, zone: ZoneId): String {
        val d = Sky.localDate(ms, zone)
        val equinox = LocalDate.of(d.year, 9, 22)
        val days = java.time.temporal.ChronoUnit.DAYS.between(equinox, d)
        if (days in -15..14) return "Harvest Moon"
        if (d.monthValue == 10 && days in 15..45) return "Hunter's Moon"
        return when (d.monthValue) {
            1 -> "Wolf Moon"; 2 -> "Snow Moon"; 3 -> "Worm Moon"; 4 -> "Pink Moon"; 5 -> "Flower Moon"; 6 -> "Strawberry Moon"
            7 -> "Buck Moon"; 8 -> "Sturgeon Moon"; 9 -> "Corn Moon"; 10 -> "Hunter's Moon"; 11 -> "Beaver Moon"; else -> "Cold Moon"
        }
    }

    /** The main phases from [fromMs] for [days], with supermoon / micromoon / blue moon / names on full moons. */
    fun phases(fromMs: Long, days: Int, zone: ZoneId): List<PhaseEvent> {
        val end = fromMs + days * 86_400_000L
        // Start a month early so that the blue-moon check knows the earlier full moon of the same month
        val raw = moonQuartersAfter(Sky.time(fromMs - 32L * 86_400_000)).map { Quarter.entries[it.quarter] to Sky.ms(it.time) }
            .takeWhile { it.second < end }.toList()
        val fullsByMonth = raw.filter { it.first == Quarter.Full }.groupBy { Sky.localDate(it.second, zone).withDayOfMonth(1) }
        return raw.filter { it.second >= fromMs }.map { (q, t) ->
            val dist = Sky.moonDistanceKm(t)
            val full = q == Quarter.Full
            val month = fullsByMonth[Sky.localDate(t, zone).withDayOfMonth(1)].orEmpty()
            PhaseEvent(
                q, t, dist,
                supermoon = full && dist < SUPER_KM,
                micromoon = full && dist > MICRO_KM,
                blueMoon = q == Quarter.Full && month.size >= 2 && month[1].second == t,
                name = if (q == Quarter.Full) fullMoonName(t, zone) else null,
            )
        }
    }

    fun nextFull(fromMs: Long, zone: ZoneId): PhaseEvent? = phases(fromMs, 40, zone).firstOrNull { it.quarter == Quarter.Full }

    /** Perigee (closest) and apogee times, for the calendar. */
    fun apsides(fromMs: Long, days: Int): List<Pair<Boolean, Pair<Long, Double>>> {
        val end = fromMs + days * 86_400_000L
        return lunarApsidesAfter(Sky.time(fromMs)).takeWhile { Sky.ms(it.time) < end }
            .map { (it.kind == ApsisKind.Pericenter) to (Sky.ms(it.time) to it.distanceAu * io.github.cosinekitty.astronomy.KM_PER_AU) }.toList()
    }

    /** Moonrises and moonsets between [fromMs] and [toMs]. */
    fun events(place: Place, fromMs: Long, toMs: Long): List<MoonEvent> {
        val out = mutableListOf<MoonEvent>()
        for (rise in listOf(true, false)) {
            var t = fromMs
            while (t < toMs) {
                val e = Sky.riseSet(Target.Moon, place, rise, t, (toMs - t) / 86_400_000.0 + 0.01) ?: break
                if (e >= toMs) break
                out += MoonEvent(rise, e, Sky.altAz(Target.Moon, e, place).az)
                t = e + 60_000
            }
        }
        return out.sortedBy { it.ms }
    }

    /** Moon events of a local day and the following morning (for night planning). */
    fun eventsForNight(date: LocalDate, zone: ZoneId, place: Place): List<MoonEvent> {
        val (start, end) = Sky.dayBounds(date, zone)
        return events(place, start, end + 12 * 3_600_000L)
    }
}

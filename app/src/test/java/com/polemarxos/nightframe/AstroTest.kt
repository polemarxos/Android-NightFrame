package com.polemarxos.nightframe

import com.polemarxos.nightframe.astro.CloudHour
import com.polemarxos.nightframe.astro.Eclipses
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Scoring
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.SkyEvents
import com.polemarxos.nightframe.astro.SunDay
import com.polemarxos.nightframe.astro.Target
import com.polemarxos.nightframe.astro.Visibility
import io.github.cosinekitty.astronomy.EclipseKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class AstroTest {
    private val athens = Place(37.9838, 23.7275, 70.0, "Athens")
    private val zone = ZoneId.of("Europe/Athens")
    private fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
    private fun near(expected: Long, actual: Long?, minutes: Int) {
        assertNotNull(actual)
        assertTrue("off by ${(actual!! - expected) / 60_000} min", abs(actual - expected) <= minutes * 60_000L)
    }

    @Test fun sunriseAthensSolstice() {
        val d = SunDay.of(LocalDate.of(2026, 6, 21), zone, athens)
        // Athens, 21 June 2026: sunrise about 06:02, sunset about 20:51 (EEST, UTC+3)
        near(utc(2026, 6, 21, 3, 2), d.sunrise, 4)
        near(utc(2026, 6, 21, 17, 51), d.sunset, 4)
        assertTrue(d.eveningGolden.ok && d.eveningBlue.ok && d.night.ok)
        assertTrue(d.eveningGolden.end!! <= d.eveningBlue.start!!)
        assertTrue(d.noonAltitude in 74.0..76.5)
        // Sunrise azimuth at the solstice is far to the north-east
        assertTrue(d.sunriseAz!! in 55.0..65.0)
    }

    @Test fun fullMoonsAndBlueMoon2026() {
        val phases = MoonCalc.phases(utc(2026, 1, 1, 0, 0), 365, zone)
        val fulls = phases.filter { it.quarter == Quarter.Full }
        assertEquals(13, fulls.size)
        // 3 Jan 2026, 10:03 UTC: a supermoon
        near(utc(2026, 1, 3, 10, 3), fulls.first().ms, 15)
        assertTrue(fulls.first().supermoon)
        assertEquals("Wolf Moon", fulls.first().name)
        // May 2026 has two full moons: the second (31 May) is a blue moon
        val blue = fulls.filter { it.blueMoon }
        assertEquals(1, blue.size)
        assertEquals(LocalDate.of(2026, 5, 31), Sky.localDate(blue[0].ms, zone))
        // 24 Dec 2026 is the closest full moon of the year; 2026 has three supermoons (Jan, Nov, Dec)
        val dec = fulls.last()
        assertEquals(12, Sky.localDate(dec.ms, zone).monthValue)
        assertTrue(dec.supermoon)
        assertEquals(3, fulls.count { it.supermoon })
        assertTrue(fulls.any { it.micromoon })
        assertEquals("Harvest Moon", fulls.first { Sky.localDate(it.ms, zone).monthValue == 9 }.name)
    }

    @Test fun moonNow() {
        val m = MoonCalc.now(utc(2026, 1, 3, 10, 3), athens)
        assertTrue(m.illumination > 0.99)
        assertEquals("Full moon", m.phaseName)
        assertTrue(m.ageDays in 14.0..15.5)
        assertTrue(m.distanceKm in 356_000.0..365_000.0)
    }

    @Test fun lunarEclipses() {
        val list = Eclipses.lunar(utc(2026, 1, 1, 0, 0), 1, athens)
        // 3 Mar 2026: total lunar eclipse, peak about 11:33 UTC (daytime in Greece: not visible)
        val march = list.first()
        assertEquals(EclipseKind.Total, march.kind)
        assertTrue(march.bloodMoon)
        near(utc(2026, 3, 3, 11, 33), march.peak, 10)
        assertEquals(Visibility.None, march.visibility)
        assertTrue(march.totalStart!! < march.peak && march.totalEnd!! > march.peak)
    }

    @Test fun solarEclipse2026Spain() {
        val oviedo = Place(43.36, -5.85, 230.0)
        val e = Eclipses.solar(utc(2026, 8, 1, 0, 0), 1, oviedo).first()
        assertEquals(EclipseKind.Total, e.kind)
        near(utc(2026, 8, 12, 17, 46), e.peak, 15)
        assertEquals(EclipseKind.Total, e.localKind)
        assertNotNull(e.totalStart)
        // From Athens the same eclipse is partial (low in the evening sky) or not seen
        val fromAthens = Eclipses.solar(utc(2026, 8, 1, 0, 0), 1, athens).first()
        assertTrue(fromAthens.localKind == null || fromAthens.localKind == EclipseKind.Partial)
    }

    @Test fun milkyWaySeason() {
        // 15 June 2026 is a new moon: the core is up all night
        val june = MilkyWay.night(LocalDate.of(2026, 6, 15), zone, athens)
        assertTrue(june.visible)
        assertTrue("rating ${june.rating}", june.rating >= 70)
        assertTrue(june.bestAlt in 20.0..24.0) // 90 - 38 - 29 = 23° at most
        assertTrue(Sky.compass(june.bestAz).contains("S"))
        // In mid December the core is behind the Sun
        val dec = MilkyWay.night(LocalDate.of(2026, 12, 15), zone, athens)
        assertFalse(dec.visible)
        assertEquals("Not visible", dec.label)
    }

    @Test fun showers() {
        val peaks = SkyEvents.showerPeaks(utc(2026, 1, 1, 0, 0), 365, athens)
        assertEquals(10, peaks.size)
        val per = peaks.first { it.shower.name == "Perseids" }
        val d = Sky.localDate(per.peak, zone)
        assertEquals(8, d.monthValue); assertTrue(d.dayOfMonth in 12..13)
        val gem = peaks.first { it.shower.name == "Geminids" }
        assertTrue(Sky.localDate(gem.peak, zone).dayOfMonth in 13..15)
        assertTrue(gem.radiantAlt > 60)
    }

    @Test fun planetsAndConjunctions() {
        val p = SkyEvents.planets(LocalDate.of(2026, 1, 10), zone, athens)
        assertEquals(5, p.size)
        // Jupiter is at opposition in January 2026: bright and up all night
        val j = p.first { it.target == Target.Jupiter }
        assertTrue(j.visible); assertTrue(j.magnitude < -2.3)
        val c = SkyEvents.conjunctions(utc(2026, 1, 1, 0, 0), 60, athens)
        // The Moon passes every planet once a month
        assertTrue(c.count { it.a == Target.Moon } >= 4)
    }

    @Test fun score() {
        val date = LocalDate.of(2026, 6, 15)
        val clear = Scoring.night(date, zone, athens, null)
        assertTrue(clear.score >= 90)
        assertFalse(clear.withClouds)
        val start = date.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val cloudy = (0..14).map { CloudHour(start + it * 3_600_000L, 100, 100, 50, 20, 90, 20.0, 5.0) }
        val bad = Scoring.night(date, zone, athens, cloudy)
        assertTrue(bad.withClouds); assertTrue(bad.score < 5)
        // Full moon night scores lower than a new moon night
        val full = Scoring.night(LocalDate.of(2026, 6, 29), zone, athens, null)
        assertTrue(full.score < clear.score)
    }

    @Test fun forecastParse() {
        val json = """{"hourly":{"time":[1781550000,1781553600],"cloud_cover":[10,null],"cloud_cover_low":[0,5],"cloud_cover_mid":[5,0],"cloud_cover_high":[10,0],"relative_humidity_2m":[60,61],"temperature_2m":[21.5,20.1],"wind_speed_10m":[4.2,3.0]}}"""
        val h = Scoring.parseForecast(json)
        assertEquals(1, h.size)
        assertEquals(1781550000000L, h[0].ms)
        assertEquals(10, h[0].total)
    }

    @Test fun compassAndGalaxy() {
        assertEquals("N", Sky.compass(359.0)); assertEquals("E", Sky.compass(91.0)); assertEquals("SSW", Sky.compass(200.0))
        val pts = Sky.galacticPlane(utc(2026, 6, 15, 22, 0), athens)
        assertEquals(72, pts.size)
        // At midnight in June the band rises from the south: the core (l = 0) is above the horizon
        assertTrue(pts.first().second.alt > 0)
    }
}

package com.polemarxos.nightframe.astro

import com.polemarxos.nightframe.i18n.tr
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/** Hourly cloud forecast (Open-Meteo). */
data class CloudHour(val ms: Long, val total: Int, val low: Int, val mid: Int, val high: Int, val humidity: Int?, val tempC: Double?, val windKmh: Double?)

/** One hour of the night with its share of the score. */
data class ScoreHour(val ms: Long, val score: Int, val cloud: Int?, val moonUp: Boolean, val dark: Boolean)

/** 0-100 rating of a night for sky photography. */
data class NightScore(
    val date: LocalDate,
    val score: Int,
    val hours: List<ScoreHour>,
    /** True when cloud data was available for the night. */
    val withClouds: Boolean,
    val bestMs: Long?,
    val avgCloud: Int?,
) {
    val label get() = when {
        score >= 80 -> tr("Excellent")
        score >= 60 -> tr("Good")
        score >= 40 -> tr("Fair")
        score >= 20 -> tr("Poor")
        else -> tr("Bad")
    }
}

object Scoring {
    /**
     * Each hour from local 18:00 to 06:00: darkness × moonlight × clouds. The night's score is the mean of its
     * best three hours, so one clear dark gap is enough for a good night.
     */
    fun night(date: LocalDate, zone: ZoneId, place: Place, clouds: List<CloudHour>?): NightScore {
        val start = date.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val byHour = clouds?.associateBy { it.ms / 3_600_000L }
        val hours = (0..12).map { i ->
            val t = start + i * 3_600_000L
            val sun = Sky.altAz(Target.Sun, t, place, refraction = false).alt
            val dark = when {
                sun <= -18 -> 1.0
                sun <= -12 -> 0.6
                sun <= -6 -> 0.25
                else -> 0.0
            }
            val moonAlt = Sky.altAz(Target.Moon, t, place, refraction = false).alt
            val ill = Sky.moonIllumination(t)
            val moonUp = moonAlt > 0
            // A high full moon costs most; a moon just above the horizon less
            val moonCost = if (moonUp) ill * (0.55 + 0.35 * minOf(moonAlt, 40.0) / 40.0) else 0.0
            val cloud = byHour?.get(t / 3_600_000L)
            // Low clouds block everything; high thin clouds only partly
            val cloudCost = cloud?.let { minOf(1.0, (it.low * 1.0 + it.mid * 0.8 + it.high * 0.45) / 100.0).coerceAtLeast(it.total / 100.0 * 0.6) }
            val s = 100 * dark * (1 - moonCost) * (1 - (cloudCost ?: 0.0))
            ScoreHour(t, s.toInt().coerceIn(0, 100), cloud?.total, moonUp, sun <= -18)
        }
        val top = hours.sortedByDescending { it.score }.take(3)
        val score = if (top.isEmpty()) 0 else top.sumOf { it.score } / top.size
        val dark = hours.filter { it.dark }
        val withClouds = byHour != null && hours.any { it.cloud != null }
        return NightScore(
            date, score, hours, withClouds, hours.maxByOrNull { it.score }?.takeIf { it.score > 0 }?.ms,
            if (withClouds) dark.mapNotNull { it.cloud }.takeIf { it.isNotEmpty() }?.average()?.toInt() else null,
        )
    }

    /** Open-Meteo forecast URL (no key needed). */
    fun forecastUrl(place: Place) =
        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&hourly=cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,relative_humidity_2m,temperature_2m,wind_speed_10m&forecast_days=8&timeformat=unixtime&timezone=UTC"
            .format(java.util.Locale.US, place.lat, place.lon)

    fun parseForecast(json: String): List<CloudHour> {
        val h = JSONObject(json).getJSONObject("hourly")
        val time = h.getJSONArray("time")
        fun ints(name: String) = h.optJSONArray(name)
        val tot = ints("cloud_cover"); val low = ints("cloud_cover_low"); val mid = ints("cloud_cover_mid"); val high = ints("cloud_cover_high")
        val hum = ints("relative_humidity_2m"); val temp = ints("temperature_2m"); val wind = ints("wind_speed_10m")
        return (0 until time.length()).mapNotNull { i ->
            if (tot == null || tot.isNull(i)) return@mapNotNull null
            CloudHour(
                time.getLong(i) * 1000, tot.optInt(i), low?.optInt(i) ?: 0, mid?.optInt(i) ?: 0, high?.optInt(i) ?: 0,
                hum?.takeIf { !it.isNull(i) }?.optInt(i), temp?.takeIf { !it.isNull(i) }?.optDouble(i), wind?.takeIf { !it.isNull(i) }?.optDouble(i),
            )
        }
    }
}

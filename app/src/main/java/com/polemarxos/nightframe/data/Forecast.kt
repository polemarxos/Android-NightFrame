package com.polemarxos.nightframe.data

import android.content.Context
import com.polemarxos.nightframe.BuildConfig
import com.polemarxos.nightframe.astro.CloudHour
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.Scoring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Cloud forecast from Open-Meteo (free, no key), cached for 2 hours per place. */
object Forecast {
    private const val MAX_AGE = 2 * 3_600_000L

    private fun key(p: Place) = String.format(Locale.US, "%.2f,%.2f", p.lat, p.lon)

    /** Cached hours for [place] if any (even old ones are better than nothing offline). */
    fun cached(ctx: Context, place: Place): List<CloudHour>? {
        val prefs = Prefs(ctx)
        if (prefs.forecastKey != key(place)) return null
        return prefs.forecastJson?.let { runCatching { Scoring.parseForecast(it) }.getOrNull() }
    }

    /** Fresh hours, downloading when the cache is old; null when offline and nothing is cached. */
    suspend fun get(ctx: Context, place: Place, force: Boolean = false): List<CloudHour>? = withContext(Dispatchers.IO) {
        val prefs = Prefs(ctx)
        val k = key(place)
        if (!force && prefs.forecastKey == k && System.currentTimeMillis() - prefs.forecastAt < MAX_AGE) {
            cached(ctx, place)?.let { return@withContext it }
        }
        try {
            val c = (URL(Scoring.forecastUrl(place)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("User-Agent", "NightFrame-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (c.responseCode != 200) throw RuntimeException("Open-Meteo answered ${c.responseCode}")
                val json = c.inputStream.bufferedReader().readText()
                val hours = Scoring.parseForecast(json)
                prefs.forecastJson = json; prefs.forecastAt = System.currentTimeMillis(); prefs.forecastKey = k
                hours
            } finally { c.disconnect() }
        } catch (_: Exception) {
            cached(ctx, place)
        }
    }
}

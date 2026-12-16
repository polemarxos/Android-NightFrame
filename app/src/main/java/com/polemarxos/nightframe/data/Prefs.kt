package com.polemarxos.nightframe.data

import android.content.Context
import com.polemarxos.nightframe.astro.Place

/** Settings and the chosen location. */
class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("nightframe", Context.MODE_PRIVATE)

    var place: Place?
        get() = if (!p.contains("latBits")) null else Place(
            java.lang.Double.longBitsToDouble(p.getLong("latBits", 0L)),
            java.lang.Double.longBitsToDouble(p.getLong("lonBits", 0L)),
            p.getFloat("elev", 0f).toDouble(),
            p.getString("placeName", "") ?: "",
        )
        set(v) {
            p.edit().apply {
                if (v == null) { remove("latBits"); remove("lonBits"); remove("elev"); remove("placeName") }
                else {
                    putLong("latBits", v.lat.toRawBits()); putLong("lonBits", v.lon.toRawBits())
                    putFloat("elev", v.elevation.toFloat()); putString("placeName", v.name)
                }
            }.apply()
        }

    /** Follow the phone's location (refreshed when the app opens) instead of a fixed spot. */
    var autoLocation: Boolean
        get() = p.getBoolean("autoLocation", true)
        set(v) = p.edit().putBoolean("autoLocation", v).apply()

    var notifyGoodNight: Boolean
        get() = p.getBoolean("nGood", true)
        set(v) = p.edit().putBoolean("nGood", v).apply()
    var notifyFullMoon: Boolean
        get() = p.getBoolean("nFull", true)
        set(v) = p.edit().putBoolean("nFull", v).apply()
    var notifyEclipse: Boolean
        get() = p.getBoolean("nEclipse", true)
        set(v) = p.edit().putBoolean("nEclipse", v).apply()
    var notifyMeteors: Boolean
        get() = p.getBoolean("nMeteors", true)
        set(v) = p.edit().putBoolean("nMeteors", v).apply()
    var notifyGolden: Boolean
        get() = p.getBoolean("nGolden", false)
        set(v) = p.edit().putBoolean("nGolden", v).apply()
    /** Night score (0-100) that counts as a good night for the alert. */
    var goodScore: Int
        get() = p.getInt("goodScore", 70)
        set(v) = p.edit().putInt("goodScore", v).apply()
    /** Minutes before moonrise / golden hour for the reminders. */
    var leadMinutes: Int
        get() = p.getInt("lead", 30)
        set(v) = p.edit().putInt("lead", v).apply()

    /** "auto" (the phone's language), "en" or "el". */
    var language: String
        get() = p.getString("language", "auto") ?: "auto"
        set(v) = p.edit().putString("language", v).apply()

    var checkUpdates: Boolean
        get() = p.getBoolean("checkUpdates", true)
        set(v) = p.edit().putBoolean("checkUpdates", v).apply()

    /** Cached Open-Meteo answer and where/when it was fetched. */
    var forecastJson: String?
        get() = p.getString("fcJson", null)
        set(v) = p.edit().putString("fcJson", v).apply()
    var forecastAt: Long
        get() = p.getLong("fcAt", 0L)
        set(v) = p.edit().putLong("fcAt", v).apply()
    var forecastKey: String
        get() = p.getString("fcKey", "") ?: ""
        set(v) = p.edit().putString("fcKey", v).apply()

    /** How often the home screen widgets refresh, in minutes. */
    var widgetRefresh: Int
        get() = p.getInt("widgetRefresh", 60)
        set(v) = p.edit().putInt("widgetRefresh", v).apply()

    /** Saved after the first launch so the welcome card shows only once. */
    var welcomed: Boolean
        get() = p.getBoolean("welcomed", false)
        set(v) = p.edit().putBoolean("welcomed", v).apply()
}

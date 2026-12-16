package com.polemarxos.nightframe.widget

import com.polemarxos.nightframe.astro.Place
import java.net.URLDecoder
import java.net.URLEncoder

/** The look and content of one home screen widget, chosen in its settings screen. */
data class WStyle(
    /** Index into [BACKGROUNDS]. */
    val bg: Int = 0,
    /** 0 = see-through, 100 = solid. */
    val opacity: Int = 95,
    /** Index into [TEXTS]. */
    val text: Int = 0,
    /** 0 round, 1 slightly round, 2 square. */
    val corners: Int = 0,
    /** 0 small, 1 normal, 2 large. */
    val size: Int = 1,
    /** Items switched off (keys from [Widgets.items]); new items show by default. */
    val hide: Set<String> = emptySet(),
    /** 0 date and countdown, 1 date only, 2 countdown only. */
    val dates: Int = 0,
    /** A fixed place for this widget; null follows the app's location. */
    val place: Place? = null,
    /** Tab opened on tap (a Tab name); empty = the widget's own page. */
    val tap: String = "",
) {
    fun shows(key: String) = key !in hide

    fun encode(): String = buildList {
        add("bg=$bg"); add("op=$opacity"); add("tx=$text"); add("co=$corners"); add("sz=${this@WStyle.size}"); add("dt=$dates")
        if (hide.isNotEmpty()) add("hide=" + hide.sorted().joinToString(","))
        place?.let { add("lat=${it.lat}"); add("lon=${it.lon}"); add("el=${it.elevation}"); add("pn=" + URLEncoder.encode(it.name, "UTF-8")) }
        if (tap.isNotEmpty()) add("tap=$tap")
    }.joinToString(";")

    companion object {
        /** Background colours (ARGB); 0 is the night-sky gradient. */
        val BACKGROUNDS = intArrayOf(0, 0xFF000000.toInt(), 0xFF1F2430.toInt(), 0xFF0B1D3A.toInt(), 0xFF2E1065.toInt(),
            0xFF0F2E25.toInt(), 0xFF3B0D0D.toInt(), 0xFFF4F1EA.toInt(), 1 /* phone's colours */)
        val BG_NAMES = listOf("Night sky", "Black", "Graphite", "Navy", "Purple", "Forest", "Dark red", "Light", "Phone's colours")
        const val BG_SYSTEM = 8

        /** Text colours: main, grey and accent; Classic keeps the designed colours, System uses the phone's. */
        val TEXT_NAMES = listOf("Classic", "White", "Gold", "Teal", "Dark", "Phone's colours")
        val TEXTS = listOf(
            intArrayOf(0, 0, 0),
            intArrayOf(0xFFFFFFFF.toInt(), 0xB3FFFFFF.toInt(), 0xE6FFFFFF.toInt()),
            intArrayOf(0xFFFFF1D6.toInt(), 0xB3FFE2A8.toInt(), 0xFFFFC266.toInt()),
            intArrayOf(0xFFE6FFFB.toInt(), 0xB3A7E9E1.toInt(), 0xFF4FD1C5.toInt()),
            intArrayOf(0xFF111827.toInt(), 0xB3374151.toInt(), 0xFF5B21B6.toInt()),
            intArrayOf(0, 0, 0),
        )
        const val TEXT_CLASSIC = 0
        const val TEXT_SYSTEM = 5

        /** What each widget can show or hide: key and English label. */
        fun items(kind: Widgets.Kind): List<Pair<String, String>> = when (kind) {
            Widgets.Kind.Moon -> listOf("full" to "Next full moon", "rise" to "Moonrise and moonset")
            Widgets.Kind.Tonight -> listOf("sunset" to "Sunset", "golden" to "Golden hour", "milky" to "Milky Way", "moon" to "Moon",
                "full" to "Next full moon", "solar" to "Solar eclipse", "lunar" to "Lunar eclipse")
            Widgets.Kind.Events -> listOf("solar" to "Solar eclipses", "lunar" to "Lunar eclipses", "full" to "Full moons", "meteors" to "Meteor showers",
                "title" to "Title", "names" to "Names next to pictures")
            Widgets.Kind.Next -> emptyList()
        }

        /** Tabs a widget can open, with their English names; "" is the widget's own page. */
        val TAPS = listOf("" to "Its own page", "Tonight" to "Tonight", "Moon" to "Moon", "MilkyWay" to "Milky Way", "Events" to "Events", "Planner" to "Plan")

        fun decode(s: String?): WStyle {
            if (s.isNullOrBlank()) return WStyle()
            val m = s.split(";").mapNotNull { kv -> kv.indexOf('=').takeIf { it > 0 }?.let { kv.substring(0, it) to kv.substring(it + 1) } }.toMap()
            fun int(k: String, def: Int, max: Int) = m[k]?.toIntOrNull()?.coerceIn(0, max) ?: def
            val lat = m["lat"]?.toDoubleOrNull(); val lon = m["lon"]?.toDoubleOrNull()
            return WStyle(
                bg = int("bg", 0, BACKGROUNDS.size - 1), opacity = int("op", 95, 100), text = int("tx", 0, TEXTS.size - 1),
                corners = int("co", 0, 2), size = int("sz", 1, 2),
                hide = m["hide"]?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                dates = int("dt", 0, 2),
                place = if (lat != null && lon != null) Place(lat, lon, m["el"]?.toDoubleOrNull() ?: 0.0,
                    runCatching { URLDecoder.decode(m["pn"] ?: "", "UTF-8") }.getOrDefault("")) else null,
                tap = m["tap"] ?: "",
            )
        }
    }
}

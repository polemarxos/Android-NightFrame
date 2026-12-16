package com.polemarxos.nightframe

import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.i18n.Greek
import com.polemarxos.nightframe.widget.WStyle
import com.polemarxos.nightframe.widget.Widgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStyleTest {
    @Test fun defaultsWhenNothingSaved() {
        assertEquals(WStyle(), WStyle.decode(null))
        assertEquals(WStyle(), WStyle.decode(""))
        assertEquals(WStyle(), WStyle.decode("garbage;;x"))
    }

    @Test fun saveAndLoad() {
        val st = WStyle(bg = 3, opacity = 40, text = 2, corners = 2, size = 0, hide = setOf("meteors", "full"), dates = 2,
            place = Place(37.9715, 23.7257, 150.0, "Αθήνα; Acropolis=1"), tap = "MilkyWay")
        assertEquals(st, WStyle.decode(st.encode()))
        assertTrue(!st.shows("meteors") && st.shows("solar"))
    }

    @Test fun badValuesAreClamped() {
        val st = WStyle.decode("bg=99;op=500;tx=-3;co=7;sz=9;dt=5")
        assertEquals(WStyle.BACKGROUNDS.size - 1, st.bg)
        assertEquals(100, st.opacity)
        assertEquals(0, st.text)
        assertEquals(2, st.corners); assertEquals(2, st.size); assertEquals(2, st.dates)
    }

    @Test fun everyOptionNameHasGreek() {
        val names = WStyle.BG_NAMES + WStyle.TEXT_NAMES + WStyle.TAPS.map { it.second } +
            Widgets.Kind.entries.flatMap { k -> WStyle.items(k).map { it.second } }
        val missing = names.filter { it !in Greek.map }
        assertTrue("No Greek for: $missing", missing.isEmpty())
        assertEquals(WStyle.BACKGROUNDS.size, WStyle.BG_NAMES.size)
        assertEquals(WStyle.TEXTS.size, WStyle.TEXT_NAMES.size)
    }
}

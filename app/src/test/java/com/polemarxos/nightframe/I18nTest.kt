package com.polemarxos.nightframe

import com.polemarxos.nightframe.i18n.Greek
import com.polemarxos.nightframe.i18n.Lang
import com.polemarxos.nightframe.i18n.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class I18nTest {
    @After fun english() { Lang.greek = false }

    private fun sources() = File("src/main/java/com/polemarxos/nightframe").walkTopDown().filter { it.extension == "kt" && it.name != "Greek.kt" }

    @Test fun everyTextHasGreek() {
        val keys = sources().flatMap { f -> Regex("""\btr\("((?:[^"\\]|\\.)*)"""").findAll(f.readText()).map { it.groupValues[1].replace("\\\"", "\"").replace("\\$", "$") } }.toSet()
        assertTrue("found only ${keys.size} texts", keys.size > 250)
        val missing = keys.filter { it !in Greek.map }
        assertTrue("No Greek for: $missing", missing.isEmpty())
    }

    @Test fun placeholdersMatch() {
        val ph = Regex("""\{\d\}""")
        for ((en, el) in Greek.map) {
            assertEquals("placeholders of \"$en\"", ph.findAll(en).map { it.value }.toSortedSet(), ph.findAll(el).map { it.value }.toSortedSet())
        }
    }

    @Test fun switching() {
        assertEquals("Sunset", tr("Sunset"))
        Lang.greek = true
        assertEquals("Δύση ηλίου", tr("Sunset"))
        assertEquals("σε 9 μέρες", tr("in {0} days", 9))
        assertEquals("Unknown text", tr("Unknown text"))
    }
}

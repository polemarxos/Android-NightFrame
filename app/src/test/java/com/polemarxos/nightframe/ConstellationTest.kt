package com.polemarxos.nightframe

import com.polemarxos.nightframe.i18n.Greek
import io.github.cosinekitty.astronomy.constellation
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstellationTest {
    /** Every constellation the radiant or a planet can be in has a Greek name. */
    @Test fun everyConstellationHasGreek() {
        val names = HashSet<String>()
        for (ra in 0 until 240) for (dec in -89..89 step 2) names += constellation(ra / 10.0, dec.toDouble()).name
        val missing = names.filter { it !in Greek.map }
        assertTrue("No Greek for: $missing", missing.isEmpty())
    }
}

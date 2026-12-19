package com.polemarxos.nightframe

import com.polemarxos.nightframe.i18n.caps
import org.junit.Assert.assertEquals
import org.junit.Test

class I18nCapsTest {
    @Test fun greekCapitalsHaveNoAccents() {
        assertEquals("ΩΡΙΩΝ", caps("Ωρίων"))
        assertEquals("ΜΙΚΡΗ ΑΡΚΤΟΣ", caps("Μικρή Άρκτος"))
        assertEquals("ORION", caps("Orion"))
    }
}

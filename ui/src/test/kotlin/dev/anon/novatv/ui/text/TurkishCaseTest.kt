package dev.anon.novatv.ui.text

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TurkishCaseTest {

    @Test
    fun `noktali i turkce buyur`() {
        // Aygıt yereli ne olursa olsun: "Arşiv" → "ARŞİV", "işlem" → "İŞLEM".
        assertEquals("ARŞİV", "Arşiv".uppercaseTr())
        assertEquals("İŞLEM", "işlem".uppercaseTr())
        assertEquals("I", "ısmail".firstOrNull()?.uppercaseTr())
    }

    @Test
    fun `yardimci aygit yerelinden bagimsiz`() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("ARŞİV", "Arşiv".uppercaseTr())
            Locale.setDefault(Locale("tr"))
            assertEquals("ARŞİV", "Arşiv".uppercaseTr())
        } finally {
            Locale.setDefault(saved)
        }
    }
}

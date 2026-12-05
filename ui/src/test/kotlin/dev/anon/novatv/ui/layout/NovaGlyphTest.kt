package dev.anon.novatv.ui.layout

import org.junit.Assert.assertEquals
import org.junit.Test

class NovaGlyphTest {
    @Test
    fun `her sekme farkli glif tasir`() {
        val tabs = listOf(
            NovaTab("live", "Yayın", "tab-live", NovaGlyph.Live),
            NovaTab("guide", "Rehber", "tab-guide", NovaGlyph.Guide),
            NovaTab("library", "Arşiv", "tab-library", NovaGlyph.Library),
            NovaTab("recordings", "Kayıtlar", "tab-recordings", NovaGlyph.Recordings),
            NovaTab("more", "Karargâh", "tab-more", NovaGlyph.More),
        )
        assertEquals(5, tabs.map { it.glyph }.toSet().size)
    }

    @Test
    fun `glif varsayilani eskisi gibi derlenir`() {
        assertEquals(NovaGlyph.More, NovaTab("x", "X", "tab-x").glyph)
    }
}

package dev.anon.novatv.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Yer tutucu grup adları kullanıcıya grup adı gibi görünmemeli; iptv-org
 * listelerindeki `Undefined` bunu bozuyordu.
 */
class GroupLabelTest {

    @Test
    fun `yer tutucular Diger olarak gosterilir`() {
        listOf("Undefined", "undefined", "UNKNOWN", "None", "n/a", "-").forEach { name ->
            assertEquals(name, "Diğer", groupDisplayLabel(name))
        }
    }

    @Test
    fun `bos grup adi Grup yok olur`() {
        assertEquals("Grup yok", groupDisplayLabel(""))
        assertEquals("Grup yok", groupDisplayLabel("   "))
    }

    @Test
    fun `gercek grup adi oldugu gibi kalir`() {
        assertEquals("News", groupDisplayLabel("News"))
        assertEquals("Ulusal", groupDisplayLabel("  Ulusal  "))
    }
}

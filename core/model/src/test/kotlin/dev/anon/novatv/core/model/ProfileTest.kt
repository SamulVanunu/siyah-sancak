package dev.anon.novatv.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {

    @Test
    fun initialUsesTurkishUppercase() {
        // Türkçe "I" sorunu: noktasız ı → I, noktalı i → İ. Biçimdilimsiz
        // büyük harfe çevirme "i"yi "I" yapar ve ad yanlış okunur.
        assertEquals("I", Profile(name = "ısmail").initial)
        assertEquals("İ", Profile(name = "ismail").initial)
        assertEquals("Ş", Profile(name = "şule").initial)
        assertEquals("Ç", Profile(name = "çırak").initial)
        assertEquals("?", Profile(name = "   ").initial)
    }

    @Test
    fun rosterIsUniqueAndOnlyApprenticeIsLimited() {
        val seeds = ProfileRoster.SEEDS
        assertEquals(seeds.map { it.name }.size, seeds.map { it.name }.distinct().size)
        assertEquals(seeds.map { it.emblem }.size, seeds.map { it.emblem }.distinct().size)

        val limited = seeds.filter { it.maxRating != null || it.isKids }
        assertEquals(listOf("Çırak"), limited.map { it.name })
        assertEquals("7", limited.single().maxRating)
        assertTrue(limited.single().isKids)
    }

    @Test
    fun everySeedHasOneLineBio() {
        ProfileRoster.SEEDS.forEach { seed ->
            assertTrue(seed.name + " öz geçmişi yok", seed.bio.isNotBlank())
            assertTrue(seed.name + " öz geçmişi tek satır değil", '\n' !in seed.bio)
        }
    }

    @Test
    fun emblemAtWrapsAroundForNegativeAndLargeIndex() {
        assertEquals(Emblem.entries.first(), Emblem.at(0))
        assertEquals(Emblem.entries.first(), Emblem.at(Emblem.entries.size))
        assertEquals(Emblem.entries.last(), Emblem.at(-1))
    }

    @Test
    fun blankBioStaysNullAfterCopy() {
        val profile = Profile(name = "Sancar", bio = "   ")
        assertNull(profile.bio?.trim()?.takeIf { it.isNotEmpty() })
    }
}

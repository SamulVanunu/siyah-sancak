package dev.anon.novatv.feature.playlists

import dev.anon.novatv.core.model.PlaylistType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Yoklama sonucunun sözcükleri.
 *
 * Paneller İngilizce durum döndürür (`Active`, `Expired`); arayüz Türkçe.
 * Çevrilmeyen değer ekranda "Active" olarak kalıyordu. Bilinmeyen değer
 * olduğu gibi bırakılır: kullanıcı panelde gördüğü sözcüğü arayüzde de
 * görebilmeli.
 */
class SourceStatusWordTest {

    @Test
    fun panelDurumuTurkceyeCevrilir() {
        assertEquals("Etkin", accountStatusLabel("Active"))
        assertEquals("Etkin", accountStatusLabel("  active  "))
        assertEquals("Deneme süresi", accountStatusLabel("Trial"))
        assertEquals("Süresi dolmuş", accountStatusLabel("Expired"))
        assertEquals("Kapalı", accountStatusLabel("Banned"))
        assertEquals("Kapalı", accountStatusLabel("Disabled"))
    }

    @Test
    fun bilinmeyenDurumOlduguGibiKalir() {
        assertEquals("Suspended by admin", accountStatusLabel("Suspended by admin"))
    }

    /** M3U'da hesap yoktur; yoklanan şey listenin kendisidir. */
    @Test
    fun m3uYoklamasiHesapDemaz() {
        assertEquals("Liste", accountSectionLabel(PlaylistType.M3U))
        assertEquals("Hesap", accountSectionLabel(PlaylistType.XTREAM))
        assertEquals("Hesap", accountSectionLabel(PlaylistType.STALKER))
    }
}

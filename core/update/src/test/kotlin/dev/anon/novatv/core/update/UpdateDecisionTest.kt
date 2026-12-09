package dev.anon.novatv.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Güncelleme denetiminin kararı. Telefon ekranı bu kararı metne çevirir;
 * buradaki davranış "başka sürüm yok" / "denetlenemedi" / "sessiz kal"
 * ayrımını ve sayaç kuralını korur.
 */
class UpdateDecisionTest {

    private val info = UpdateInfo(
        version = "1.1.0",
        publishedAt = "2026-12-01T00:00:00Z",
        apkName = "SiyahSancak-1.1.0.apk",
        apkUrl = "https://example.test/app.apk",
        apkSize = 4_000_000L,
        sumsUrl = "https://example.test/SHA256SUMS.txt",
    )

    @Test
    fun yeniSurumVarsaHerZamanBildirilir() {
        val result = resolveUpdateCheck(info, installedVersion = INSTALLED, userRequested = false)
        assertTrue(result is UpdateCheckResult.Available)
        assertEquals(info, (result as UpdateCheckResult.Available).info)
    }

    /**
     * Yayındaki etiket kurulu sürümden eski olabilir (geri alınmış yayın):
     * kullanıcıya yine "başka sürüm yok" denir, indirmeye zorlanmaz.
     */
    @Test
    fun yayinEskiSeIndirmeOnerilmez() {
        assertEquals(
            UpdateCheckResult.UpToDate,
            resolveUpdateCheck(
                info.copy(version = "0.9.0"),
                installedVersion = "1.0",
                userRequested = true,
            ),
        )
    }

    /**
     * Asıl regresyon: aynı sürüm yayında ve kullanıcı düğmeye bastı.
     * Eskiden "denetlenemedi" yazıyordu; artık "başka sürüm yok".
     */
    @Test
    fun ayniSurumKullaniciIstegindeBaskaSurumYokDer() {
        val same = info.copy(version = "1.0.0")
        assertEquals(
            UpdateCheckResult.UpToDate,
            resolveUpdateCheck(same, installedVersion = INSTALLED, userRequested = true),
        )
    }

    @Test
    fun arkaPlanDenetimiSessizKalir() {
        assertEquals(
            UpdateCheckResult.Silent,
            resolveUpdateCheck(info = null, installedVersion = INSTALLED, userRequested = false),
        )
        val same = info.copy(version = "1.0.0")
        assertEquals(
            UpdateCheckResult.Silent,
            resolveUpdateCheck(same, installedVersion = INSTALLED, userRequested = false),
        )
    }

    @Test
    fun kullaniciIstegindeAgHatasiBildirilir() {
        assertEquals(
            UpdateCheckResult.Failed,
            resolveUpdateCheck(info = null, installedVersion = INSTALLED, userRequested = true),
        )
    }

    @Test
    fun denetimSikligiSonBasariyaGore() {
        val now = 1_000_000_000_000L
        // Hiç denetlenmedi → dene.
        assertTrue(shouldCheckForUpdate(lastCheckAt = null, now = now, force = false))
        // Bir saat önce başarılı → atla.
        assertFalse(shouldCheckForUpdate(lastCheckAt = now - 3_600_000L, now = now, force = false))
        // Yirmi beş saat önce → dene.
        assertTrue(shouldCheckForUpdate(lastCheckAt = now - 25 * 3_600_000L, now = now, force = false))
        // Kullanıcı istedi → her zaman dene.
        assertTrue(shouldCheckForUpdate(lastCheckAt = now - 1_000L, now = now, force = true))
    }

    /**
     * Cihaz saati geri alınırsa `now - last` negatif olur; "yeni" sayılıp
     * denetimi sonsuza dek engellememeli.
     */
    /**
     * Kurulu sürüm "1.0", yayın etiketi `v1.0.0`: aynı sürüm sayılmalı ve
     * "başka sürüm yok" demeli (yarım biçim eskiden parse edilemiyordu).
     */
    @Test
    fun kiriliKisaSurumUzunIleAyniSayilir() {
        assertEquals(
            UpdateCheckResult.UpToDate,
            resolveUpdateCheck(
                info.copy(version = "1.0.0"),
                installedVersion = "1.0",
                userRequested = true,
            ),
        )
        assertTrue(
            resolveUpdateCheck(
                info.copy(version = "1.1.0"),
                installedVersion = "1.0",
                userRequested = false,
            ) is UpdateCheckResult.Available,
        )
    }

    @Test
    fun cihazSaatiGeriAlinincaDenetimEngellenmez() {
        val now = 1_000_000_000_000L
        assertTrue(
            shouldCheckForUpdate(lastCheckAt = now + 3_600_000L, now = now, force = false),
        )
    }

    private companion object {
        /** Yayındaki sürüm: `mobile/build.gradle.kts` değeridir. */
        const val INSTALLED = "1.0"
    }
}

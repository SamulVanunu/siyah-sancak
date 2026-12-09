package dev.anon.novatv.core.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test fun `yeni surum`() = assertTrue(isNewer("0.1.1", "0.1.0"))
    @Test fun `v oneki`() = assertTrue(isNewer("v0.2.0", "0.1.9"))
    @Test fun `esit surum`() = assertFalse(isNewer("0.1.1", "0.1.1"))
    @Test fun `cift hane`() = assertTrue(isNewer("0.10.0", "0.9.0"))
    @Test fun `bozuk surum guncelleme saymaz`() = assertFalse(isNewer("latest", "0.1.0"))

    /** Kurulu sürüm "1.0" (iki parça) güncellemeyi engellememeli. */
    @Test fun `iki parcali kurulu surum uzun etiketle karsilastirilir`() =
        assertTrue(isNewer("v1.0.1", "1.0"))

    @Test fun `iki parcali esit surum`() = assertFalse(isNewer("1.0.0", "1.0"))

    @Test fun `basamaklar sifir sayilir`() = assertTrue(isNewer("1.1", "1.0.9"))

    @Test fun `bos metin guncelleme saymaz`() = assertFalse(isNewer("", "1.0"))
}

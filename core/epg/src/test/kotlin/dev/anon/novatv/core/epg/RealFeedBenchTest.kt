package dev.anon.novatv.core.epg

import java.io.File
import java.time.ZoneId
import org.junit.Test

/**
 * Gerçek 14 MB'lık üretim rehberiyle ölçüm: süre ve bellek.
 * Test, ayrıştırıcının büyük dosyada çökmediğini ve kabul edilebilir sürede
 * bittiğini doğrular. Dosya repoya girmesin diye /tmp'den okunur.
 */
class RealFeedBenchTest {

    @Test
    fun buyukGercekBeslemeSaniyelerIcindeBiter() {
        val file = File("/tmp/opencode/samsung.xml")
        if (!file.exists()) return

        var channels = 0
        var programs = 0
        var firstTitle: String? = null
        val started = System.nanoTime()

        file.inputStream().buffered(1 shl 16).use { input ->
            XmltvParser(ZoneId.of("Europe/Istanbul")).parse(
                input,
                onChannel = { channels++ },
                onProgram = { programs++; if (firstTitle == null) firstTitle = it.title },
            )
        }
        val seconds = (System.nanoTime() - started) / 1e9

        println("BENCH channels=$channels programs=$programs seconds=%.2f firstTitle=%s".format(seconds, firstTitle))
        org.junit.Assert.assertTrue("kanal sayısı: $channels", channels > 2000)
        org.junit.Assert.assertTrue("program sayısı: $programs", programs > 20000)
        org.junit.Assert.assertTrue("çok yavaş: %.1f sn".format(seconds), seconds < 30)
        org.junit.Assert.assertNotNull(firstTitle)
    }
}

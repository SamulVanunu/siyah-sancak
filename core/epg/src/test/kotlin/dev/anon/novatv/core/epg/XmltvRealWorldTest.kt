package dev.anon.novatv.core.epg

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gerçek dünya rehber dosyalarıyla sınama.
 *
 * `xmltv/real_world.xml`, ticari rehber üreticilerinin (WebGrab+, epg-grabber)
 * çıktısının biçimsel bir kopyasıdır: UTF-8 BOM, CRLF, `<!DOCTYPE tv SYSTEM
 * "xmltv.dtd">`, çok dilli `<display-name>` ve `<title>`, çözülmemiş dış DTD,
 * `credits`/`star-rating`/`audio` gibi arayüzün kullanmadığı etiketler,
 * gece yarısını aşan program, `stop`'suz program ve listesi olmayan kanala
 * yazılmış program. Elle yazılmış üç satırlık örneklerde bu kırılmalar
 * görünmüyor.
 */
class XmltvRealWorldTest {

    private val istanbul = ZoneId.of("Europe/Istanbul")

    private class Parsed(
        val channels: List<XmltvChannel>,
        val programs: List<XmltvProgram>,
    )

    private fun parse(resource: String, zone: ZoneId = istanbul): Parsed {
        val bytes = requireNotNull(javaClass.classLoader?.getResourceAsStream("xmltv/$resource")) {
            "test kaynağı yok: $resource"
        }.readBytes()
        val channels = mutableListOf<XmltvChannel>()
        val programs = mutableListOf<XmltvProgram>()
        XmltvParser(zone).parse(ByteArrayInputStream(bytes), onChannel = channels::add, onProgram = programs::add)
        return Parsed(channels, programs)
    }

    /**
     * BOM ve harici DTD: ayrıştırıcı DTD'yi ağdan istememeli, BOM da "markup
     * hatalı" hatası vermemeli. Kutu çevrimdışıyken rehber bundan ötürü
     * "okunamadı" dememeli.
     */
    @Test
    fun bomVeHariciDtdAyaristirilmayiDurdurmaz() {
        val out = parse("real_world.xml")

        assertEquals(3, out.channels.size)
        assertEquals(4, out.programs.size)
    }

    /**
     * Gerçek beslemeler adı birden çok dilde yazar. Kullanıcının gördüğü ad
     * son dil değil, Türkçe (ya da dilsiz) ilk ad olmalı; aksi hâlde rehberde
     * "TRT 1 HD" gibi İngilizce adlar belirir.
     */
    @Test
    fun kanalAdindaTurkceAdKazaniyor() {
        val out = parse("real_world.xml")

        assertEquals("TRT 1", out.channels.first { it.id == "trt1.tr@SD" }.displayName)
        assertEquals("ATV", out.channels.first { it.id == "atv.tr@HD" }.displayName)
        assertEquals("Show TV", out.channels.first { it.id == "showtv.tr" }.displayName)
    }

    /** Aynı kural program başlığı için: "Ana Haber", "Main News" değil. */
    @Test
    fun programBasligindaTurkceBaslikKazaniyor() {
        val out = parse("real_world.xml")

        val news = out.programs.first { it.channelId == "trt1.tr@SD" }
        assertEquals("Ana Haber", news.title)
        assertEquals("Akşam bülteni", news.subTitle)
        assertEquals("Haber", news.category)
    }

    /** XML varlıkları ve sayısal referanslar çözülür; Türkçe harf bozulmaz. */
    @Test
    fun varliklarVeTurkceHarflerCozulur() {
        val out = parse("real_world.xml")

        val news = out.programs.first { it.channelId == "trt1.tr@SD" }
        assertEquals("Günün gelişmeleri & yorumlar İstanbul'dan.", news.description)
    }

    /**
     * Arayüzün kullanmadığı etiketler (`credits`, `star-rating`, `country`,
     * `audio`, `magazine`) akışı kırmamalı; `star-rating` içindeki `value`,
     * `rating system=` alanının üstüne binmemeli.
     */
    @Test
    fun okunmayanEtiketlerAkisiKiriyor() {
        val out = parse("real_world.xml")

        val news = out.programs.first { it.channelId == "trt1.tr@SD" }
        assertEquals("7", news.rating)
        assertTrue(news.isNew)
        assertEquals("S1 B5", news.episodeNum)
        assertEquals("https://ornek.example/epg/ana-haber.jpg", news.iconUrl)
    }

    /** Saat dilimi ofseti hesaba katılır; program gece yarısını aşabilir. */
    @Test
    fun saatDilimiVeGeceYarisi() {
        val out = parse("real_world.xml")

        val news = out.programs.first { it.channelId == "trt1.tr@SD" }
        assertEquals(Instant.parse("2026-12-06T16:00:00Z").toEpochMilli(), news.startAt)
        assertEquals(Instant.parse("2026-12-06T17:00:00Z").toEpochMilli(), news.endAt)

        val night = out.programs.first { it.channelId == "atv.tr@HD" }
        assertTrue(
            "gece yarısını aşan programda bitiş başlangıçtan büyük olmalı",
            night.endAt!! > night.startAt,
        )
        assertEquals(75 * 60_000L, night.endAt!! - night.startAt)
    }

    /** `stop` yoksa `endAt` null kalır; süre katmanda tamamlanır. */
    @Test
    fun stopsuzProgramKaybolmaz() {
        val out = parse("real_world.xml")

        val closing = out.programs.first { it.channelId == "showtv.tr" }
        assertEquals("Kapanış", closing.title)
        assertNull(closing.endAt)
    }

    /**
     * Kırpılmış indirme gerçek bir durumdur (bağlantı kopar, sunucu yarıda
     * keser). Ayrıştırılan kısım kaybolmamalı; sonu yarım kalmış kayıt atlanır
     * ve eşleme kalan kayıtlarla sürer.
     */
    @Test
    fun kirpilmisBeslemeKismiSonucuKorur() {
        val out = parse("real_world_truncated.xml")

        assertEquals(3, out.channels.size)
        assertEquals(1, out.programs.size)
        assertEquals("Ana Haber", out.programs.first().title)
    }

    /** Gzip + BOM birlikte geldiğinde de okunur (`.xml.gz` beslemeleri). */
    @Test
    fun gzipVeBomBirlikteOkunur() {
        val raw = requireNotNull(javaClass.classLoader?.getResourceAsStream("xmltv/real_world.xml"))
            .readBytes()
        val compressed = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(raw) }
        }.toByteArray()

        val programs = mutableListOf<XmltvProgram>()
        XmltvParser(istanbul).parse(ByteArrayInputStream(compressed), onProgram = programs::add)

        assertEquals(4, programs.size)
    }

    /** Boş/çöp içerik istisna fırlatmamalı; rehber katmanı "rehber yok" der. */
    @Test
    fun bosVeCopIcerikCogurmaz() {
        for (junk in listOf("", "   ", "<tv></tv>", "beş kuruş etmez içerik")) {
            val programs = mutableListOf<XmltvProgram>()
            XmltvParser(istanbul).parse(
                ByteArrayInputStream(junk.toByteArray(StandardCharsets.UTF_8)),
                onProgram = programs::add,
            )
            assertTrue("çöp içerik program üretmemeli: $junk", programs.isEmpty())
        }
    }
}

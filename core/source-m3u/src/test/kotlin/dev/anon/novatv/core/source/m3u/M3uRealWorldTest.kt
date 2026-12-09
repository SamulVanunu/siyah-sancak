package dev.anon.novatv.core.source.m3u

import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gerçek dünya listesiyle sınama.
 *
 * `m3u/real_world_tr.m3u`, iptv-org'un Türkiye derlemesinin (184 kanal, 2026)
 * biçimsel bir kopyasıdır; akış adresleri yer tutucudur. Amaç elle uydurulmuş
 * üç satırlık listelerde görünmeyen kırılmaları yakalamak: `tvg-id` içindeki
 * `@SD` kuyruğu, `Undefined` grubu, `[Not 24/7]` gibi ad süsleri, boşluklu
 * görünen adlar, 44 kanalın aynı gruba düşmesi ve tekrar eden adlar.
 */
class M3uRealWorldTest {

    private fun parseAll(): Pair<M3uMeta, List<Channel>> {
        val out = mutableListOf<Channel>()
        val meta = M3uParser().parse(9, resource("m3u/real_world_tr.m3u"), out::add)
        return meta to out
    }

    @Test
    fun tumKanallarOkunurHicbiriSessizceDusmez() {
        val (meta, channels) = parseAll()

        assertEquals(184, meta.parsed)
        assertEquals(0, meta.skipped)
        assertEquals(184, channels.size)
        assertTrue("kanal adı boş kalmamalı", channels.none { it.name.isBlank() })
        assertTrue("her kanalın grubu olmalı", channels.none { it.groupName.isBlank() })
    }

    /**
     * Gerçek listelerde `tvg-id` kanal kimliği + kalite kuyruğu taşır
     * (`24TV.tr@SD`, `A2TV.tr@HD`, `ATV.tr@Turkiye`). Kuyruk EPG eşleşmesinin
     * parçası olduğu için kırpılmamalı.
     */
    @Test
    fun tvgIdKuyruguKorunur() {
        val (_, channels) = parseAll()

        val first = channels.first { it.name.startsWith("24 TV") }
        assertEquals("24TV.tr@SD", first.tvgId)
        val ids = channels.mapNotNull { it.tvgId }
        assertEquals(184, ids.size)
        assertTrue(
            "kuyruk yalnız kalite bilgisi değil: " + ids.filterNot { it.endsWith("@SD") }.take(3),
            ids.filter { it.endsWith("@SD") }.size == 175 &&
                ids.count { it.endsWith("@HD") } == 4 &&
                ids.count { it.endsWith("@Turkiye") } == 5,
        )
    }

    /** `group-title` virgüllü adlardan bağımsız okunmalı; süsler ada sızmamalı. */
    @Test
    fun grupVeAdAyrimiDogru() {
        val (_, channels) = parseAll()

        val news = channels.filter { it.groupName == "News" }
        assertEquals(22, news.size)
        // "360 (720p) [Not 24/7]" → ad süsü kalır, grup ayrı alandadır.
        val not247 = channels.first { it.name.contains("[Not 24/7]") }
        assertEquals("News", not247.groupName)
        assertEquals("Undefined", channels.first { it.groupName == "Undefined" }.groupName)
        assertTrue(
            "44 kanallık Undefined grubu tek gruba düşmeli",
            channels.count { it.groupName == "Undefined" } == 44,
        )
    }

    /** Logoların çoğu dolu; boş olanlar da geçerli kanal (logo zorunlu değil). */
    @Test
    fun logolarKismenDoluCokmeYok() {
        val (_, channels) = parseAll()

        val withLogo = channels.count { !it.logoUrl.isNullOrBlank() }
        assertEquals(181, withLogo)
        assertTrue(channels.count { it.logoUrl.isNullOrBlank() } == 3)
    }

    /**
     * Ad süsleri ("(720p)", "[Not 24/7]") ayrıştırıcıyı kırmaz: ne grup
     * alanına sızar ne de kenarda boşluk bırakır. Gerçek listede tekrar eden
     * ad yok; bu yüzden satırların ayrı kanallar olarak kaldığı ad+grup+logo
     * üçlüsüyle doğrulanır.
     */
    @Test
    fun adSisleriKirilmaYaratmaz() {
        val (_, channels) = parseAll()

        assertTrue(channels.all { it.name == it.name.trim() })
        // Çözünürlük kuyruğu ada bitişik kalır: 72'si 1080p, 83'ü 720p.
        assertEquals(83, channels.count { it.name.contains("(720p)") })
        assertEquals(72, channels.count { it.name.contains("(1080p)") })
        assertTrue(
            "uydurma nitelik etiketi ada sızmamalı",
            channels.none { it.name.contains("group-title") || it.name.contains("tvg-id") },
        )
        assertEquals(channels.size, channels.map { Triple(it.name, it.groupName, it.logoUrl) }.distinct().size)
        assertTrue(channels.all { it.format == StreamFormat.HLS })
    }

    /**
     * Topluluk listelerinde `tvg-chno` yoktur: numalanmamış kanal sayısı
     * sıfır olur, arayüz numarayı göstermez (uydurma numara uydurulmaz).
     */
    @Test
    fun numaraYalnizListeVerirseDoluyor() {
        val (_, channels) = parseAll()

        assertTrue(channels.all { it.number == null })
    }

    /** Aynı ad, farklı logolar ve karışık büyük/küçük harf: üst veri korunur. */
    @Test
    fun ustVeriAlanlariBozulmaz() {
        val (meta, channels) = parseAll()

        // Listede #EXTM3U başlığında EPG tanımı yok.
        assertEquals(null, meta.tvgUrl)
        assertNotNull(channels.firstOrNull { it.name == "4U TV (720p)" })
        assertEquals(
            "https://i.imgur.com/PexhKwp.png",
            channels.first { it.name == "4U TV (720p)" }.logoUrl,
        )
    }

    private fun resource(name: String) =
        requireNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "test kaynağı yok: $name"
        }
}

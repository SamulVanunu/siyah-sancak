package dev.anon.novatv.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Marka ve sözlük bekçisi.
 *
 * Görünür metinlerde eski marka, Play/Billing artığı ya da yarım kalmış
 * sözcük değişimi ("Favoriler" ↔ "Nöbet") ancak ekranda gezinirken
 * yakalanıyordu. Bu test derleme sırasında kaynak ağacını tarar ve kaymayı
 * hemen düşürür. Kapsam `src/main` ve kök yapılandırma dosyalarıdır: yorumlar,
 * `.memory/` gibi notlar ve geçmiş belgeler taranmaz; yorumdaki söz tarihçe
 * olabilir.
 */
class BrandingVocabularyTest {

    private val root: File by lazy { repoRoot() }

    /** Taranan modüller: iki uygulama, paylaşılan katmanlar. */
    private fun sources(): List<File> {
        val dirs = buildList {
            add(File(root, "app/src/main"))
            add(File(root, "app-common/src/main"))
            add(File(root, "mobile/src/main"))
            add(File(root, "ui/src/main"))
            File(root, "core").listFiles()?.forEach { add(File(it, "src/main")) }
            File(root, "feature").listFiles()?.forEach { add(File(it, "src/main")) }
        }
        val roots = dirs.filter { it.isDirectory }
        assertTrue("kaynak kökleri bulunamadı: ${root.absolutePath}", roots.size > 10)
        return roots.flatMap { dir ->
            dir.walkTopDown()
                .filter { it.isFile && it.extension in CODE_OR_CONFIG }
                .toList()
        } + listOfNotNull(
            File(root, "build.gradle.kts").takeIf { it.exists() },
            File(root, "settings.gradle.kts").takeIf { it.exists() },
            File(root, "gradle/libs.versions.toml").takeIf { it.exists() },
        )
    }

    @Test
    fun eskiMarkaVePaketAdiKalmadi() {
        val hits = scanAll { text ->
            listOf("zemberek", "com.zemberek.player", "dev.anon.novatv.mobile")
                .filter { text.contains(it, ignoreCase = true) }
        }
        assertTrue("eski marka/paket izleri:\n${format(hits)}", hits.isEmpty())
    }

    /**
     * `Theme.NovaTV` bir Android tema kaynağının iç adıdır, kullanıcıya
     * görünmez; paket adları da `dev.anon.novatv` olarak kalıyor. Kullanıcının
     * görebileceği metinlerde ise marka adı geçmemeli.
     */
    @Test
    fun gorunurMetinlerdeEskiMarkaYok() {
        val hits = scanAll { raw ->
            val text = raw.replace("Theme.NovaTV", "").replace("dev.anon.novatv", "")
            listOf("NovaTV", "Nova TV", "NovaTv").filter { text.contains(it) }
        }
        assertTrue("görünür metinde eski marka:\n${format(hits)}", hits.isEmpty())
    }

    @Test
    fun playVeFaturalamaIziKalmadi() {
        val hits = scanAll { text ->
            listOf(
                "com.android.billingclient",
                "com.android.vending",
                "Google Play",
                "Play Store",
                "Play Console",
            ).filter { text.contains(it) }
        }
        assertTrue("Play/faturalama izleri:\n${format(hits)}", hits.isEmpty())
    }

    /**
     * Canlı ekranda favori sözcüğü "Nöbet" oldu. Test etiketleri (`toggle-favorites`)
     * ve kod adları serbest; yalnız ekrana basılan Türkçe etiketler yasak.
     */
    @Test
    fun canlidaFavoriSoyleyisiKalmadi() {
        val hits = scanLiterals { literal ->
            FAVORITE_LABEL.containsMatchIn(literal)
        }.filter { it.file.path.contains("/feature/live/") }
        assertTrue("canlıda eski sözcük:\n${format(hits)}", hits.isEmpty())
    }

    /** Her şey ücretsiz: satış/abonelik söylemi hiçbir görünür metinde yok. */
    @Test
    fun satisSoylemiYok() {
        val hits = scanLiterals { literal ->
            UPSELL.containsMatchIn(literal)
        }
        assertTrue("satış/abonelik söylemi:\n${format(hits)}", hits.isEmpty())
    }

    @Test
    fun yeniSozlukYerinde() {
        val live = File(root, "feature/live/src/main").walkTopDown()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        // Hap etiketi yalın "Nöbet"tir; yıldız artık metin değil, `icon`
        // parametresiyle gelen vektör (bkz. NovaIcons.Watch/WatchOutline).
        assertTrue(
            "canlı ekranda \"Nöbet\" hapı yok",
            live.contains("label = \"Nöbet\"") &&
                live.contains("NovaIcons.WatchOutline"),
        )
        assertTrue("canlı ekranda \"Nöbet Listesi\" yok", live.contains("\"Nöbet Listesi\""))
        val menu = File(root, "mobile/src/main/java/com/siyahsancak/player").walkTopDown()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertTrue("Karargâh menüsünde \"Kadro\" satırı yok", menu.contains("\"Kadro\""))
    }

    /**
     * Metin glifi ile çizilen ikonlar yazı tipine, punto ölçeğine ve Türkçe
     * büyütmeye bağlıydı: büyük yazı tipinde taşıyor, TV'de bulanıklaşıyor,
     * ekran okuyucuda harf adıyla okunuyordu. İkonlar `NovaIcons` vektörleri;
     * bu kural yeni bir metin glifinin geri sızmasını engeller. Ok ve nokta
     * (`→`, `●`) metnin parçası olduğu için serbesttir.
     */
    @Test
    fun ikonlarMetinGlifiDegil() {
        val hits = scanLiterals { literal -> literal.any { it in ICON_GLYPHS } }
        assertTrue(
            "metin glifiyle çizilmiş ikon (vektör kullan):\n${format(hits)}",
            hits.isEmpty(),
        )
    }

    // --- tarama yardımcıları -------------------------------------------------

    private data class Hit(val file: File, val text: String)

    /**
     * Kaynak metni; Kotlin/XML yorumları tarihçe taşıyabildiği için ayıklanır.
     * Yapılandırma dosyalarında (Gradle/TOML) yorum ayrımı yok, tümü taranır.
     */
    private fun scanAll(check: (String) -> List<String>): List<Hit> = sources().flatMap { file ->
        val raw = when (file.extension) {
            "kt", "java" -> stripComments(file.readText())
            "xml" -> file.readText().replace(XML_COMMENT, " ")
            else -> file.readText()
        }
        check(raw).map { token -> Hit(file, "$token ← ${file.relativeTo(root)}") }
    }

    /** Kotlin dosyalarında yalnız dizge sabitleri; yorumlar tarihçe taşıyabilir. */
    private fun scanLiterals(check: (String) -> Boolean): List<Hit> = sources()
        .filter { it.extension == "kt" }
        .flatMap { file ->
            val code = stripComments(file.readText())
            LITERAL.findAll(code)
                .map { it.groupValues[1] }
                .filter { check(it) }
                .map { Hit(file, "\"$it\" ← ${file.relativeTo(root)}") }
                .toList()
        }

    private fun stripComments(source: String): String = source
        .replace(BLOCK_COMMENT, " ")
        .replace("://", "\u0000")
        .replace(LINE_COMMENT, "")
        .replace("\u0000", "://")

    private fun format(hits: List<Hit>): String = hits.joinToString("\n") { it.text }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        // AGP bazı sürümlerde çalışma dizinini modül içine alır; iki üst de denenir.
        var fallback: File? = File("").absoluteFile
        repeat(3) {
            if (fallback != null && File(fallback, "settings.gradle.kts").isFile) return fallback!!
            fallback = fallback?.parentFile
        }
        error("depo kökü bulunamadı")
    }

    private companion object {
        val CODE_OR_CONFIG = setOf("kt", "java", "xml", "toml", "pro", "kts")

        val BLOCK_COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val XML_COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        val LINE_COMMENT = Regex("(?m)//[^\n]*")

        /** İkon olarak kullanılmış tek karakterlik glifler. */
        val ICON_GLYPHS = setOf('★', '☆', '⋯', '☰', '▦', '×', '‹', '›')

        /** Çift tırnaklı dizge; kaçışlı tırnakları atlar. */
        val LITERAL = Regex("\"((?:\\\\.|[^\"\\\\\n])*)\"")

        /**
         * Ekrana basılan Türkçe "favori" etiketleri: "Favoriler", "Favorilere
         * ekle", "Favoriden çıkar". İngilizce test etiketleri (`favorites`)
         * eşleşmez.
         */
        val FAVORITE_LABEL = Regex(
            "\\bFavori(ler|lere|den|ye|si|sini|lerde|lerden| )\\b|\\bfavori(ler|lere|den|ye)\\b",
            RegexOption.IGNORE_CASE,
        )

        val UPSELL = Regex(
            "satın al|Satın Al|abonelik|Abonelik|[Pp]remium|Yükselt|Pro'ya|Pro sürüm|ücretli sürüm",
        )
    }
}

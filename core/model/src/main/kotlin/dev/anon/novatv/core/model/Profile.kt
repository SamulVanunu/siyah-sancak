package dev.anon.novatv.core.model

import java.util.Locale

/**
 * Profilin mührü: listede adın solunda duran geometrik işaret.
 *
 * Mühür karakteri değil profili ayırt eder; çizimi arayüz tarafında Canvas ile
 * yapılır, bu yüzden Bitmap/drawable kaynağı taşınmaz. [colorKey] sırası arayüz
 * paletinde aynı sırayla bulunur.
 */
enum class Emblem {
    /** Kırık halka + elmas: uygulamanın kendi işareti. */
    SEAL,

    /** Kalem ucu: kaydı tutan. */
    QUILL,

    /** Rütga çizgisi: nöbeti devralan. */
    CHEVRON,

    /** Yarım küre: gece nöbeti. */
    CRESCENT,

    /** Tek nokta: yeni başlayan. */
    DOT,
    ;

    companion object {
        /** Liste sırasına göre mühür verir: kadro ve yeni profiller bu döner. */
        fun at(index: Int): Emblem = entries[(index % entries.size + entries.size) % entries.size]
    }
}

/**
 * Bir karakter profili.
 *
 * [emblem] ve [bio] süstür; [pinHash], [maxRating] ve [isKids] ise gerçek
 * süzme kuralıdır (bkz. [ParentalPolicy]).
 */
data class Profile(
    val id: Long = 0,
    val name: String,
    val pinHash: String? = null,
    val maxRating: String? = null,
    val isKids: Boolean = false,
    val emblem: Emblem = Emblem.SEAL,
    val bio: String? = null,
) {
    /**
     * Mührün içindeki baş harf. Türkçe büyük harf kuralı kullanılır: "ısmail"
     * → "İ", "elif" → "E".
     */
    val initial: String
        get() = name.trim().take(1)
            .uppercase(Locale.forLanguageTag("tr"))
            .ifEmpty { "?" }
}

/**
 * Kadro: ilk açılışta hazır bulunan profiller.
 *
 * Adlar kısaltma gibi okunur, hepsi tek kelime. Yalnız Çırak kısıtlıdır
 * (yedi yaş sınırı + çocuk süzgeci); ötekiler açık doğar — PIN ve yaş sınırı
 * sonradan profil ayarından konur.
 */
object ProfileRoster {

    data class Seed(
        val name: String,
        val emblem: Emblem,
        val maxRating: String?,
        val isKids: Boolean,
        val bio: String,
    )

    val SEEDS: List<Seed> = listOf(
        Seed("Sancar", Emblem.SEAL, null, false, "Kısıtlama yok; uygulamanın sahibi."),
        Seed("Katip", Emblem.QUILL, null, false, "Kendi listesi, kendi sırası."),
        Seed("Çavuş", Emblem.CHEVRON, null, false, "Gündüz kuşağı ve haber."),
        Seed("Gölge", Emblem.CRESCENT, null, false, "Gece nöbeti."),
        Seed("Çırak", Emblem.DOT, "7", true, "Yedi yaş; +18 hiç görünmez."),
    )
}

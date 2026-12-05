package dev.anon.novatv.ui.text

import java.util.Locale

/**
 * Türkçe büyük harf çevirisi.
 *
 * Arayüzün tamamı Türkçe, ama `String.uppercase()` aygıtın yerelini (ya da
 * öntanımlı ROOT yerelini) kullanır: "Arşiv" → "ARŞIV", "işlem" → "ISLEM".
 * Etiketler bu yüzden noktalı büyük harfi kendisi seçer.
 */
private val Turkish: Locale = Locale("tr")

fun String.uppercaseTr(): String = uppercase(Turkish)

/** `Char.uppercase()` ile aynı imza: tek harfli dizgi döner, `?: "?"` zinciri bozulmaz. */
fun Char.uppercaseTr(): String = toString().uppercase(Turkish)

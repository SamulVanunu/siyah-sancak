package dev.anon.novatv.core.update

/**
 * Bir sürüm denetiminin kararı; ağ ve Android'den bağımsız, saf mantık.
 *
 * Telefon uygulaması bu kararı kendi ekran durumuna çevirir. Ayrı durmasının
 * nedeni test edilebilirlik: "başka sürüm yok", "denetlenemedi" ve "arka plan
 * denetimi sessiz kalsın" davranışı görsel katmandan önce burada sınanır.
 */
sealed interface UpdateCheckResult {
    /** Daha yeni sürüm var; indirme bilgisi taşınır. */
    data class Available(val info: UpdateInfo) : UpdateCheckResult

    /** Kullanıcı düğmeye bastı, yeni sürüm yok: ekranda bunu söyle. */
    data object UpToDate : UpdateCheckResult

    /** Arka plan denetimi; yeni sürüm yoksa kullanıcıyı rahatsız etme. */
    data object Silent : UpdateCheckResult

    /** Kullanıcı denetim istedi ama istek başarısız: hata yaz. */
    data object Failed : UpdateCheckResult
}

/**
 * Denetim yapılmalı mı?
 *
 * [force] ise her zaman. Değilse son **başarılı** denetim [maxAgeMs]'den yeni
 * olduğu sürece ağa çıkılmaz. Başarısız denetim damga yazmadığı için tek bir
 * çevrimdışı açılış sonraki denetimi bir gün geciktirmez.
 */
fun shouldCheckForUpdate(
    lastCheckAt: Long?,
    now: Long,
    force: Boolean,
    maxAgeMs: Long = DAY_MS,
): Boolean {
    if (force) return true
    if (lastCheckAt == null) return true
    return now - lastCheckAt !in 0 until maxAgeMs
}

/**
 * Denetim yanıtını karara çevirir.
 *
 * [info] `null` ise istek başarısızdır (ağ, ayrıştırma, boş yayın). Başarılı
 * ama daha yeni sürüm yoksa kullanıcı istediyse "başka sürüm yok" denir;
 * arka plan denetimi sessiz kalır.
 */
fun resolveUpdateCheck(
    info: UpdateInfo?,
    installedVersion: String,
    userRequested: Boolean,
): UpdateCheckResult = when {
    info == null -> if (userRequested) UpdateCheckResult.Failed else UpdateCheckResult.Silent
    isNewer(info.version, installedVersion) -> UpdateCheckResult.Available(info)
    userRequested -> UpdateCheckResult.UpToDate
    else -> UpdateCheckResult.Silent
}

/** Bir gün: açılışta her seferinde ağa çıkmamak için. */
const val DAY_MS: Long = 24 * 60 * 60 * 1000L

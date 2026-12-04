package dev.anon.novatv.core.update

/** GitHub "en son sürüm" uç noktası: uygulama yalnız buradan güncelleme arar. */
const val GITHUB_LATEST = "https://api.github.com/repos/SamulVanunu/siyah-sancak/releases/latest"

/**
 * Bir GitHub sürümünden mobil uygulamaya ait varlıklar.
 *
 * `version` `v` öneki atılmış sürüm numarasıdır ("0.1.1"); `sumsUrl` sürümde
 * `SHA256SUMS.txt` yoksa `null` kalır ve indirme doğrulanamaz.
 */
data class UpdateInfo(
    val version: String,
    val publishedAt: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sumsUrl: String?,
)

private val Semver = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")

/**
 * `remote` sürümü `current`'tan yeni mi?
 *
 * Karşılaştırma sayısaldır ("0.10.0" > "0.9.0"). İki taraftan biri
 * `major.minor.patch` biçiminde değilse güncelleme sayılmaz: bozuk bir etiket
 * kullanıcıyı boşuna indirmeye sürüklemesin.
 */
fun isNewer(remote: String, current: String): Boolean {
    val remoteParts = Semver.find(remote.trim())?.groupValues?.drop(1) ?: return false
    val currentParts = Semver.find(current.trim())?.groupValues?.drop(1) ?: return false
    remoteParts.zip(currentParts).forEach { (r, c) ->
        val remoteValue = r.toLong()
        val currentValue = c.toLong()
        if (remoteValue != currentValue) return remoteValue > currentValue
    }
    return false
}

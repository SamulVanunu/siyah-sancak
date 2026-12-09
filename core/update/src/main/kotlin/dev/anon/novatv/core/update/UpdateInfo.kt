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

/**
 * Sürüm numaraları `major[.minor[.patch]]`; `v` öneki kabul edilir.
 *
 * Kısa biçim kabul edilir çünkü uygulamanın kendi `versionName`'i "1.0" ve
 * GitHub etiketi `v1.0.0` olabilir: iki parçalı bir kurulu sürüm, üç parçalı
 * denetimi engellememeli. Eskiden yalnız üç parçalı biçim tanınıyordu, bu
 * yüzden "1.0" kurulu bir uygulama **hiçbir zaman** güncelleme bulamıyordu.
 */
private val Version = Regex("^v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?$")

private fun versionParts(version: String): List<Long>? {
    val match = Version.find(version.trim()) ?: return null
    val parts = match.groupValues.drop(1).map { it.ifBlank { "0" }.toLong() }
    return (parts + List(3 - parts.size) { 0L }).take(3)
}

/**
 * `remote` sürümü `current`'tan yeni mi?
 *
 * Karşılaştırma sayısaldır ("0.10.0" > "0.9.0"). İki taraftan biri sayısal
 * sürüm biçiminde değilse güncelleme sayılmaz: bozuk bir etiket kullanıcıyı
 * boşuna indirmeye sürüklemesin. Eksik alt basamaklar sıfır sayılır.
 */
fun isNewer(remote: String, current: String): Boolean {
    val remoteParts = versionParts(remote) ?: return false
    val currentParts = versionParts(current) ?: return false
    remoteParts.zip(currentParts).forEach { (r, c) ->
        if (r != c) return r > c
    }
    return false
}

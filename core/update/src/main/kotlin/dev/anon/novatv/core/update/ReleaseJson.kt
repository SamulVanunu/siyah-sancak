package dev.anon.novatv.core.update

import org.json.JSONObject

/**
 * GitHub sürüm yanıtını [UpdateInfo]'ya çevirir.
 *
 * Yalnız mobil uygulamanın varlığı aranır: aynı sürümde TV APK'sı da
 * yayınlanır, yanlış dosyayı indirmek kurulumu bozar. Önek markayla birlikte
 * değişti (`SiyahSancak-`); `Zemberek-Mobil-*` ve `NovaTV-Mobil-*` sürümleri
 * bilinçli olarak güncelleme sayılmaz — mobil paket adı da değiştiği için o
 * APK'lar bu cihaza kurulamaz.
 */
object ReleaseJson {

    fun parse(body: String): UpdateInfo? {
        return try {
            val root = JSONObject(body)
            val version = root.optString("tag_name").trim().removePrefix("v")
            if (version.isBlank()) return null

            val assets = root.optJSONArray("assets") ?: return null
            var apkName: String? = null
            var apkUrl: String? = null
            var apkSize = 0L
            var sumsUrl: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                when {
                    name.startsWith("SiyahSancak-") && name.endsWith(".apk") -> {
                        if (apkName == null) {
                            apkName = name
                            apkUrl = asset.optString("browser_download_url")
                            apkSize = asset.optLong("size")
                        }
                    }

                    name == "SHA256SUMS.txt" -> {
                        sumsUrl = asset.optString("browser_download_url")
                    }
                }
            }
            if (apkName == null || apkUrl.isNullOrBlank()) return null

            UpdateInfo(
                version = version,
                publishedAt = root.optString("published_at"),
                apkName = apkName,
                apkUrl = apkUrl,
                apkSize = apkSize,
                sumsUrl = sumsUrl?.takeIf { it.isNotBlank() },
            )
        } catch (_: Exception) {
            // Bozuk/ağ hatasıyla karışık gövde güncelleme değildir.
            null
        }
    }
}

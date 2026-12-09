package dev.anon.novatv.core.update

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** `SHA256SUMS.txt` satırlarından beklenen özeti okur. */
object Sha256 {

    /**
     * `sums` içinde [apkName] için yazılmış özeti döndürür.
     *
     * `sha256sum` biçimi `"<hex>  <dosya>"`; yıldızlı (`*dosya`) ikili mod
     * satırı da kabul edilir. Bulunamazsa `null` — doğrulanamayan indirme
     * kurulmaz.
     */
    fun expected(sums: String, apkName: String): String? {
        return sums.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"), limit = 2)
                if (parts.size == 2 && parts[1].removePrefix("*") == apkName) parts[0] else null
            }
            .firstOrNull()
    }
}

/**
 * Sürüm varlıklarını indirir ve SHA-256 ile doğrular.
 *
 * Doğrulanmamış bir APK kurulum ekranına gitmez: özet tutmazsa dosya silinir
 * ve [IOException] fırlatılır.
 */
class UpdateDownloader(private val http: OkHttpClient) {

    /** Sürümün `SHA256SUMS.txt` gövdesi; varlık yoksa hata. */
    suspend fun sums(info: UpdateInfo): String = withContext(Dispatchers.IO) {
        val url = info.sumsUrl ?: throw IOException("Özet dosyası yok")
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Özet dosyası alınamadı: ${response.code}")
            response.body?.string()?.takeIf { it.isNotBlank() }
                ?: throw IOException("Özet dosyası boş")
        }
    }

    /**
     * [info] APK'sını [target]'a indirir; her parçada [onProgress] 0..1.
     *
     * Sunucu boyut bildirmezse ilerleme yüzdesi hesaplanamaz ve yalnız son
     * `1f` bildirilir. Doğrulama başarısızsa hedef dosya bırakılmaz.
     */
    suspend fun fetch(
        info: UpdateInfo,
        target: File,
        sums: String,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        val expected = Sha256.expected(sums, info.apkName)
            ?: throw IOException("Doğrulama başarısız")
        val request = Request.Builder().url(info.apkUrl).header("User-Agent", USER_AGENT).build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("İndirilemedi: ${response.code}")
                val body = response.body ?: throw IOException("Yanıt gövdesi boş")
                val total = if (info.apkSize > 0) info.apkSize else body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                target.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(expected, ignoreCase = true)) {
                    throw IOException("Doğrulama başarısız")
                }
                onProgress(1f)
                target
            }
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private companion object {
        const val USER_AGENT = "SiyahSancak"
        const val BUFFER_SIZE = 64 * 1024
    }
}

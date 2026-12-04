package dev.anon.novatv.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * GitHub'daki en son sürümü okur.
 *
 * Ağ yoksa, sınır aşıldıysa veya yanıt beklenen biçimde değilse `null`
 * döner: güncelleme denetimi sessiz bir arka plan işidir, kullanıcıyı hata
 * ile karşılamaz.
 */
class UpdateChecker(
    private val http: OkHttpClient,
    private val endpoint: String = GITHUB_LATEST,
) {
    suspend fun latest(): UpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", USER_AGENT)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()?.let(ReleaseJson::parse)
            }
        }.getOrNull()
    }

    private companion object {
        const val USER_AGENT = "SiyahSancak"
    }
}

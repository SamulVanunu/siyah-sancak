package dev.anon.novatv.core.source

import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.network.SourceNetworkException
import dev.anon.novatv.core.network.SourceProtocolException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/** Bir kodun çözüldüğü kaynak. Stalker'da MAC adresi [Credentials.username]'dedir. */
data class ProvisionedSource(
    val type: PlaylistType,
    val name: String?,
    val url: String,
    val credentials: Credentials,
    val epgUrl: String?,
    val userAgent: String?,
    val referer: String?,
)

/** Kodu kaynağa çeviren her şey; senkron ve form yalnız bunu bilir. */
fun interface SourceProvisioner {
    suspend fun resolve(code: String): ProvisionedSource
}

/** Sunucu kodu tanımadı (HTTP 404). */
class ProvisionCodeNotFoundException : IOException("Kod bulunamadı")

/**
 * Kısa kodu sağlayıcının sunucusunda kaynağa çevirir.
 *
 * İstek: `GET {endpoint}/{KOD}`. Yanıt (JSON):
 * ```
 * {"type":"xtream|m3u|stalker","name":"…","url":"…",
 *  "username":"…","password":"…","mac":"00:1A:79:…",
 *  "epgUrl":"…","userAgent":"…","referer":"…"}
 * ```
 * Yalnız `type` ve `url` zorunludur; Xtream için `username`/`password`,
 * Stalker için `mac` beklenir. 404 → [ProvisionCodeNotFoundException],
 * 401/403 → [SourceAuthException] (sunucu kodu reddetti ya da iptal etti).
 *
 * Aynı kod birden fazla cihazda çözülebilir; sunucu ne isterse onu döner.
 */
class ProvisionResolver(
    endpoint: String,
    private val client: OkHttpClient,
) : SourceProvisioner {
    private val base = endpoint.trim().trimEnd('/')

    override suspend fun resolve(code: String): ProvisionedSource = withContext(Dispatchers.IO) {
        val normalized = normalize(code)
        if (!isWellFormed(normalized)) throw IllegalArgumentException("Kod biçimi geçersiz")
        val request = Request.Builder()
            .url("$base/${URLEncoder.encode(normalized, "UTF-8")}")
            .header("Accept", "application/json")
            .build()
        val body = client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body?.string().orEmpty()
                response.code == 404 -> throw ProvisionCodeNotFoundException()
                response.code == 401 || response.code == 403 ->
                    throw SourceAuthException("Kod reddedildi (HTTP ${response.code})")
                else -> throw SourceNetworkException("Kod sunucusu yanıt vermedi (HTTP ${response.code})")
            }
        }
        parse(body)
    }

    companion object {
        private val CODE_PATTERN = Regex("^[A-Z0-9-]{4,40}$")
        private val json = Json { ignoreUnknownKeys = true }

        /** Boşlukları atar, büyük harfe çevirir: `ss 7k2p` → `SS7K2P`. */
        fun normalize(code: String): String =
            code.filterNot { it.isWhitespace() }.uppercase(Locale.ROOT)

        fun isWellFormed(normalized: String): Boolean = CODE_PATTERN.matches(normalized)

        internal fun parse(body: String): ProvisionedSource {
            val obj: JsonObject = runCatching { json.parseToJsonElement(body).jsonObject }
                .getOrElse { throw SourceProtocolException("Kod sunucusu geçersiz yanıt verdi") }

            fun text(key: String): String? =
                (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

            val type = when (text("type")?.lowercase(Locale.ROOT)) {
                "xtream", "xc" -> PlaylistType.XTREAM
                "m3u", "m3u8" -> PlaylistType.M3U
                "stalker", "mac" -> PlaylistType.STALKER
                else -> throw SourceProtocolException("Kod sunucusu kaynak türü vermedi")
            }
            val url = text("url") ?: throw SourceProtocolException("Kod sunucusu adres vermedi")
            val credentials = when (type) {
                PlaylistType.XTREAM -> Credentials(
                    username = text("username") ?: throw SourceProtocolException("Kullanıcı adı eksik"),
                    password = text("password") ?: throw SourceProtocolException("Şifre eksik"),
                )
                PlaylistType.STALKER -> Credentials(
                    username = (text("mac") ?: text("username"))?.uppercase(Locale.ROOT)
                        ?: throw SourceProtocolException("MAC adresi eksik"),
                    password = null,
                )
                PlaylistType.M3U -> Credentials(username = null, password = null)
            }
            return ProvisionedSource(
                type = type,
                name = text("name"),
                url = url,
                credentials = credentials,
                epgUrl = text("epgUrl"),
                userAgent = text("userAgent"),
                referer = text("referer"),
            )
        }
    }
}

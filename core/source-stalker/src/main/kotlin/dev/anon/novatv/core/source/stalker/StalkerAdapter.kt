package dev.anon.novatv.core.source.stalker

import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Movie
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.Series
import dev.anon.novatv.core.model.SourceAccount
import dev.anon.novatv.core.model.StreamFormat
import dev.anon.novatv.core.network.NovaHttp
import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.network.SourceHttp
import dev.anon.novatv.core.network.SourceProtocolException
import dev.anon.novatv.core.source.EpgSource
import dev.anon.novatv.core.source.SourceAdapter
import dev.anon.novatv.core.source.SourceAdapterFactory
import java.io.IOException
import java.time.Instant

class StalkerAdapter(
    private val playlist: Playlist,
    credentials: Credentials,
    http: SourceHttp,
) : SourceAdapter {

    override val type = PlaylistType.STALKER

    private val mac = credentials.username.orEmpty()
    private val client = StalkerClient(
        http = http,
        portalUrl = playlist.baseUrl,
        mac = mac,
    )

    @Volatile
    private var token: String? = null

    override suspend fun authenticate(): SourceAccount {
        val fresh = client.handshake()
        token = fresh
        return client.profile(fresh)
    }

    override suspend fun live(onProgress: (Int) -> Unit): List<Channel> =
        withToken { client.live(it, onProgress) }.map { it.copy(playlistId = playlist.id) }

    override suspend fun vod(): List<Movie> =
        withToken { client.vod(it) }.map { it.copy(playlistId = playlist.id) }

    override suspend fun series(): List<Series> = emptyList()

    override suspend fun epg(): EpgSource? = null

    override fun streamUrl(channel: Channel, format: StreamFormat): String =
        client.liveUrl(channel.remoteId, extensionFor(format))

    override fun catchupUrl(channel: Channel, at: Instant, minutes: Int): String? = null

    /**
     * Oynatma adresi portaldan alınır: `cmd` → `create_link` → `play_token`'lı
     * adres. Portal yanıt vermezse önce `cmd` içindeki doğrudan adres, o da
     * yoksa eski `play/live.php` adresi denenir (önceki davranış).
     */
    override suspend fun resolveStreamUrl(channel: Channel, format: StreamFormat): String {
        val cmd = channel.sourceCmd?.takeIf { it.isNotBlank() }
            ?: "ffmpeg http://localhost/ch/${channel.remoteId}_"
        try {
            return withToken { client.createLink(it, cmd) }
        } catch (e: IOException) {
            // Aşağıdaki yedeklere düş.
        }
        return StalkerClient.playableUrl(cmd) ?: streamUrl(channel, format)
    }

    private suspend fun tokenOrHandshake(): String = token ?: freshToken()

    /**
     * Yeni token. Çoğu portal token'ı `get_profile` çağrılana dek etkinleştirmez;
     * profil hatası el sıkışmayı bozmaz.
     */
    private suspend fun freshToken(): String {
        val fresh = client.handshake()
        try {
            client.profile(fresh)
        } catch (e: IOException) {
            // Profil vermeyen portallar da var; token yine denenir.
        }
        token = fresh
        return fresh
    }

    /**
     * Süresi dolan token portala göre 401/403 ya da düz metin
     * ("Authorization failed.") döner. İkisinde de bir kez yeniden el sıkışılır.
     */
    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val current = tokenOrHandshake()
        return try {
            block(current)
        } catch (e: SourceAuthException) {
            block(freshToken())
        } catch (e: SourceProtocolException) {
            block(freshToken())
        }
    }

    private fun extensionFor(format: StreamFormat): String = when (format) {
        StreamFormat.HLS -> "m3u8"
        StreamFormat.TS -> "ts"
        StreamFormat.AUTO -> "ts"
    }
}

class StalkerFactory : SourceAdapterFactory {

    override val type = PlaylistType.STALKER

    override fun create(playlist: Playlist, credentials: Credentials?): SourceAdapter {
        val mac = credentials?.username?.trim().orEmpty()
        if (!MAC_PATTERN.matches(mac)) {
            throw SourceAuthException("Stalker portal için geçerli MAC adresi gerekli (AA:BB:CC:DD:EE:FF)")
        }
        return StalkerAdapter(
            playlist = playlist,
            credentials = Credentials(username = mac.uppercase(), password = null),
            http = SourceHttp(
                client = NovaHttp.client(),
                userAgent = playlist.userAgent ?: NovaHttp.DEFAULT_USER_AGENT,
                referer = playlist.referer,
            ),
        )
    }

    private companion object {
        val MAC_PATTERN = Regex("""^(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$""")
    }
}

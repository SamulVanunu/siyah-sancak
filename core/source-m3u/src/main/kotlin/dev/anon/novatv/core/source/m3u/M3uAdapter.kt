package dev.anon.novatv.core.source.m3u

import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Movie
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.Series
import dev.anon.novatv.core.model.SourceAccount
import dev.anon.novatv.core.model.StreamFormat
import dev.anon.novatv.core.network.NovaHttp
import dev.anon.novatv.core.network.SourceHttp
import dev.anon.novatv.core.network.SourceNetworkException
import dev.anon.novatv.core.network.SourceProtocolException
import dev.anon.novatv.core.source.EpgSource
import dev.anon.novatv.core.source.SourceAdapter
import dev.anon.novatv.core.source.SourceAdapterFactory
import java.time.Instant

class M3uAdapter(
    private val playlist: Playlist,
    private val credentials: Credentials?,
    private val http: SourceHttp,
    private val baseUrl: String,
) : SourceAdapter {

    private val headers: Map<String, String> = buildMap {
        playlist.userAgent?.let { put("User-Agent", it) }
        playlist.referer?.let { put("Referer", it) }
    }

    /** [live] sırasında listede başlıktan okunan rehber adresi (bkz. [discoveredEpgUrl]). */
    private var discoveredEpg: String? = null

    override val type = PlaylistType.M3U

    /**
     * Liste adresini gerçekten yoklar.
     *
     * Eski gövde sabit `SourceAccount(status = "Active")` döndürüyordu: "Test
     * et" düğmesi ölü adreste bile "Active" diyordu (silinen sahte panelin
     * kalıntısı). Artık akış açılır, başlık penceresi okunur ve içerik M3U
     * değilse (HTTP 200 ile gelen HTML hata sayfası, yanlış adres) hata verilir.
     * Tam liste indirilmez; senkron `live()` ile zaten indirir.
     */
    override suspend fun authenticate(): SourceAccount {
        val probe = http.withStream(baseUrl, headers) { response ->
            val body = response.body ?: throw SourceNetworkException("M3U yanıtı boş")
            body.byteStream().bufferedReader(Charsets.UTF_8).use { reader -> readProbe(reader) }
        }
        if (!probe.looksLikeM3u) {
            throw SourceProtocolException("Adres bir M3U listesi döndürmedi")
        }
        val count = if (probe.exact) "${probe.entries} kanal" else "${probe.entries}+ kanal"
        return SourceAccount(status = "Liste erişilebilir · $count")
    }

    private class Probe(
        val looksLikeM3u: Boolean,
        /** Sayım liste bitmeden kesildiyse alt sınırdır. */
        val exact: Boolean,
        val entries: Int,
    )

    /**
     * İçerik M3U mu: ilk satır ya da penceredeki bir satır `#EXT` bildirimi
     * olmalı. HTML hata sayfası (`<html>…`) ya da düz metin bu testten geçmez.
     */
    private fun looksLikeM3u(header: String?, entries: Int): Boolean =
        entries > 0 || header?.startsWith("#EXT") == true

    /** Başlık penceresi: tam liste indirmeden "bu bir M3U mu" sorusunu yanıtlar. */
    private fun readProbe(reader: java.io.BufferedReader): Probe {
        var entries = 0
        var lines = 0
        var header: String? = null
        while (lines < PROBE_LINES) {
            val line = reader.readLine() ?: return Probe(
                looksLikeM3u = looksLikeM3u(header, entries),
                exact = true,
                entries = entries,
            )
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (header == null) header = trimmed
            if (trimmed.startsWith("#EXTINF")) entries++
            lines++
        }
        return Probe(
            looksLikeM3u = looksLikeM3u(header, entries),
            exact = false,
            entries = entries,
        )
    }

    override suspend fun live(onProgress: (Int) -> Unit): List<Channel> {
        val channels = ArrayList<Channel>()
        val meta = http.withStream(baseUrl, headers) { response ->
            val body = response.body ?: throw SourceNetworkException("M3U yanıtı boş")
            body.byteStream().use { stream ->
                M3uParser().parse(playlist.id, stream) { channel ->
                    channels += channel
                    if (channels.size % PROGRESS_STEP == 0) onProgress(channels.size)
                }
            }
        }
        discoveredEpg = meta.tvgUrl
        return channels
    }

    override suspend fun vod(): List<Movie> = emptyList()

    override suspend fun series(): List<Series> = emptyList()

    /**
     * Kullanıcının girdiği adres önceliklidir; alan boşsa listenin başlığında
     * bildirilen adres kullanılır (bkz. [discoveredEpgUrl]).
     */
    override suspend fun epg(): EpgSource? =
        (playlist.epgUrl?.takeIf { it.isNotBlank() } ?: discoveredEpg?.takeIf { it.isNotBlank() })
            ?.let { EpgSource(url = it, headers = headers) }

    override suspend fun discoveredEpgUrl(): String? = discoveredEpg

    override fun streamUrl(channel: Channel, format: StreamFormat): String =
        resolve(channel.remoteId)

    /**
     * Arşiv adresi listenin bildirdiği kipten üretilir (bkz. [M3uCatchup]).
     * Kip bilinmiyorsa ya da şablon eksikse `null`.
     */
    override fun catchupUrl(channel: Channel, at: Instant, minutes: Int): String? {
        if (!channel.hasArchive) return null
        return M3uCatchup.build(
            streamUrl = resolve(channel.remoteId),
            type = channel.catchupType,
            source = channel.catchupSource,
            start = at,
            minutes = minutes,
        )
    }

    /** Göreli akış adreslerini liste adresine göre çözer; mutlak adresler dokunulmadan döner. */
    private fun resolve(url: String): String =
        if (url.startsWith("http://") || url.startsWith("https://")) {
            url
        } else {
            runCatching { java.net.URI(baseUrl).resolve(url).toString() }.getOrDefault(url)
        }

    private companion object {
        const val PROGRESS_STEP = 500

        /**
         * Yoklama penceresi: 5 000 satır tipik bir listede ~2 500 kanala denk
         * gelir. Daha büyük listede sayı "N+ kanal" diye alt sınır olarak
         * raporlanır — toplam uydurulmaz.
         */
        const val PROBE_LINES = 5_000
    }
}

class M3uFactory : SourceAdapterFactory {

    override val type = PlaylistType.M3U

    override fun create(playlist: Playlist, credentials: Credentials?): SourceAdapter = M3uAdapter(
        playlist = playlist,
        credentials = credentials,
        http = SourceHttp(
            client = NovaHttp.client(),
            userAgent = playlist.userAgent ?: NovaHttp.DEFAULT_USER_AGENT,
            referer = playlist.referer,
        ),
        baseUrl = playlist.baseUrl,
    )
}

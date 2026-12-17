package dev.anon.novatv.core.source.m3u

import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.StreamFormat
import dev.anon.novatv.core.network.NovaHttp
import dev.anon.novatv.core.network.SourceHttp
import dev.anon.novatv.core.network.SourceNetworkException
import dev.anon.novatv.core.network.SourceProtocolException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class M3uAdapterTest {

    private lateinit var server: MockWebServer
    private lateinit var adapter: M3uAdapter

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        adapter = M3uAdapter(
            playlist = Playlist(id = 3, type = PlaylistType.M3U, name = "M3U", baseUrl = server.url("/list.m3u").toString()),
            credentials = null,
            http = SourceHttp(NovaHttp.client(), userAgent = "NovaTV-test"),
            baseUrl = server.url("/list.m3u").toString(),
        )
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun liveStreamsChannelsAndReportsProgress() = runBlocking {
        val body = buildString {
            appendLine("#EXTM3U")
            repeat(1001) { i ->
                appendLine("#EXTINF:-1 group-title=\"G\",Kanal $i")
                appendLine("http://a/$i.ts")
            }
        }
        server.enqueue(MockResponse().setBody(body))

        val progress = mutableListOf<Int>()
        val channels = adapter.live { progress += it }

        assertEquals(1001, channels.size)
        assertEquals(listOf(500, 1000), progress)
        assertEquals("Kanal 0", channels.first().name)
        assertEquals("NovaTV-test", server.takeRequest().getHeader("User-Agent"))
    }

    @Test
    fun headerEpgUrlIsDiscoveredByLiveAndUsedAsFallback() = runBlocking {
        // Listeler rehber adresini genelde başlıkta taşır; kullanıcı alanı boş
        // bırakırsa o adres kullanılmalı.
        assertNull(adapter.epg())
        server.enqueue(
            MockResponse().setBody(
                buildString {
                    appendLine("""#EXTM3U url-tvg="http://epg.example/guide.xml"""")
                    appendLine("#EXTINF:-1 group-title=\"G\",Kanal 1")
                    appendLine("http://a/1.ts")
                },
            ),
        )

        assertEquals(1, adapter.live().size)
        assertEquals("http://epg.example/guide.xml", adapter.discoveredEpgUrl())
        assertEquals("http://epg.example/guide.xml", adapter.epg()?.url)
    }

    @Test
    fun streamUrlIsTheChannelUrlAndCatchupIsNull() {
        val channel = Channel(playlistId = 3, remoteId = "http://a/1.ts", name = "A", groupName = "G")
        assertEquals("http://a/1.ts", adapter.streamUrl(channel, StreamFormat.TS))
        assertNull(adapter.catchupUrl(channel, java.time.Instant.EPOCH, 0))
    }

    @Test
    fun catchupUsesChannelModeAndTemplate() {
        val channel = Channel(
            playlistId = 3,
            remoteId = "http://a/1.ts",
            name = "A",
            groupName = "G",
            hasArchive = true,
            catchupType = "append",
            catchupSource = "?start={utc}&dur={duration}",
        )
        val at = java.time.Instant.parse("2026-11-07T17:30:00Z")

        assertEquals(
            "http://a/1.ts?start=${at.epochSecond}&dur=1800",
            adapter.catchupUrl(channel, at, 30),
        )
    }

    /**
     * "Test et" düğmesi adresi gerçekten yoklamalı. Eski gövde sabit `Active`
     * döndürüyordu; ölü adreste de "çalışıyor" diyordu.
     */
    @Test
    fun probeReadsPlaylistAndCountsChannels() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                buildString {
                    appendLine("#EXTM3U")
                    repeat(3) { i ->
                        appendLine("#EXTINF:-1 group-title=\"G\",Kanal $i")
                        appendLine("http://a/$i.ts")
                    }
                },
            ),
        )

        val account = adapter.authenticate()

        assertEquals("Liste erişilebilir · 3 kanal", account.status)
        assertEquals("NovaTV-test", server.takeRequest().getHeader("User-Agent"))
    }

    /** HTTP 200 ile gelen HTML hata sayfası (süresi dolmuş panel) M3U sayılmaz. */
    @Test
    fun probeRejectsHtmlErrorPage() {
        runBlocking {
            server.enqueue(MockResponse().setBody("<html><body>404 Not Found</body></html>"))

            assertThrows(SourceProtocolException::class.java) { runBlocking { adapter.authenticate() } }
        }
    }

    /** Boş yanıt da "erişilebilir" demek değildir. */
    @Test
    fun probeRejectsEmptyBody() {
        runBlocking {
            server.enqueue(MockResponse().setBody(""))

            assertThrows(SourceProtocolException::class.java) { runBlocking { adapter.authenticate() } }
        }
    }

    @Test
    fun probeFailsOnHttpError() {
        runBlocking {
            server.enqueue(MockResponse().setResponseCode(404))

            assertThrows(SourceNetworkException::class.java) { runBlocking { adapter.authenticate() } }
        }
    }

    /**
     * Yoklama penceresinden uzun listede sayı alt sınırdır; uydurulmuş toplam
     * göstermektense "N+ kanal" denir.
     */
    @Test
    fun probeReportsLowerBoundForLongLists() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                buildString {
                    appendLine("#EXTM3U")
                    repeat(5_001) { i ->
                        appendLine("#EXTINF:-1 group-title=\"G\",Kanal $i")
                        appendLine("http://a/$i.ts")
                    }
                },
            ),
        )

        val status = adapter.authenticate().status

        assertTrue("alt sınır bildirilmeli: $status", status.contains("+ kanal"))
    }
}


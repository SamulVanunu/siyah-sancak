package dev.anon.novatv.core.source.stalker

import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.StreamFormat
import dev.anon.novatv.core.network.NovaHttp
import dev.anon.novatv.core.network.SourceHttp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StalkerAdapterTest {

    private lateinit var server: MockWebServer
    private lateinit var adapter: StalkerAdapter

    private val channel = Channel(
        playlistId = 7,
        remoteId = "101",
        name = "TRT 1",
        groupName = "Ulusal",
        sourceCmd = "ffrt http://localhost/ch/101_",
    )

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        adapter = StalkerAdapter(
            playlist = Playlist(id = 7, type = PlaylistType.STALKER, name = "S", baseUrl = server.url("/c/").toString()),
            credentials = Credentials(username = "AA:BB:CC:DD:EE:FF", password = null),
            http = SourceHttp(NovaHttp.client(), userAgent = "NovaTV-test"),
        )
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun streamUrlComesFromCreateLinkAfterHandshakeAndProfile() = runBlocking {
        handshake("tok-1")
        profile()
        link("ffmpeg http://real/101?play_token=p1")

        val url = adapter.resolveStreamUrl(channel, StreamFormat.TS)

        assertEquals("http://real/101?play_token=p1", url)
        assertTrue(server.takeRequest().path!!.contains("action=handshake"))
        assertTrue(server.takeRequest().path!!.contains("action=get_profile"))
        val create = server.takeRequest()
        assertTrue(create.path!!.contains("action=create_link"))
        assertEquals("Bearer tok-1", create.getHeader("Authorization"))
    }

    @Test
    fun expiredTokenIsRenewedOnce() = runBlocking {
        handshake("tok-old")
        profile()
        server.enqueue(MockResponse().setResponseCode(401))
        handshake("tok-new")
        profile()
        link("ffmpeg http://real/101?play_token=p2")

        val url = adapter.resolveStreamUrl(channel, StreamFormat.TS)

        assertEquals("http://real/101?play_token=p2", url)
        repeat(5) { server.takeRequest() }
        assertEquals("Bearer tok-new", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun plainTextAuthorizationFailureAlsoRenewsToken() = runBlocking {
        handshake("tok-old")
        profile()
        server.enqueue(MockResponse().setBody("Authorization failed."))
        handshake("tok-new")
        profile()
        link("ffmpeg http://real/101?play_token=p3")

        assertEquals("http://real/101?play_token=p3", adapter.resolveStreamUrl(channel, StreamFormat.TS))
    }

    @Test
    fun directCmdIsUsedWhenPortalWillNotLink() = runBlocking {
        handshake("tok-1")
        profile()
        server.enqueue(MockResponse().setBody("Authorization failed."))
        handshake("tok-2")
        profile()
        server.enqueue(MockResponse().setBody("Authorization failed."))

        val url = adapter.resolveStreamUrl(channel.copy(sourceCmd = "ffrt http://x/101"), StreamFormat.TS)

        assertEquals("http://x/101", url)
    }

    @Test
    fun oldLiveUrlIsLastResort() = runBlocking {
        // 404 yeniden denenmez; portal tamamen erişilemez durumda.
        server.enqueue(MockResponse().setResponseCode(404))

        val url = adapter.resolveStreamUrl(channel.copy(sourceCmd = null), StreamFormat.HLS)

        assertTrue(url, url.endsWith("/c/play/live.php?mac=AA:BB:CC:DD:EE:FF&stream=101&extension=m3u8"))
    }

    private fun handshake(token: String) =
        server.enqueue(MockResponse().setBody("""{"js":{"token":"$token"}}"""))

    private fun profile() =
        server.enqueue(MockResponse().setBody("""{"js":{"status":"1"}}"""))

    private fun link(cmd: String) =
        server.enqueue(MockResponse().setBody("""{"js":{"cmd":"$cmd"}}"""))
}

package dev.anon.novatv.core.source

import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.network.SourceProtocolException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProvisionResolverTest {

    private lateinit var server: MockWebServer
    private lateinit var resolver: ProvisionResolver

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        resolver = ProvisionResolver(server.url("/kod/").toString(), OkHttpClient())
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun xtreamCodeResolvesAndCodeIsNormalized() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"type":"xtream","name":"Sağlayıcı","url":"http://panel:8080",
                   "username":"u1","password":"p1","epgUrl":"http://panel:8080/xmltv.php","extra":1}""",
            ),
        )

        val source = resolver.resolve(" ss-7k2p ")

        assertEquals(PlaylistType.XTREAM, source.type)
        assertEquals("Sağlayıcı", source.name)
        assertEquals("http://panel:8080", source.url)
        assertEquals(Credentials("u1", "p1"), source.credentials)
        assertEquals("http://panel:8080/xmltv.php", source.epgUrl)
        val request = server.takeRequest()
        assertEquals("/kod/SS-7K2P", request.path)
        assertEquals("application/json", request.getHeader("Accept"))
    }

    @Test
    fun stalkerCodeCarriesMacAsUsername() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"type":"stalker","url":"http://portal/c/","mac":"00:1a:79:aa:bb:cc"}"""))

        val source = resolver.resolve("ABCD12")

        assertEquals(PlaylistType.STALKER, source.type)
        assertEquals(Credentials("00:1A:79:AA:BB:CC", null), source.credentials)
        assertNull(source.name)
    }

    @Test
    fun m3uCodeNeedsOnlyUrl() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"type":"m3u","url":"http://liste/tv.m3u?t=1"}"""))

        val source = resolver.resolve("ABCD12")

        assertEquals(PlaylistType.M3U, source.type)
        assertEquals("http://liste/tv.m3u?t=1", source.url)
    }

    @Test
    fun unknownCodeIsNotFound() {
        server.enqueue(MockResponse().setResponseCode(404))

        val failure = runCatching { runBlocking { resolver.resolve("ABCD12") } }.exceptionOrNull()

        assertTrue(failure is ProvisionCodeNotFoundException)
    }

    @Test
    fun revokedCodeIsRejected() {
        server.enqueue(MockResponse().setResponseCode(403))

        val failure = runCatching { runBlocking { resolver.resolve("ABCD12") } }.exceptionOrNull()

        assertTrue(failure is SourceAuthException)
    }

    @Test
    fun incompleteAnswersAreProtocolErrors() {
        for (body in listOf(
            "<html>",
            """{"url":"http://x"}""",
            """{"type":"xtream","url":"http://x","username":"u"}""",
            """{"type":"stalker","url":"http://x"}""",
            """{"type":"m3u"}""",
        )) {
            server.enqueue(MockResponse().setBody(body))
            val failure = runCatching { runBlocking { resolver.resolve("ABCD12") } }.exceptionOrNull()
            assertTrue(body, failure is SourceProtocolException)
        }
    }

    @Test
    fun malformedCodeNeverHitsTheServer() {
        val failure = runCatching { runBlocking { resolver.resolve("ab") } }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun wellFormedCodes() {
        assertTrue(ProvisionResolver.isWellFormed(ProvisionResolver.normalize("ss 7k2p")))
        assertFalse(ProvisionResolver.isWellFormed("SS/../X"))
        assertFalse(ProvisionResolver.isWellFormed("ABC"))
    }
}

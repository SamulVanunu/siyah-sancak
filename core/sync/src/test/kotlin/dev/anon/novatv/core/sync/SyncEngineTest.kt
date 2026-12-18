package dev.anon.novatv.core.sync

import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.SyncState
import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.source.ProvisionedSource
import dev.anon.novatv.core.source.SourceAdapterRegistry
import dev.anon.novatv.core.source.SourceProvisioner
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncEngineTest {

    private lateinit var db: NovaDatabase
    private lateinit var credentials: FakeCredentialStore
    private lateinit var fake: FakeAdapter
    private lateinit var engine: SyncEngine

    @Before
    fun setUp() {
        db = testDatabase()
        credentials = FakeCredentialStore()
        fake = FakeAdapter()
        engine = SyncEngine(
            db = db,
            playlists = RoomPlaylistRepository(db, credentials, SourceAdapterRegistry(setOf(FakeAdapterFactory(fake)))),
            registry = SourceAdapterRegistry(setOf(FakeAdapterFactory(fake))),
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun successfulSyncWritesChannelsAndMarksOk() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"), channel(remoteId = "11", name = "TRT 2"))

        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals(2, db.channelDao().countByPlaylist(1))
        assertEquals(SyncState.OK.name, db.playlistDao().byId(1)!!.syncState)
        assert(db.playlistDao().byId(1)!!.lastSyncAt != null)
    }

    @Test
    fun provisionCodeRefreshesAddressAndCredentialsBeforeSync() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        credentials.putProvisionCode(1, "SS7K2P")
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        var asked: String? = null
        val engine = engineWith { code ->
            asked = code
            ProvisionedSource(
                type = PlaylistType.XTREAM,
                name = "Sağlayıcı",
                url = "http://yeni-panel:8080",
                credentials = Credentials("yeni", "sifre2"),
                epgUrl = "http://yeni-panel:8080/xmltv.php",
                userAgent = null,
                referer = null,
            )
        }

        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals("SS7K2P", asked)
        val row = db.playlistDao().byId(1)!!
        assertEquals("http://yeni-panel:8080", row.baseUrl)
        assertEquals("http://yeni-panel:8080/xmltv.php", row.epgUrl)
        // Kullanıcının verdiği ad korunur; sağlayıcı adı yalnız eklemede kullanılır.
        assertEquals("Kaynak 1", row.name)
        assertEquals(Credentials("yeni", "sifre2"), credentials.get(1))
        assertEquals("SS7K2P", credentials.getProvisionCode(1))
    }

    @Test
    fun unreachableCodeServerKeepsLastKnownSource() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        credentials.putProvisionCode(1, "SS7K2P")
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        val engine = engineWith { throw java.io.IOException("kapalı") }

        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals("http://localhost:1", db.playlistDao().byId(1)!!.baseUrl)
        assertEquals(demoCredentials(), credentials.get(1))
    }

    @Test
    fun sourcesWithoutCodeNeverAskTheCodeServer() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        var calls = 0
        val engine = engineWith { calls++; error("çağrılmamalı") }

        assertEquals(SyncState.OK, engine.sync(1))
        assertEquals(0, calls)
    }

    private fun engineWith(provisioner: SourceProvisioner) = SyncEngine(
        db = db,
        playlists = RoomPlaylistRepository(db, credentials, SourceAdapterRegistry(setOf(FakeAdapterFactory(fake)))),
        registry = SourceAdapterRegistry(setOf(FakeAdapterFactory(fake))),
        provisioning = provisioner,
    )

    @Test
    fun epgUrlFromPlaylistHeaderIsStoredWhenUserLeftFieldEmpty() = runTest {
        // M3U başlığı `url-tvg` bildirir, kullanıcı EPG alanını doldurmaz:
        // adres kaynak kaydına işlenmezse rehber sonsuza dek boş kalır.
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        fake.discoveredEpg = "http://epg.example/guide.xml"

        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals("http://epg.example/guide.xml", db.playlistDao().byId(1)!!.epgUrl)
    }

    @Test
    fun userProvidedEpgUrlIsNeverOverwritten() = runTest {
        seedPlaylist(db, epgUrl = "http://kullanici.example/guide.xml")
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        fake.discoveredEpg = "http://epg.example/guide.xml"

        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals("http://kullanici.example/guide.xml", db.playlistDao().byId(1)!!.epgUrl)
    }

    @Test
    fun authFailureMarksFailedAndKeepsOldChannels() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"), channel(remoteId = "11", name = "TRT 2"))
        assertEquals(SyncState.OK, engine.sync(1))

        fake.authFailure = SourceAuthException("kimlik reddedildi")

        assertEquals(SyncState.FAILED, engine.sync(1))
        assertEquals(2, db.channelDao().countByPlaylist(1))
        assertEquals(SyncState.FAILED.name, db.playlistDao().byId(1)!!.syncState)
        assertEquals("kimlik reddedildi", db.playlistDao().byId(1)!!.lastError)
    }

    @Test
    fun blockedHostGetsActionableMessage() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.authFailure = java.net.UnknownHostException("Unable to resolve host \"ip02.xyz\"")

        assertEquals(SyncState.FAILED, engine.sync(1))

        val error = db.playlistDao().byId(1)!!.lastError.orEmpty()
        assert(error.contains("Güvenli DNS")) { error }
    }

    @Test
    fun syncFailureReasonNeverLeaksUrlOrCredentials() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.authFailure = SourceAuthException(
            "İstek başarısız: https://panel.example/get.php?username=ali&password=cok-gizli",
        )

        assertEquals(SyncState.FAILED, engine.sync(1))

        val error = db.playlistDao().byId(1)!!.lastError.orEmpty()
        assert(error.isNotBlank())
        assert(!error.contains("cok-gizli")) { "şifre sızdı: $error" }
        assert(!error.contains("panel.example")) { "adres sızdı: $error" }
        assert(!error.contains("ali")) { "kullanıcı adı sızdı: $error" }
    }

    @Test
    fun successfulSyncClearsPreviousError() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.authFailure = SourceAuthException("kimlik reddedildi")
        assertEquals(SyncState.FAILED, engine.sync(1))

        fake.authFailure = null
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        assertEquals(SyncState.OK, engine.sync(1))

        assertEquals(null, db.playlistDao().byId(1)!!.lastError)
    }

    @Test
    fun twoChannelsWithSameTvgIdAreBothWritten() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(
            channel(remoteId = "20", name = "TRT 1 HD"),
            channel(remoteId = "21", name = "TRT 1 Yedek"),
        )

        assertEquals(SyncState.OK, engine.sync(1))
        assertEquals(2, db.channelDao().countByPlaylist(1))
    }

    @Test
    fun concurrentSyncCallsNeverOverlap() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        fake.liveDelayMs = 100

        coroutineScope {
            val first = async { engine.sync(1) }
            val second = async { engine.sync(1) }
            first.await()
            second.await()
        }

        assertEquals(1, fake.maxConcurrent.get())
    }

    @Test
    fun emptyLiveMarksPartialAndKeepsOldChannels() = runTest {
        seedPlaylist(db)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))
        assertEquals(SyncState.OK, engine.sync(1))

        fake.channels = emptyList()

        assertEquals(SyncState.PARTIAL, engine.sync(1))
        assertEquals(1, db.channelDao().countByPlaylist(1))
        assertEquals(SyncState.PARTIAL.name, db.playlistDao().byId(1)!!.syncState)
    }

    @Test
    fun inactivePlaylistIsNotSynced() = runTest {
        seedPlaylist(db, active = false)
        credentials.put(1, demoCredentials())
        fake.channels = listOf(channel(remoteId = "10", name = "TRT 1"))

        assertEquals(SyncState.FAILED, engine.sync(1))
        assertEquals(0, fake.liveCalls.get())
        assertEquals(0, db.channelDao().countByPlaylist(1))
    }

    private fun demoCredentials() = dev.anon.novatv.core.model.Credentials("demo", "demo")
}

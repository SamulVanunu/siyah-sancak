package dev.anon.novatv.app.common

import android.content.Context
import androidx.work.WorkManager
import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.settings.CrashLog
import dev.anon.novatv.core.settings.CredentialStore
import dev.anon.novatv.core.settings.EncryptedCredentialStore
import dev.anon.novatv.core.settings.PreferenceStore
import dev.anon.novatv.core.network.NovaHttp
import dev.anon.novatv.core.source.ProvisionResolver
import dev.anon.novatv.core.source.SourceAdapterRegistry
import dev.anon.novatv.core.source.SourceProvisioner
import dev.anon.novatv.core.source.m3u.M3uFactory
import dev.anon.novatv.core.source.stalker.StalkerFactory
import dev.anon.novatv.core.source.xstream.XtreamFactory
import dev.anon.novatv.core.sync.EpgRepository
import dev.anon.novatv.core.sync.RoomChannelRepository
import dev.anon.novatv.core.sync.RoomLibraryRepository
import dev.anon.novatv.core.sync.RoomPlaylistRepository
import dev.anon.novatv.core.sync.RoomProfileRepository
import dev.anon.novatv.core.sync.SearchRepository
import dev.anon.novatv.core.sync.StreamResolver
import dev.anon.novatv.core.sync.SyncEngine
import dev.anon.novatv.core.sync.SyncScheduler

/** Elle kurulan uygulama grafiği; Hilt P3'te devreye alınana kadar tek yerden bağlar. */
class NovaGraph(context: Context) {

    private val appContext = context.applicationContext

    val database: NovaDatabase = NovaDatabase.build(appContext)
    val preferences: PreferenceStore = PreferenceStore.create(appContext)
    val crashLog: CrashLog = CrashLog(appContext)
    val credentials: CredentialStore = EncryptedCredentialStore.open(appContext)
    val registry: SourceAdapterRegistry = SourceAdapterRegistry(
        setOf(XtreamFactory(), M3uFactory(), StalkerFactory()),
    )

    val playlists: RoomPlaylistRepository = RoomPlaylistRepository(database, credentials, registry)
    val channels: RoomChannelRepository = RoomChannelRepository(database, preferences)
    val streamResolver: StreamResolver = StreamResolver(playlists, credentials, registry)

    val epg: EpgRepository by lazy { EpgRepository(database, playlists, registry, preferences) }
    val library: RoomLibraryRepository by lazy {
        RoomLibraryRepository(database, playlists, registry, streamResolver, preferences)
    }
    val profiles: RoomProfileRepository by lazy { RoomProfileRepository(database, preferences) }
    val search: SearchRepository by lazy { SearchRepository(database, preferences) }

    /**
     * Kod sunucusu: `gradle.properties`'te (ya da `-P` ile)
     * `siyahsancak.provisionUrl` verilirse açılır; boşsa "Kod ile ekle" gizli.
     */
    val provisioning: SourceProvisioner? by lazy {
        BuildConfig.PROVISION_URL.takeIf { it.isNotBlank() }?.let { url ->
            ProvisionResolver(url, NovaHttp.client())
        }
    }

    val syncEngine: SyncEngine by lazy {
        SyncEngine(database, playlists, registry, library = library, epg = epg, provisioning = provisioning)
    }

    // WorkManager yalnızca ilk ihtiyaçta kurulur; Application yapılandırmasıyla döngüye girmez.
    val syncScheduler: SyncScheduler by lazy {
        SyncScheduler(WorkManager.getInstance(appContext), syncEngine)
    }
}

package dev.anon.novatv.core.sync

import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.database.mapper.toEntity
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.SyncState
import dev.anon.novatv.core.source.SourceProvisioner
import dev.anon.novatv.core.source.SourceAdapterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

enum class SyncStage { AUTHENTICATING, CHANNELS, SAVING, LIBRARY, EPG }

sealed interface SyncEvent {
    data class Progress(
        val playlistId: Long,
        val stage: SyncStage,
        val done: Int,
        val total: Int? = null,
    ) : SyncEvent

    data class Finished(
        val playlistId: Long,
        val state: SyncState,
        val message: String? = null,
    ) : SyncEvent
}

class SyncEngine(
    private val db: NovaDatabase,
    private val playlists: PlaylistRepository,
    private val registry: SourceAdapterRegistry,
    private val library: LibraryRepository? = null,
    private val epg: EpgRepository? = null,
    /** Ekran kapansa da süren senkronlar için uygulama kapsamı. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Kodla eklenen kaynakların kodunu her senkronda yeniden çözer; yoksa kapalı. */
    private val provisioning: SourceProvisioner? = null,
) {

    private val mutex = Mutex()
    private val eventsFlow = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 64)
    private val tokenSequence = AtomicLong(System.currentTimeMillis())

    fun events(): Flow<SyncEvent> = eventsFlow.asSharedFlow()

    /**
     * Ekrandan bağımsız senkron başlatır. Kullanıcı "Yenile"ye basıp hemen
     * kanal listesine dönse bile indirme sürer; sonuç Room'a yazılır.
     */
    fun requestSync(playlistId: Long): Job = scope.launch {
        runCatching { sync(playlistId) }
    }

    /** Aynı anda tek senkron; ikinci çağrı kilitte bekler, çakışmaz. */
    suspend fun sync(playlistId: Long): SyncState = mutex.withLock {
        val (playlist, credentials) = refreshFromCode(playlists.load(playlistId))
        if (!playlist.isActive) {
            return@withLock finish(playlistId, SyncState.FAILED, "Playlist pasif")
        }

        db.playlistDao().setSyncState(playlistId, SyncState.RUNNING.name)
        emit(SyncEvent.Progress(playlistId, SyncStage.AUTHENTICATING, done = 0))

        try {
            val adapter = registry.adapterFor(playlist, credentials)
            adapter.authenticate()

            emit(SyncEvent.Progress(playlistId, SyncStage.CHANNELS, done = 0))
            val channels = adapter.live { done ->
                emit(SyncEvent.Progress(playlistId, SyncStage.CHANNELS, done = done))
            }

            if (channels.isEmpty()) {
                return@withLock finish(
                    playlistId,
                    SyncState.PARTIAL,
                    "Kaynak kanal döndürmedi; mevcut liste korundu",
                )
            }

            emit(SyncEvent.Progress(playlistId, SyncStage.SAVING, done = channels.size, total = channels.size))
            val token = tokenSequence.incrementAndGet()
            db.channelDao().replaceForPlaylist(
                playlistId = playlistId,
                token = token,
                items = channels.map { it.copy(playlistId = playlistId).toEntity(syncToken = token) },
            )

            // Film/dizi ve rehber isteğe bağlı: biri başarısız olsa da kanal
            // listesi geçerli kalır, kullanıcı canlı TV'yi izlemeye devam eder.
            // M3U başlığı rehber adresini bildirip kullanıcı EPG alanını boş
            // bıraktıysa adresi kaynak kaydına işle: aksi halde rehber sessizce
            // boş kalır ve kullanıcının görebileceği bir iz kalmaz.
            if (playlist.epgUrl.isNullOrBlank()) {
                adapter.discoveredEpgUrl()?.takeIf { it.isNotBlank() }?.let { url ->
                    db.playlistDao().setEpgUrl(playlistId, url)
                }
            }
            library?.let { repo ->
                emit(SyncEvent.Progress(playlistId, SyncStage.LIBRARY, done = 0))
                runCatching { repo.sync(playlistId) }
            }
            epg?.let { repo ->
                emit(SyncEvent.Progress(playlistId, SyncStage.EPG, done = 0))
                runCatching { repo.syncIfStale(playlistId) }
            }

            finish(playlistId, SyncState.OK, null)
        } catch (e: CancellationException) {
            db.playlistDao().setSyncState(playlistId, SyncState.FAILED.name)
            db.playlistDao().setLastError(playlistId, null)
            throw e
        } catch (e: Exception) {
            finish(playlistId, SyncState.FAILED, e.message ?: e::class.simpleName)
        }
    }

    private suspend fun finish(playlistId: Long, state: SyncState, message: String?): SyncState {
        // Neden yalnızca gerçek hatada görünür; kısmi/başarılı senkronda temizlenir.
        val lastError = if (state == SyncState.FAILED) sanitizeSyncMessage(message) else null
        if (state == SyncState.OK || state == SyncState.PARTIAL) {
            db.playlistDao().markSync(playlistId, System.currentTimeMillis(), state.name)
        } else {
            db.playlistDao().setSyncState(playlistId, state.name)
        }
        db.playlistDao().setLastError(playlistId, lastError)
        emit(SyncEvent.Finished(playlistId, state, message))
        return state
    }

    private fun emit(event: SyncEvent) {
        eventsFlow.tryEmit(event)
    }

    /**
     * Kaynak bir kodla eklendiyse kodu yeniden çözer: sağlayıcı adresi ya da
     * şifreyi değiştirdiyse kullanıcı bir şey yapmadan yeni değerler yazılır.
     * Kod sunucusu yanıt vermezse son bilinen değerlerle devam edilir.
     */
    private suspend fun refreshFromCode(
        loaded: Pair<Playlist, Credentials?>,
    ): Pair<Playlist, Credentials?> {
        val (playlist, credentials) = loaded
        val code = playlist.provisionCode ?: return loaded
        val resolver = provisioning ?: return loaded
        val fresh = try {
            resolver.resolve(code)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return loaded
        }
        val updated = playlist.copy(
            type = fresh.type,
            baseUrl = fresh.url,
            epgUrl = fresh.epgUrl ?: playlist.epgUrl,
            userAgent = fresh.userAgent ?: playlist.userAgent,
            referer = fresh.referer ?: playlist.referer,
        )
        if (updated != playlist) playlists.update(updated)
        if (fresh.credentials != credentials) playlists.updateCredentials(playlist.id, fresh.credentials)
        return updated to fresh.credentials
    }
}

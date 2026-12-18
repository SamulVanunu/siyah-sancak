package dev.anon.novatv.feature.playlists

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.anon.novatv.core.model.Credentials
import dev.anon.novatv.core.model.Playlist
import dev.anon.novatv.core.model.PlaylistType
import dev.anon.novatv.core.model.SourceAccount
import dev.anon.novatv.core.model.SyncState
import dev.anon.novatv.core.model.redactUrl
import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.network.SourceNetworkException
import dev.anon.novatv.core.network.SourceProtocolException
import dev.anon.novatv.core.source.ProvisionCodeNotFoundException
import dev.anon.novatv.core.source.ProvisionResolver
import dev.anon.novatv.core.source.SourceAdapterRegistry
import dev.anon.novatv.core.source.SourceProvisioner
import dev.anon.novatv.core.sync.PlaylistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

data class PlaylistFormState(
    val id: Long? = null,
    val name: String = "",
    val type: PlaylistType = PlaylistType.XTREAM,
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val epgUrl: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val syncIntervalHours: String = "24",
    val testing: Boolean = false,
    val saving: Boolean = false,
    val testResult: String? = null,
    val error: String? = null,
    val savedId: Long? = null,
    /** "Kod ile ekle" yalnız bir kod sunucusu yapılandırıldıysa görünür. */
    val codeEnabled: Boolean = false,
    /** Kullanıcının yazdığı kod (henüz çözülmemiş olabilir). */
    val code: String = "",
    /** Çözülüp forma uygulanmış kod; kaydedilince kaynakla saklanır. */
    val provisionCode: String? = null,
    val resolving: Boolean = false,
) {
    val canResolve: Boolean
        get() = codeEnabled && !resolving && code.isNotBlank()

    val canSave: Boolean
        get() = name.isNotBlank() && url.isNotBlank() && when (type) {
            PlaylistType.XTREAM -> username.isNotBlank() && password.isNotBlank()
            PlaylistType.M3U -> true
            PlaylistType.STALKER -> MAC_PATTERN.matches(username.trim())
        }

    val connectionStatus: String?
        get() = testResult

    private companion object {
        val MAC_PATTERN = Regex("""^(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$""")
    }
}

/**
 * Panel durumunu Türkçe gösterir. Xtream panelleri `Active`/`Expired` gibi
 * İngilizce değerler döndürür; bilinmeyen değer olduğu gibi bırakılır ki
 * kullanıcı panelde gördüğü metni arayüzde de bulabilsin.
 */
internal fun accountStatusLabel(status: String): String = when (status.trim().lowercase()) {
    "active" -> "Etkin"
    "trial" -> "Deneme süresi"
    "expired" -> "Süresi dolmuş"
    "banned", "disabled" -> "Kapalı"
    else -> status.trim()
}

/**
 * Bağlantı denemesinin hatasını anlaşılır bir satıra çevirir.
 *
 * Önceden her başarısızlık `error.message ?: "Bağlantı kurulamadı"` ile tek
 * kelimeye iniyordu; mesajı olmayan bir `IOException` ya da iptal durumunda
 * kullanıcı kendi sunucusu hakkında hiçbir bilgi alamıyordu. Bilinen hata
 * sınıfları Türkçe karşılığıyla söylenir, bilinende en azından sınıf adı kalır.
 */
internal fun testFailureLabel(error: Throwable): String = when (error) {
    is SourceAuthException -> "Kimlik reddedildi — kullanıcı adı veya şifre hatalı"
    is SourceProtocolException -> error.message ?: "Adres beklenen yanıtı vermedi"
    is SourceNetworkException -> error.message ?: "Sunucuya ulaşılamadı"
    is UnknownHostException -> "Sunucu bulunamadı — adresi denetleyin"
    is ConnectException -> "Sunucuya bağlanılamadı — adres ve portu denetleyin"
    is SocketTimeoutException -> "Sunucu yanıt vermedi (zaman aşımı)"
    is SSLException -> "Güvenli bağlantı kurulamadı — sertifika hatası"
    else -> error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}

/** Kod çözme hatasını anlaşılır bir satıra çevirir. */
internal fun codeFailureLabel(error: Throwable): String = when (error) {
    is ProvisionCodeNotFoundException -> "Kod bulunamadı — harfleri denetleyin"
    is SourceAuthException -> "Kod geçersiz ya da iptal edilmiş"
    is IllegalArgumentException -> "Kod biçimi geçersiz"
    else -> testFailureLabel(error)
}

class PlaylistFormViewModel(
    private val repository: PlaylistRepository,
    private val playlistId: Long? = null,
    /**
     * Kaynağı gerçekten yoklar; varsayılanı yok çünkü "her zaman başarılı" bir
     * varsayılan, bağlamayı unutturan bir grafikte düğmeyi sessizce yalancıya
     * çevirir (eski halde M3U testi her adreste "Active" diyordu).
     */
    private val testConnection: suspend (Playlist, Credentials) -> SourceAccount,
    /** Kodu kaynağa çevirir; `null` ise "Kod ile ekle" gizlenir. */
    private val provisioner: SourceProvisioner? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PlaylistFormState(id = playlistId, codeEnabled = provisioner != null),
    )
    val state: StateFlow<PlaylistFormState> = _state.asStateFlow()

    init {
        if (playlistId != null) load(playlistId)
    }

    fun setName(value: String) = _state.update { it.copy(name = value, error = null) }
    fun setType(value: PlaylistType) {
        _state.update { it.copy(type = value, error = null, testResult = null) }
    }
    fun setUrl(value: String) = _state.update { it.copy(url = value, error = null) }
    fun setUsername(value: String) = _state.update { it.copy(username = value, error = null) }
    fun setPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun setEpgUrl(value: String) = _state.update { it.copy(epgUrl = value) }
    fun setUserAgent(value: String) = _state.update { it.copy(userAgent = value) }
    fun setReferer(value: String) = _state.update { it.copy(referer = value) }
    /** Kod değişirse eski bağ kopar; yeni kod çözülene ya da alan boş kalana dek kaynak koddan bağımsızdır. */
    fun setCode(value: String) = _state.update {
        val bound = it.provisionCode?.takeIf { code -> code == ProvisionResolver.normalize(value) }
        it.copy(code = value, provisionCode = bound, error = null)
    }

    /**
     * Kodu sunucuda çözer ve formu doldurur. Kullanıcı sonra test edip
     * kaydeder; kod kaynakla birlikte saklanır ve her senkronda yeniden
     * çözülür. Kullanıcının yazdığı ad korunur, boşsa sağlayıcının adı girer.
     */
    fun resolveCode() {
        val snapshot = _state.value
        val resolver = provisioner ?: return
        if (!snapshot.canResolve) return
        val code = ProvisionResolver.normalize(snapshot.code)
        _state.update { it.copy(resolving = true, error = null, testResult = null) }
        viewModelScope.launch {
            try {
                val source = resolver.resolve(code)
                _state.update {
                    it.copy(
                        resolving = false,
                        code = code,
                        provisionCode = code,
                        name = it.name.ifBlank { source.name ?: "Kodlu kaynak" },
                        type = source.type,
                        url = source.url,
                        username = source.credentials.username.orEmpty(),
                        password = source.credentials.password.orEmpty(),
                        epgUrl = source.epgUrl.orEmpty(),
                        userAgent = source.userAgent.orEmpty(),
                        referer = source.referer.orEmpty(),
                        testResult = "Kod çözüldü",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(resolving = false, error = codeFailureLabel(error)) }
            }
        }
    }

    fun setSyncInterval(value: String) = _state.update { it.copy(syncIntervalHours = value.filter { ch -> ch.isDigit() }) }

    fun test() {
        val snapshot = _state.value
        if (!snapshot.canSave || snapshot.testing) return
        _state.update { it.copy(testing = true, error = null, testResult = null) }
        viewModelScope.launch {
            try {
                val account = testConnection(snapshot.toPlaylist(), snapshot.toCredentials())
                _state.update {
                    it.copy(testing = false, testResult = accountStatusLabel(account.status))
                }
            } catch (cancelled: CancellationException) {
                // Ekran kapanırken gelen iptal bir hata değil; kullanıcıya
                // "bağlantı hatası" diye gösterilmez.
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Bağlantı denemesi başarısız: ${redactUrl(snapshot.url)}", error)
                _state.update { it.copy(testing = false, error = testFailureLabel(error)) }
            }
        }
    }

    fun save() {
        val snapshot = _state.value
        if (!snapshot.canSave || snapshot.saving) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val existing = repository.observeAll().first().firstOrNull { it.id == snapshot.id }
                val nextOrder = existing?.sortOrder
                    ?: (repository.observeAll().first().maxOfOrNull { it.sortOrder }?.plus(1) ?: 0)
                val playlist = snapshot.toPlaylist().copy(
                    isActive = existing?.isActive ?: true,
                    sortOrder = nextOrder,
                    lastSyncAt = existing?.lastSyncAt,
                    syncState = existing?.syncState ?: SyncState.NEVER,
                )
                val credentials = snapshot.toCredentials()
                val id = if (playlist.id == 0L) {
                    repository.add(playlist, credentials)
                } else {
                    repository.update(playlist)
                    repository.updateCredentials(playlist.id, credentials)
                    playlist.id
                }
                repository.setProvisionCode(id, snapshot.provisionCode)
                id
            }.onSuccess { id ->
                _state.update { it.copy(saving = false, savedId = id) }
            }.onFailure { error ->
                _state.update { it.copy(saving = false, error = error.message ?: "Kaydedilemedi") }
            }
        }
    }

    private fun load(id: Long) {
        viewModelScope.launch {
            runCatching { repository.load(id) }
                .onSuccess { (playlist, credentials) ->
                    _state.update {
                        it.copy(
                            id = playlist.id,
                            name = playlist.name,
                            type = playlist.type,
                            url = playlist.baseUrl,
                            username = credentials?.username ?: playlist.username.orEmpty(),
                            password = credentials?.password.orEmpty(),
                            epgUrl = playlist.epgUrl.orEmpty(),
                            userAgent = playlist.userAgent.orEmpty(),
                            referer = playlist.referer.orEmpty(),
                            syncIntervalHours = playlist.syncIntervalHours.toString(),
                            code = playlist.provisionCode.orEmpty(),
                            provisionCode = playlist.provisionCode,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(error = error.message ?: "Kaynak yüklenemedi") }
                }
        }
    }

    private fun PlaylistFormState.toPlaylist() = Playlist(
        id = id ?: 0L,
        type = type,
        name = name.trim(),
        baseUrl = url.trim(),
        // Kimlik bilgisi (Xtream kullanıcısı, Stalker MAC'i) Room'a yazılmaz;
        // yalnızca Keystore'lu depoda tutulur.
        username = null,
        epgUrl = epgUrl.trim().ifBlank { null },
        userAgent = userAgent.trim().ifBlank { null },
        referer = referer.trim().ifBlank { null },
        syncIntervalHours = syncIntervalHours.toIntOrNull()?.coerceIn(1, 168) ?: 24,
    )

    private fun PlaylistFormState.toCredentials() = Credentials(
        username = username.trim().ifBlank { null },
        password = password.takeIf { type == PlaylistType.XTREAM }?.ifBlank { null },
    )

    companion object {
        const val TAG = "PlaylistForm"

        fun factory(
            repository: PlaylistRepository,
            playlistId: Long? = null,
            registry: SourceAdapterRegistry? = null,
            provisioner: SourceProvisioner? = null,
        ) = viewModelFactory {
            initializer {
                PlaylistFormViewModel(
                    repository = repository,
                    playlistId = playlistId,
                    testConnection = { playlist, credentials ->
                        requireNotNull(registry) { "Kaynak kayıt defteri yok" }
                            .adapterFor(playlist, credentials)
                            .authenticate()
                    },
                    provisioner = provisioner,
                )
            }
        }
    }
}

@file:OptIn(UnstableApi::class)

package dev.anon.novatv.core.player

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.HttpDataSource
import dev.anon.novatv.core.network.NovaDns
import dev.anon.novatv.core.network.NovaHttp
import okhttp3.OkHttpClient
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Kaynak türü — adresteki manifest ipucundan (.m3u8/.mpd) çıkarılır. */
enum class SourceKind { HLS, DASH, PROGRESSIVE }

/**
 * Saf yardımcı: desteklenen üç kaynak fabrikasından URL'e uygun olanı seçer.
 * Testler bu fonksiyonu sahte fabrikalarla doğrular.
 */
fun <T> mediaSourceFor(
    url: String,
    hls: (String) -> T,
    dash: (String) -> T,
    progressive: (String) -> T,
): T = when (sourceKindFor(url)) {
    SourceKind.HLS -> hls(url)
    SourceKind.DASH -> dash(url)
    SourceKind.PROGRESSIVE -> progressive(url)
}

fun sourceKindFor(url: String): SourceKind {
    val clean = url.substringBefore('#')
    val path = clean.substringBefore('?').lowercase(Locale.ROOT)
    // Vekil adresler gerçek akışı sorguda taşır ("?url=.../index.m3u8"); yol
    // uzantısız kalınca HLS ilerleyen (progressive) kaynak sayılıp hata veriyordu.
    // Yol kararı önce gelir, böylece ".ts?imza=..." gibi adresler etkilenmez.
    val query = clean.substringAfter('?', missingDelimiterValue = "").lowercase(Locale.ROOT)
    return when {
        path.endsWith(".m3u8") -> SourceKind.HLS
        path.endsWith(".mpd") -> SourceKind.DASH
        path.endsWith(".ts") || path.endsWith(".mpegts") -> SourceKind.PROGRESSIVE
        query.contains(".m3u8") -> SourceKind.HLS
        query.contains(".mpd") -> SourceKind.DASH
        else -> SourceKind.PROGRESSIVE
    }
}

/**
 * Media3 hatalarını kullanıcıya gösterilebilir duruma çeviren saf kural.
 * Ağ/HTTP kaynaklı hatalar yeniden denenebilir; kapsayıcı/kodek/DRM hataları değil.
 */
internal object PlaybackErrorPolicy {

    fun isDecoderFailure(error: PlaybackException): Boolean = when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        -> true

        else -> false
    }

    fun map(error: PlaybackException): PlaybackState.Failed = PlaybackState.Failed(
        reason = reason(error),
        retryable = isRetryable(error),
    )

    private fun reason(error: PlaybackException): String {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return httpReason(cause.responseCode)
        }
        if (hasCause<UnknownHostException>(cause)) {
            return "Sunucu adresi çözülemedi; adres engelli olabilir. " +
                "Ayarlar'dan Güvenli DNS'i açın ya da VPN kullanın."
        }
        // Media3'ün İngilizce/teknik metni yerine ne olduğunu söyleyen kısa
        // Türkçe karşılık; tanınmayan kodlarda ham mesaja düşülür.
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                return "Yayın biçimi tanınmadı (desteklenmeyen kapsayıcı)."

            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                return "Yayın dosyası bozuk görünüyor."

            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                return "Yayın listesi (manifest) desteklenmiyor."

            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                return "Yayın listesi (manifest) bozuk."

            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            -> return "Bu cihaz yayının görüntü ya da ses biçimini çözemiyor."

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            -> return "Kodek başlatılamadı; cihaz bu biçimi desteklemiyor olabilir."

            PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
            PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
            PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
            PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
            PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
            PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
            PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
            -> return "Yayın DRM ile korunuyor; bu cihazda açılamıyor."

            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                return "Sunucuya ulaşılamadı (zaman aşımı)."

            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                return "Sunucuya bağlanılamadı."

            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                return "Dosya ya da yayın bulunamadı."

            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                return "Şifresiz (http) bağlantıya bu sürümde izin verilmiyor."

            PlaybackException.ERROR_CODE_IO_UNSPECIFIED ->
                return if (hasStuckCause(cause)) {
                    "Canlı yayın akışı kesildi; kaynak yeni parça göndermiyor."
                } else {
                    "Yayın akışı alınamadı (bağlantı hatası)."
                }

            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ->
                return "Canlı yayın penceresinin gerisinde kaldı."

            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                return "Sunucu yayını reddetti."
        }
        return cause?.message?.takeIf { it.isNotBlank() }
            ?: error.message?.takeIf { it.isNotBlank() }
            ?: "Oynatma hatası"
    }

    /** Sağlayıcının HTTP yanıtını ne yapılacağını söyleyen bir cümleye çevirir. */
    internal fun httpReason(code: Int): String = when (code) {
        401, 403 -> "Sağlayıcı yayını reddetti (HTTP $code). Aynı anda izleme sınırı " +
            "dolmuş olabilir ya da sağlayıcı bu ağı (VPN, başka ülke) kabul etmiyor."
        404 -> "Yayın sunucuda bulunamadı (HTTP 404); kanal kaldırılmış olabilir."
        429 -> "Sağlayıcı çok fazla istek aldı (HTTP 429); biraz bekleyip yeniden deneyin."
        in 500..599 -> "Sağlayıcının sunucusu hata verdi (HTTP $code); biraz sonra yeniden deneyin."
        else -> "Sunucu yayını reddetti (HTTP $code)."
    }

    private inline fun <reified T : Throwable> hasCause(cause: Throwable?): Boolean {
        var current = cause
        var depth = 0
        while (current != null && depth < 8) {
            if (current is T) return true
            current = current.cause
            depth++
        }
        return false
    }

    /**
     * Canlı yayında segment gelmeyi bırakınca Media3 HLS izleyicisi
     * `HlsPlaylistTracker.PlaylistStuckException` atar; DASH'ta benzer durum
     * `BehindLiveWindowException`. Her ikisi de "yayın bir süre oynayıp kesildi"
     * demek, "sunucuya ulaşılamadı" değil. Sınıflar doğrudan referans
     * alınamıyor (ilkinin kurucusu `android.net.Uri` istiyor, modül bağımlılığı
     * implementation), o yüzden neden zincirindeki ada bakılır.
     */
    private fun hasStuckCause(cause: Throwable?): Boolean {
        var current = cause
        while (current != null) {
            val name = current.javaClass.simpleName
            if (name == "PlaylistStuckException" || name == "BehindLiveWindowException") return true
            current = current.cause
        }
        return false
    }

    private fun isRetryable(error: PlaybackException): Boolean = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
        -> true

        else -> false
    }

    /**
     * Canlı yayında oynatıcı pencerenin gerisine düştüğünde (yavaş cihaz ya da
     * uzun tampon kesintisi) hata kalıcı değildir: liste baştan okunursa
     * yayına dönülür. Emülatörde 1080p bir kanal yavaş çözülünce bu durum
     * görüldü ve kullanıcıya çevrilmemiş "Source error" yazıyordu.
     */
    fun restartsLiveWindow(error: PlaybackException): Boolean =
        error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
}

/**
 * ExoPlayer sarmalayıcısı: durum, parça seçimi, oran, tampon ve hata davranışı.
 * Tüm metotlar ana iş parçacığından çağrılmalıdır.
 */
class PlaybackController(private val context: Context) {

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackChoice>>(emptyList())
    val audioTracks: StateFlow<List<TrackChoice>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<TrackChoice>>(emptyList())
    val subtitleTracks: StateFlow<List<TrackChoice>> = _subtitleTracks.asStateFlow()

    private val _canSeekBack = MutableStateFlow(false)
    val canSeekBack: StateFlow<Boolean> = _canSeekBack.asStateFlow()

    private val _aspect = MutableStateFlow(VideoAspect.FIT)
    val aspect: StateFlow<VideoAspect> = _aspect.asStateFlow()

    /** Donanım çözmeden yazılıma düşüldüğünde bir kez doldurulur; UI gösterip temizler. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var lastTracks: Tracks? = null
    private var currentUrl: String? = null

    /**
     * Canlı pencere geride kaldığında yapılan yeniden bağlanma sayısı; yayın
     * hazır duruma gelince sıfırlanır, böylece saatler sonra yaşanan yeni bir
     * kesinti de toparlanabilir.
     */
    private var liveRestarts = 0
    private var currentHeaders: Map<String, String> = emptyMap()
    private var currentSubtitle: SubtitleSpec? = null

    // buildPlayer() bu alanları okur; player en son kurulmalı.
    private var hardwareDecoding = true
    private var tunneling = Build.VERSION.SDK_INT >= 29 && isTelevision()
    private var bufferMs = DEFAULT_BUFFER_MS

    private var exoPlayer: ExoPlayer = buildPlayer()

    /** UI'ın `PlayerView`e bağlayacağı güncel oynatıcı. */
    val player: Player
        get() = exoPlayer

    /** Yalnızca testlerin hazırlama sayısını görmesi için. */
    private val _videoFrameRate = MutableStateFlow(0f)

    /** Son video parçasının kare hızı; AFR eşleşmesi için. */
    val videoFrameRate: StateFlow<Float> = _videoFrameRate.asStateFlow()

    internal var prepareCount = 0
        private set

    internal val hardwareDecodingEnabled: Boolean
        get() = hardwareDecoding

    private val listener = object : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) = updateState()

        override fun onIsPlayingChanged(isPlaying: Boolean) = updateState()

        override fun onTracksChanged(tracks: Tracks) = refreshTracks(tracks)

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = updateCanSeekBack()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = updateCanSeekBack()

        override fun onPlayerError(error: PlaybackException) = handleError(error)
    }

    init {
        exoPlayer.addListener(listener)
        exoPlayer.addAnalyticsListener(EventLogger())
    }

    fun prepare(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0,
        subtitle: SubtitleSpec? = null,
    ) {
        currentUrl = url
        currentHeaders = headers
        currentSubtitle = subtitle
        prepareCount += 1
        _state.value = PlaybackState.Buffering
        exoPlayer.setMediaSource(
            createMediaSource(url, headers, subtitle),
            startPositionMs.coerceAtLeast(0),
        )
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun play() {
        exoPlayer.play()
    }

    fun pause() {
        exoPlayer.pause()
    }

    /**
     * Kumandanın tek oynat/duraklat tuşu: çalıyorsa duraklatır, durmuşsa
     * sürdürür. TV kumandalarında ayrı "oynat" ve "duraklat" tuşu çoğu zaman
     * yoktur; `play()`/`pause()` çiftini çağıranın bilmesi gerekmez.
     */
    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    /** VOD ilerlemesi için anlık konum ve süre; canlı yayında süre 0'dır. */
    val positionMs: Long get() = exoPlayer.currentPosition

    val durationMs: Long
        get() = exoPlayer.duration.let { if (it > 0) it else 0L }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0))
        updateCanSeekBack()
    }

    fun seekBack(ms: Long) {
        if (!_canSeekBack.value) return
        val target = (exoPlayer.currentPosition - ms).coerceAtLeast(0)
        exoPlayer.seekTo(target)
        updateCanSeekBack()
    }

    fun selectAudio(id: String) = selectTrack(C.TRACK_TYPE_AUDIO, id)

    fun selectSubtitle(id: String?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (id == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val resolved = resolveTrack(C.TRACK_TYPE_TEXT, id) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(
                TrackSelectionOverride(resolved.group.mediaTrackGroup, listOf(resolved.trackIndex)),
            )
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun setAspect(aspect: VideoAspect) {
        _aspect.value = aspect
    }

    fun setBufferMs(ms: Int) {
        val clamped = ms.coerceAtLeast(MIN_BUFFER_MS)
        if (clamped == bufferMs) return
        bufferMs = clamped
        rebuildFromCurrentPosition()
    }

    fun setHardwareDecoding(enabled: Boolean) {
        if (enabled == hardwareDecoding) return
        hardwareDecoding = enabled
        rebuildFromCurrentPosition()
    }

    fun setTunneling(enabled: Boolean) {
        if (enabled == tunneling) return
        tunneling = enabled
        rebuildFromCurrentPosition()
    }

    fun clearNotice() {
        _notice.value = null
    }

    /** Oynatıcı ekranında kısa süreli bilgi gösterir (ör. dosya seçici yok). */
    fun showNotice(text: String) {
        _notice.value = text
    }

    fun release() {
        exoPlayer.removeListener(listener)
        exoPlayer.release()
        _state.value = PlaybackState.Idle
    }

    internal fun handleErrorForTest(error: PlaybackException) = handleError(error)

    private fun handleError(error: PlaybackException) {
        if (hardwareDecoding && PlaybackErrorPolicy.isDecoderFailure(error)) {
            hardwareDecoding = false
            _notice.value = "Donanım çözme başarısız; yazılım çözmeye geçildi."
            rebuildFromCurrentPosition()
            return
        }
        val url = currentUrl
        if (PlaybackErrorPolicy.restartsLiveWindow(error) && url != null && liveRestarts < MAX_LIVE_RESTARTS) {
            // Hata ekranı göstermeden canlı kenara dön: listenin baştan
            // okunması yeterli. Sayaç sınırlı; döngüye giren kaynakta hata
            // ekranı yine gösterilir.
            liveRestarts += 1
            _notice.value = "Canlı yayın geride kaldı; yayına yeniden bağlanılıyor."
            prepare(url, currentHeaders, subtitle = currentSubtitle)
            return
        }
        _state.value = PlaybackErrorPolicy.map(error)
    }

    private fun rebuildFromCurrentPosition() {
        val url = currentUrl
        if (url == null) {
            // Henüz kaynak yokken ayar değişti: yalnızca bir sonraki prepare için sakla.
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            exoPlayer = buildPlayer()
            return
        }
        val position = exoPlayer.currentPosition
        val playWhenReady = exoPlayer.playWhenReady
        exoPlayer.removeListener(listener)
        exoPlayer.release()
        exoPlayer = buildPlayer()
        prepareCount += 1
        _state.value = PlaybackState.Buffering
        exoPlayer.setMediaSource(createMediaSource(url, currentHeaders, currentSubtitle), position)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = playWhenReady
    }

    private fun updateState() {
        val next = when {
            exoPlayer.playerError != null -> _state.value
            exoPlayer.playbackState == Player.STATE_BUFFERING -> PlaybackState.Buffering
            exoPlayer.playbackState == Player.STATE_READY -> {
                liveRestarts = 0
                PlaybackState.Playing
            }

            else -> PlaybackState.Idle
        }
        _state.value = next
        updateCanSeekBack()
    }

    private fun updateCanSeekBack() {
        if (!exoPlayer.isCurrentMediaItemSeekable || exoPlayer.currentTimeline.isEmpty) {
            _canSeekBack.value = false
            return
        }
        val window = Timeline.Window()
        exoPlayer.currentTimeline.getWindow(exoPlayer.currentMediaItemIndex, window)
        // Canlı yayında geri sarma, pencere en az 60 s ise anlamlı; VOD'da her zaman.
        _canSeekBack.value = !window.isDynamic || exoPlayer.currentPosition >= SEEK_BACK_WINDOW_MS
    }

    private fun refreshTracks(tracks: Tracks) {
        lastTracks = tracks
        _audioTracks.value = choices(tracks, C.TRACK_TYPE_AUDIO, "Ses")
        _subtitleTracks.value = choices(tracks, C.TRACK_TYPE_TEXT, "Altyazı")

        val video = tracks.groups.firstOrNull { group ->
            group.type == C.TRACK_TYPE_VIDEO && group.length > 0
        }?.getTrackFormat(0)
        if (video != null && video.frameRate > 0) {
            _videoFrameRate.value = video.frameRate
        }
    }

    private fun choices(tracks: Tracks, type: Int, fallback: String): List<TrackChoice> = buildList {
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != type) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val language = format.language
                add(
                    TrackChoice(
                        id = trackId(groupIndex, trackIndex),
                        label = format.label
                            ?: language?.uppercase(Locale.ROOT)
                            ?: "$fallback ${trackIndex + 1}",
                        language = language,
                    ),
                )
            }
        }
    }

    private fun selectTrack(type: Int, id: String) {
        val resolved = resolveTrack(type, id) ?: return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        builder.clearOverridesOfType(type)
        builder.setTrackTypeDisabled(type, false)
        builder.setOverrideForType(
            TrackSelectionOverride(resolved.group.mediaTrackGroup, listOf(resolved.trackIndex)),
        )
        exoPlayer.trackSelectionParameters = builder.build()
    }

    private fun resolveTrack(type: Int, id: String): ResolvedTrack? {
        val tracks = lastTracks ?: return null
        val (groupIndex, trackIndex) = id.split(':').mapNotNull(String::toIntOrNull).takeIf { it.size == 2 }
            ?: return null
        val group = tracks.groups.getOrNull(groupIndex) ?: return null
        if (group.type != type || trackIndex !in 0 until group.length) return null
        return ResolvedTrack(group, trackIndex)
    }

    private fun createMediaSource(
        url: String,
        headers: Map<String, String>,
        subtitle: SubtitleSpec?,
    ): MediaSource {
        val mediaItem = mediaItemFor(url, subtitle)
        val base = mediaSourceFor(
            url = url,
            hls = {
                HlsMediaSource.Factory(dataSourceFactory(headers))
                    .setLoadErrorHandlingPolicy(loadErrorPolicy())
                    .createMediaSource(mediaItem)
            },
            dash = {
                DashMediaSource.Factory(dataSourceFactory(headers))
                    .setLoadErrorHandlingPolicy(loadErrorPolicy())
                    .createMediaSource(mediaItem)
            },
            progressive = {
                ProgressiveMediaSource.Factory(dataSourceFactory(headers))
                    .setLoadErrorHandlingPolicy(loadErrorPolicy())
                    .createMediaSource(mediaItem)
            },
        )
        val spec = subtitle ?: return base
        // Kaynak fabrikaları doğrudan kurulduğunda MediaItem'daki altyazı
        // yapılandırmasını birleştirmez; yan dosyayı ayrı bir kaynak olarak ekle.
        val subtitleSource = SingleSampleMediaSource.Factory(DefaultDataSource.Factory(context))
            .setLoadErrorHandlingPolicy(loadErrorPolicy())
            .createMediaSource(
                MediaItem.SubtitleConfiguration.Builder(spec.uri)
                    .setMimeType(spec.mimeType)
                    .setLanguage(spec.language)
                    .build(),
                C.TIME_UNSET,
            )
        return MergingMediaSource(base, subtitleSource)
    }

    private fun loadErrorPolicy() = DefaultLoadErrorHandlingPolicy(RETRY_COUNT)

    /**
     * Oynatıcı da uygulamanın OkHttp istemcisini kullanır: Güvenli DNS
     * ([NovaDns]) kanal listesinde olduğu gibi yayında da geçerli olsun.
     * OkHttp http↔https yönlendirmelerini kendiliğinden izler.
     */
    private val httpClient: OkHttpClient by lazy {
        NovaHttp.client().newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .build()
    }

    internal fun dataSourceFactory(headers: Map<String, String>): DataSource.Factory {
        val http = OkHttpDataSource.Factory(httpClient)
        // Eski HttpURLConnection yolu cihazın "Dalvik/…" kimliğini gönderiyordu;
        // bazı paneller "okhttp/…" kimliğini reddeder. Kaynak kendi User-Agent'ını
        // verdiyse o geçerli.
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            System.getProperty("http.agent")?.takeIf { it.isNotBlank() }?.let(http::setUserAgent)
        }
        if (headers.isNotEmpty()) http.setDefaultRequestProperties(headers)
        // Kayıtlar ve indirilen dosyalar file:// ile açılır; HTTP fabrikası
        // yalnızca http(s) içindir, diğer şemaları DefaultDataSource çözer.
        return DefaultDataSource.Factory(context, http)
    }

    private fun buildPlayer(): ExoPlayer {
        // Ses passthrough'u Media3'te varsayılan: cihaz AC3/EAC3/DTS destekliyorsa
        // DefaultAudioSink doğrudan iletir; ayrı bir anahtar 1.5.1'de yok.
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(codecSelector())
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(MIN_BUFFER_MS, bufferMs, MIN_BUFFER_MS, MIN_BUFFER_MS)
            .setBackBuffer(SEEK_BACK_WINDOW_MS.toInt(), true)
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setTrackSelector(DefaultTrackSelector(context))
            .setLoadControl(loadControl)
            .build()
    }

    private fun isTelevision(): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)

    private data class ResolvedTrack(val group: Tracks.Group, val trackIndex: Int)

    companion object {
        const val DEFAULT_SEEK_BACK_WINDOW_MS = 60_000L
        const val SEEK_BACK_WINDOW_MS = DEFAULT_SEEK_BACK_WINDOW_MS
        const val DEFAULT_BUFFER_MS = 30_000
        const val MIN_BUFFER_MS = 1_000
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val RETRY_COUNT = 3

        /** Tek kanalda ardışık kaç canlı yayına dönme denemesi yapılır. */
        private const val MAX_LIVE_RESTARTS = 3

        private fun trackId(groupIndex: Int, trackIndex: Int) = "$groupIndex:$trackIndex"
    }

    /**
     * Donanım çözme kapalıysa yalnızca yazılım kodeklerini, tunneling açıksa
     * tunneling destekli kodekleri tercih eder; hiçbiri yoksa tüm listeye döner.
     */
    private fun codecSelector(): MediaCodecSelector = object : MediaCodecSelector {
        override fun getDecoderInfos(
            mimeType: String,
            requiresSecureDecoder: Boolean,
            requiresTunnelingDecoder: Boolean,
        ): List<MediaCodecInfo> {
            val all = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            var filtered = all
            if (!hardwareDecoding) filtered = filtered.filter { it.softwareOnly }
            if (tunneling) filtered = filtered.filter { it.tunneling }
            return filtered.ifEmpty { all }
        }
    }
}

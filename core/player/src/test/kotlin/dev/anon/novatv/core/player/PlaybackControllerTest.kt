@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.anon.novatv.core.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DataSpec
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackControllerTest {

    @Test
    fun hlsUrlsPickHlsFactory() {
        val picked = mediaSourceFor(
            url = "http://example.com/live/channel.m3u8",
            hls = { "hls:$it" },
            dash = { "dash:$it" },
            progressive = { "progressive:$it" },
        )
        assertEquals("hls:http://example.com/live/channel.m3u8", picked)
    }

    @Test
    fun dashAndProgressiveUrlsPickTheirFactories() {
        assertEquals(
            "dash",
            mediaSourceFor("http://example.com/vod.mpd", { "hls" }, { "dash" }, { "progressive" }),
        )
        assertEquals(
            "progressive",
            mediaSourceFor("http://example.com/vod.mkv", { "hls" }, { "dash" }, { "progressive" }),
        )
    }

    @Test
    fun queryStringDoesNotHideExtension() {
        assertEquals(SourceKind.HLS, sourceKindFor("http://example.com/list.m3u8?token=abc"))
        assertEquals(SourceKind.HLS, sourceKindFor("http://example.com/LIST.M3U8#frag"))
    }

    @Test
    fun manifestInsideQueryIsStillHls() {
        // Vekil (proxy) adresler gerçek akışı sorguda taşır: "?url=.../index.m3u8".
        // Yol uzantısız kaldığında akış ilerleyen kaynak sayılıp bozuk sayılıyordu.
        assertEquals(
            SourceKind.HLS,
            sourceKindFor(
                "https://vekil.example//?url=https://sunucu.example/sh/Kanal/index.m3u8",
            ),
        )
        assertEquals(
            SourceKind.DASH,
            sourceKindFor("https://vekil.example/proxy?src=https://sunucu.example/a/manifest.mpd"),
        )
        // Yol kararı her zaman sorgudan önce gelir: .ts akışı sorguya bakmaz.
        assertEquals(
            SourceKind.PROGRESSIVE,
            sourceKindFor("http://example.com/live/user/pass/999.ts?imza=.m3u8"),
        )
    }

    @Test
    fun http404MapsToRetryableFailure() {
        val error = PlaybackException(
            "HTTP 404",
            HttpDataSource.InvalidResponseCodeException(
                404,
                "Not Found",
                null,
                emptyMap(),
                DataSpec(Uri.parse("http://example.com/missing.m3u8")),
                ByteArray(0),
            ),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertTrue(failed.retryable)
        assertEquals("Yayın sunucuda bulunamadı (HTTP 404); kanal kaldırılmış olabilir.", failed.reason)
    }

    @Test
    fun httpReasonsTellTheUserWhatToDo() {
        assertTrue(PlaybackErrorPolicy.httpReason(401).contains("izleme sınırı"))
        assertTrue(PlaybackErrorPolicy.httpReason(403).contains("HTTP 403"))
        assertTrue(PlaybackErrorPolicy.httpReason(502).contains("yeniden deneyin"))
        assertEquals("Sunucu yayını reddetti (HTTP 418).", PlaybackErrorPolicy.httpReason(418))
    }

    @Test
    fun blockedHostAdvisesSecureDns() {
        val error = PlaybackException(
            "Unable to resolve host",
            HttpDataSource.HttpDataSourceException(
                java.io.IOException(java.net.UnknownHostException("ip02.xyz")),
                DataSpec(Uri.parse("http://ip02.xyz/live/1.ts")),
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            ),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        )

        assertTrue(PlaybackErrorPolicy.map(error).reason.contains("Güvenli DNS"))
    }

    @Test
    fun decoderInitFailureFallsBackToSoftwareDecodingAndPreparesAgain() {
        val controller = PlaybackController(
            org.robolectric.RuntimeEnvironment.getApplication(),
        )
        try {
            val codecError = PlaybackException(
                "decoder init failed",
                IllegalStateException("MediaCodec init failed"),
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            )

            assertTrue(controller.hardwareDecodingEnabled)
            controller.prepare("http://127.0.0.1:9/live.m3u8")
            val before = controller.prepareCount

            controller.handleErrorForTest(codecError)

            assertFalse("kodek hatasında yazılım çözmeye düşülmeli", controller.hardwareDecodingEnabled)
            assertTrue("yeniden hazırlanmalı", controller.prepareCount > before)
            assertEquals(
                "Donanım çözme başarısız; yazılım çözmeye geçildi.",
                controller.notice.value,
            )
        } finally {
            controller.release()
        }
    }

    /**
     * Canlı pencere geride kaldığında kullanıcıya Media3'ün İngilizce
     * "Source error" metni değil, ne olduğu söylenir ve yeniden denenebilir
     * sayılır.
     */
    @Test
    fun behindLiveWindowIsTranslatedAndRetryable() {
        val error = PlaybackException(
            "Source error",
            RuntimeException("BehindLiveWindowException"),
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
        )
        val failed = PlaybackErrorPolicy.map(error)

        assertEquals("Canlı yayın penceresinin gerisinde kaldı.", failed.reason)
        assertTrue(failed.retryable)
        assertTrue(PlaybackErrorPolicy.restartsLiveWindow(error))
    }

    /**
     * Emülatörde 1080p bir canlı kanal yavaş çözülünce bu hata görüldü:
     * oynatıcı kendi başına canlı kenara dönemez, liste baştan okunmalı.
     */
    @Test
    fun behindLiveWindowReconnectsInsteadOfShowingError() {
        val controller = PlaybackController(
            org.robolectric.RuntimeEnvironment.getApplication(),
        )
        try {
            val error = PlaybackException(
                "Source error",
                RuntimeException("BehindLiveWindowException"),
                PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
            )
            controller.prepare("http://127.0.0.1:9/live.m3u8")
            val before = controller.prepareCount

            controller.handleErrorForTest(error)

            assertTrue("canlı kenara dönmek için yeniden hazırlanmalı", controller.prepareCount > before)
            assertEquals(
                "Canlı yayın geride kaldı; yayına yeniden bağlanılıyor.",
                controller.notice.value,
            )
            assertTrue(
                "hata ekranı değil, tampon gösterilmeli",
                controller.state.value !is PlaybackState.Failed,
            )
        } finally {
            controller.release()
        }
    }

    @Test
    fun externalSubtitleIsAttachedToMediaItem() {
        val spec = SubtitleSpec(
            uri = Uri.parse("content://docs/42"),
            mimeType = "application/x-subrip",
            language = "tr",
        )

        val item = mediaItemFor("http://example.com/live/index.m3u8", spec)

        val configured = item.localConfiguration!!.subtitleConfigurations
        assertEquals(1, configured.size)
        val subtitle = configured.single()
        assertEquals(Uri.parse("content://docs/42"), subtitle.uri)
        assertEquals("application/x-subrip", subtitle.mimeType)
        assertEquals("tr", subtitle.language)
    }

    @Test
    fun mediaItemWithoutSubtitleHasNoTrackConfigurations() {
        val item = mediaItemFor("http://example.com/live/index.m3u8", null)

        assertTrue(item.localConfiguration!!.subtitleConfigurations.isEmpty())
    }

    @Test
    fun stuckLivePlaylistExplainsTheCut() {
        // Cihazda görüldü: kanal 24 sn oynadı, sonra kaynak parça göndermeyi
        // bıraktı. Media3 bunu ERROR_CODE_IO_UNSPECIFIED + HlsPlaylistTracker
        // .PlaylistStuckException olarak veriyor; ekranda ham "Source error"
        // yazıyordu. Kurucusu android.net.Uri istediği için gerçek sınıf birim
        // testte kurulamaz; ada göre eşleşilir (aynı adta stub burada).
        val error = PlaybackException(
            "Source error",
            PlaylistStuckException(),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertTrue(failed.retryable)
        assertEquals(
            "Canlı yayın akışı kesildi; kaynak yeni parça göndermiyor.",
            failed.reason,
        )
    }

    @Test
    fun plainIoErrorSaysStreamCouldNotBeRead() {
        val error = PlaybackException(
            "Source error",
            IOException("bağlantı koptu"),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertTrue(failed.retryable)
        assertEquals("Yayın akışı alınamadı (bağlantı hatası).", failed.reason)
    }

    /** Media3'ün sınıf adının birim testteki karşılığı. */
    private class PlaylistStuckException : IOException()

    @Test
    fun malformedManifestIsNotRetryable() {
        val error = PlaybackException(
            "bozuk manifest",
            IllegalStateException("unexpected tag"),
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertFalse(failed.retryable)
    }

    @Test
    fun unrecognizedContainerGetsFriendlyMessage() {
        val error = PlaybackException(
            "None of the available extractors could read the stream",
            IllegalStateException("UnrecognizedInputFormatException"),
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertFalse(failed.retryable)
        assertEquals("Yayın biçimi tanınmadı (desteklenmeyen kapsayıcı).", failed.reason)
    }

    @Test
    fun timeoutGetsFriendlyMessageAndStaysRetryable() {
        val error = PlaybackException(
            "connect timed out",
            java.net.SocketTimeoutException("timeout"),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )

        val failed = PlaybackErrorPolicy.map(error)

        assertTrue(failed.retryable)
        assertEquals("Sunucuya ulaşılamadı (zaman aşımı).", failed.reason)
    }

    @Test
    fun localFilePlaysThroughDefaultDataSource() {
        // Kayıtlar file:// ile açılır; yalnızca HTTP fabrikası verilirse
        // Media3 FileURLConnection'ı HttpURLConnection'a çevirmeye çalışıp
        // ClassCastException verir.
        val file = java.io.File.createTempFile("novatv-rec", ".ts")
        file.writeBytes(byteArrayOf(1, 2, 3))
        val controller = PlaybackController(org.robolectric.RuntimeEnvironment.getApplication())
        val source = controller.dataSourceFactory(emptyMap()).createDataSource()
        try {
            source.open(DataSpec(android.net.Uri.fromFile(file)))
            val buffer = ByteArray(3)
            assertEquals(3, source.read(buffer, 0, 3))
            org.junit.Assert.assertArrayEquals(byteArrayOf(1, 2, 3), buffer)
        } finally {
            source.close()
            controller.release()
            file.delete()
        }
    }

    @Test
    fun noticeRoundingTrip() {
        val controller = PlaybackController(org.robolectric.RuntimeEnvironment.getApplication())
        try {
            assertEquals(null, controller.notice.value)
            controller.showNotice("altyazı dosyası seçilemedi")
            assertEquals("altyazı dosyası seçilemedi", controller.notice.value)
            controller.clearNotice()
            assertEquals(null, controller.notice.value)
        } finally {
            controller.release()
        }
    }

    @Test
    fun aspectAndBufferDefaultsAreStable() {
        val controller = PlaybackController(org.robolectric.RuntimeEnvironment.getApplication())
        try {
            assertEquals(VideoAspect.FIT, controller.aspect.value)
            controller.setAspect(VideoAspect.ZOOM)
            assertEquals(VideoAspect.ZOOM, controller.aspect.value)
            assertEquals(PlaybackState.Idle, controller.state.value)
            assertFalse(controller.canSeekBack.value)
        } finally {
            controller.release()
        }
    }
}

package dev.anon.novatv.feature.playlists

import dev.anon.novatv.core.network.SourceAuthException
import dev.anon.novatv.core.network.SourceNetworkException
import dev.anon.novatv.core.network.SourceProtocolException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * "Test et" hatasının kullanıcıya ulaşan metni. Bağlantı denemesi bir kelimeye
 * iniyordu ("Bağlantı kurulamadı"); kendi sunucusunu kuran kişi böyle bir
 * satırla hiçbir şey yapamaz.
 */
class PlaylistTestFailureLabelTest {

    @Test
    fun `auth failure explains what to check`() {
        assertEquals(
            "Kimlik reddedildi — kullanıcı adı veya şifre hatalı",
            testFailureLabel(SourceAuthException("Kimlik reddedildi (HTTP 401)")),
        )
    }

    @Test
    fun `protocol failure keeps its own sentence`() {
        assertEquals(
            "Adres bir M3U listesi döndürmedi",
            testFailureLabel(SourceProtocolException("Adres bir M3U listesi döndürmedi")),
        )
    }

    @Test
    fun `network failures are named in turkish`() {
        assertEquals(
            "Sunucu bulunamadı — adresi denetleyin",
            testFailureLabel(UnknownHostException("panel.example")),
        )
        assertEquals(
            "Sunucuya bağlanılamadı — adres ve portu denetleyin",
            testFailureLabel(ConnectException("failed to connect")),
        )
        assertEquals(
            "Sunucu yanıt vermedi (zaman aşımı)",
            testFailureLabel(SocketTimeoutException("timeout")),
        )
        assertEquals(
            "Güvenli bağlantı kurulamadı — sertifika hatası",
            testFailureLabel(SSLException("handshake failed")),
        )
    }

    /** Mesajı olmayan hata sınıflarda bile satır boş kalmaz: sınıf adı yazılır. */
    @Test
    fun `messageless failure still says something`() {
        val label = testFailureLabel(java.io.EOFException())
        assertEquals("EOFException", label)
        assertTrue(label.isNotBlank())
    }

    /** Boş mesaj, sınıf adının önüne geçmez. */
    @Test
    fun `blank message falls back to class name`() {
        assertEquals("IllegalStateException", testFailureLabel(IllegalStateException("   ")))
    }

    @Test
    fun `network exception message is kept`() {
        assertEquals(
            "Akış açılamadı (HTTP 503)",
            testFailureLabel(SourceNetworkException("Akış açılamadı (HTTP 503)")),
        )
    }
}

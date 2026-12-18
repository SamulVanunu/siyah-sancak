package dev.anon.novatv.core.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** Ad çözümleme yolu. */
enum class DnsMode(val label: String) {
    /** Operatörün / cihazın DNS'i. */
    SYSTEM("Kapalı"),

    /** Cloudflare 1.1.1.1 üzerinden DNS-over-HTTPS. */
    CLOUDFLARE("Cloudflare"),

    /** Google 8.8.8.8 üzerinden DNS-over-HTTPS. */
    GOOGLE("Google"),
    ;

    companion object {
        fun from(name: String?): DnsMode = entries.firstOrNull { it.name == name } ?: DEFAULT

        /**
         * Varsayılan açık: Türkiye'deki erişim engellerinin çoğu DNS üzerinden
         * yapılır ve bu kaynakların bir kısmı operatör DNS'inde çözülmez.
         */
        val DEFAULT = CLOUDFLARE
    }
}

/**
 * Uygulamanın tüm HTTP istemcilerinin kullandığı ad çözücü ([NovaHttp.client],
 * oynatıcı). [mode] çalışırken değişebilir; bir sonraki bağlantıdan geçerlidir.
 *
 * Güvenli DNS isteği başarısız olursa (DoH sunucusu da engelliyse, ağ
 * kesikse) sistem DNS'ine düşülür: ayar hiçbir zaman çalışan bir bağlantıyı
 * bozmaz. IP adresleri hiç sorulmaz.
 */
object NovaDns : Dns {

    @Volatile
    var mode: DnsMode = DnsMode.DEFAULT

    private val bootstrap: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val cloudflare: Dns by lazy {
        doh("https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1")
    }

    private val google: Dns by lazy {
        doh("https://dns.google/dns-query", "8.8.8.8", "8.8.4.4")
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val resolver = when (mode) {
            DnsMode.SYSTEM -> return Dns.SYSTEM.lookup(hostname)
            DnsMode.CLOUDFLARE -> cloudflare
            DnsMode.GOOGLE -> google
        }
        if (isIpLiteral(hostname) || hostname.equals("localhost", ignoreCase = true)) {
            return Dns.SYSTEM.lookup(hostname)
        }
        return try {
            resolver.lookup(hostname)
        } catch (e: UnknownHostException) {
            Dns.SYSTEM.lookup(hostname)
        }
    }

    internal fun isIpLiteral(host: String): Boolean =
        IPV4.matches(host) || (host.contains(':') && IPV6_CHARS.matches(host.trim('[', ']')))

    private fun doh(url: String, vararg bootstrapIps: String): Dns =
        DnsOverHttps.Builder()
            .client(bootstrap)
            .url(url.toHttpUrl())
            .bootstrapDnsHosts(bootstrapIps.map { InetAddress.getByName(it) })
            .includeIPv6(true)
            .build()

    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val IPV6_CHARS = Regex("""^[0-9A-Fa-f:.]+$""")
}

package dev.anon.novatv.core.sync

/**
 * Senkron hatasını kullanıcıya gösterilebilir metne çevirir.
 *
 * Adresler, kimlik bilgileri ve MAC gibi değerler mesajdan çıkarılır; kaynak
 * kartında yalnızca neden görünür. Boş sonuç `null` döner.
 */
fun sanitizeSyncMessage(raw: String?): String? {
    val text = raw?.takeIf { it.isNotBlank() } ?: return null
    val cleaned = text
        .replace(USER_INFO, "://")
        .replace(URL, "[adres]")
        .replace(SECRET_PARAM, "$1=***")
        .trim()
        .take(MAX_LENGTH)
    return cleaned.ifBlank { null }
}

private const val MAX_LENGTH = 160

private val USER_INFO = Regex("""://[^/@\s]+@""")
private val URL = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
private val SECRET_PARAM = Regex("""(?i)\b(username|password|pass|token|mac)=([^&\s]+)""")

/**
 * Senkron hatasını kullanıcının ne yapacağını bildiği bir cümleye çevirir.
 * Ağ katmanının İngilizce metinleri ("Unable to resolve host …") yerine;
 * tanınmayan hatada ham mesaj kalır ([sanitizeSyncMessage] yine arındırır).
 */
fun friendlySyncError(error: Throwable): String {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < 8) {
        when (current) {
            is java.net.UnknownHostException ->
                return "Sunucu adresi çözülemedi; adres engelli olabilir. " +
                    "Ayarlar'dan Güvenli DNS'i açın ya da VPN kullanın."
            is java.net.SocketTimeoutException -> return "Sunucu yanıt vermedi (zaman aşımı)."
            is java.net.ConnectException -> return "Sunucuya bağlanılamadı; adres ve portu denetleyin."
            is javax.net.ssl.SSLException -> return "Güvenli bağlantı kurulamadı (sertifika hatası)."
        }
        current = current.cause
        depth++
    }
    return error.message?.takeIf { it.isNotBlank() } ?: error::class.simpleName ?: "Bilinmeyen hata"
}

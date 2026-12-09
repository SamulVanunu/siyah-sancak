package dev.anon.novatv.core.epg

import java.io.BufferedInputStream
import java.io.InputStream
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.io.IOException
import java.io.StringReader
import java.util.zip.GZIPInputStream
import org.xml.sax.EntityResolver
import org.xml.sax.SAXException
import org.xml.sax.InputSource
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** XMLTV `<channel>` kaydı. */
data class XmltvChannel(
    val id: String,
    val displayName: String,
    val iconUrl: String? = null,
)

/** XMLTV `<programme>` kaydı. `endAt` yoksa akış sırasında süre tamamlanır. */
data class XmltvProgram(
    val channelId: String,
    val startAt: Long,
    val endAt: Long?,
    val title: String,
    val subTitle: String? = null,
    val description: String? = null,
    val category: String? = null,
    val rating: String? = null,
    val episodeNum: String? = null,
    val isNew: Boolean = false,
    val iconUrl: String? = null,
)

/**
 * XMLTV akış ayrıştırıcısı.
 *
 * Büyük (`100 MB+`) rehber dosyaları belleğe alınmaz; SAX olayları doğrudan
 * geri çağrılara akar. Gzip içerik sihirli baytlardan otomatik tanınır.
 *
 * Saat biçimleri: `YYYYMMDDhhmmss +HHMM`, `YYYYMMDDhhmmss` (bölge saati),
 * ISO-8601 ve `yyyy-MM-dd HH:mm:ss`.
 */
/** Ayrıştırma sonucu; `error` dolu olsa da önceki kayıtlar çağırana verilmiştir. */
data class XmltvParseResult(
    val channels: Int,
    val programs: Int,
    /** Belge bir noktada bozuldu: kırpılmış indirme ya da XML olmayan yanıt. */
    val malformed: Boolean,
    val error: String? = null,
) {
    val empty: Boolean get() = channels == 0 && programs == 0
}

class XmltvParser(private val zone: ZoneId = ZoneId.systemDefault()) {

    /**
     * Rehber belgesini akıtır.
     *
     * Gerçek dünya dosyaları `<!DOCTYPE tv SYSTEM "xmltv.dtd">` ile başlar.
     * Bu satır çözümlenmeye kalkılırsa ayrıştırıcı `xmltv.dtd` dosyasını ağdan
     * ya da diskten ister ve `FileNotFoundException` ile bütün rehber düşer.
     * DTD'yi sunucuya/cihaza hiç sormayız: boş kaynak döneriz. Aynı şekilde
     * yarıda kesilmiş indirme (`SAXParseException`) ve XML yerine gelen HTML
     * hata sayfası da istisna olarak yukarı taşınmaz; o ana kadar okunan
     * kanallar/programlar korunur, sonuç `malformed` işaretiyle döner.
     */
    fun parse(
        input: InputStream,
        onChannel: (XmltvChannel) -> Unit = {},
        onProgram: (XmltvProgram) -> Unit,
    ): XmltvParseResult {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            setFeatureQuietly(EXTERNAL_DTD_FEATURE, false)
            setFeatureQuietly(EXTERNAL_ENTITIES_FEATURE, false)
        }
        val handler = Handler(zone, onChannel, onProgram)
        val parser = factory.newSAXParser()
        // DTD isteğini kısa devre yap: boş içerik, hata yok, ağ yok.
        parser.xmlReader.entityResolver = EntityResolver { _, _ ->
            InputSource(StringReader(""))
        }
        return try {
            parser.parse(input.gunzipIfNeeded(), handler)
            XmltvParseResult(handler.channels, handler.programs, malformed = false)
        } catch (e: SAXException) {
            XmltvParseResult(handler.channels, handler.programs, malformed = true, error = e.message)
        } catch (e: IOException) {
            XmltvParseResult(handler.channels, handler.programs, malformed = true, error = e.message)
        }
    }

    private fun SAXParserFactory.setFeatureQuietly(feature: String, value: Boolean) {
        runCatching { setFeature(feature, value) }
    }

    private companion object {
        const val EXTERNAL_DTD_FEATURE = "http://apache.org/xml/features/nonvalidating/load-external-dtd"
        const val EXTERNAL_ENTITIES_FEATURE = "http://xml.org/sax/features/external-general-entities"
    }
}

/** Gzip sihirli baytlarını (`1f 8b`) görürse açar. */
internal fun InputStream.gunzipIfNeeded(): InputStream {
    val buffered = if (this is BufferedInputStream) this else BufferedInputStream(this)
    buffered.mark(2)
    val first = buffered.read()
    val second = buffered.read()
    buffered.reset()
    return if (first == 0x1f && second == 0x8b) GZIPInputStream(buffered) else buffered
}

/** XMLTV zamanını epoch milisaniyeye çevirir; geçersizse `null`. */
fun parseXmltvTime(raw: String?, zone: ZoneId = ZoneId.systemDefault()): Long? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null

    val compact = COMPACT_TIME.matchEntire(value)
    if (compact != null) {
        val g = compact.groupValues
        return runCatching {
            val local = LocalDateTime.of(
                g[1].toInt(),
                g[2].toInt(),
                g[3].toInt(),
                g[4].toInt(),
                g[5].toInt(),
                g[6].toInt(),
            )
            val sign = g[7]
            if (sign.isNotEmpty()) {
                val offsetSeconds = g[8].toInt() * 3600 + g[9].toInt() * 60
                val total = if (sign == "-") -offsetSeconds else offsetSeconds
                local.toInstant(ZoneOffset.ofTotalSeconds(total)).toEpochMilli()
            } else {
                local.atZone(zone).toInstant().toEpochMilli()
            }
        }.getOrNull()
    }

    runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        .getOrNull()
        ?.let { return it }

    return runCatching {
        LocalDateTime.parse(value, SPACED_TIME).atZone(zone).toInstant().toEpochMilli()
    }.getOrNull()
}

/**
 * `xmltv_ns` bölüm numarasını okunur biçime çevirir: `1.2/5.` → `S2 B3`.
 * Diğer sistemlerde (ör. `onscreen`) değer olduğu gibi kullanılır.
 */
fun normalizeEpisodeNum(system: String?, raw: String?): String? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (!system.equals("xmltv_ns", ignoreCase = true)) return value

    val fields = value.split('.')
    fun part(index: Int): Int? =
        fields.getOrNull(index)
            ?.substringBefore('/')
            ?.trim()
            ?.toIntOrNull()

    val season = part(0)?.plus(1)
    val episode = part(1)?.plus(1)
    val partNumber = part(2)?.plus(1)
    return when {
        season != null && episode != null && partNumber != null -> "S$season B$episode/$partNumber"
        season != null && episode != null -> "S$season B$episode"
        episode != null -> "B$episode"
        season != null -> "S$season"
        else -> null
    }
}

private class Handler(
    private val zone: ZoneId,
    private val onChannel: (XmltvChannel) -> Unit,
    private val onProgram: (XmltvProgram) -> Unit,
) : DefaultHandler() {

    private var channelId: String? = null
    private var channelName: String? = null
    private var channelNameLang: String? = null
    private var channelIcon: String? = null

    private var program: ProgramState? = null
    private var capture: StringBuilder? = null
    private var captureTarget: CaptureTarget? = null
    private var captureLang: String? = null
    private var ratingSystem: String? = null

    /** Çağıranın kaç kayıt aldığı; bozuk belgede kısmi sayı raporlanır. */
    var channels = 0
        private set
    var programs = 0
        private set

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
        when (qName) {
            "channel" -> {
                channelId = attributes.value("id")
                channelName = null
                channelNameLang = null
                channelIcon = null
            }

            "display-name" ->
                if (channelId != null) startCapture(CaptureTarget.CHANNEL_NAME, attributes.value("lang"))

            "icon" -> {
                val src = attributes.value("src")?.takeIf { it.isNotBlank() }
                if (channelId != null) channelIcon = src
                program?.let { if (it.iconUrl == null) it.iconUrl = src }
            }

            "programme" -> {
                program = ProgramState(
                    channelId = attributes.value("channel").orEmpty(),
                    start = parseXmltvTime(attributes.value("start"), zone),
                    stop = parseXmltvTime(attributes.value("stop"), zone),
                )
            }

            // Çok dilli etiketler: dil özniteliği yakalama anında okunur.
            "title" ->
                if (program != null) startCapture(CaptureTarget.TITLE, attributes.value("lang"))
            "sub-title" ->
                if (program != null) startCapture(CaptureTarget.SUB_TITLE, attributes.value("lang"))
            "desc" ->
                if (program != null) startCapture(CaptureTarget.DESC, attributes.value("lang"))
            "category" ->
                if (program != null) startCapture(CaptureTarget.CATEGORY, attributes.value("lang"))
            "rating" -> if (program != null) ratingSystem = attributes.value("system")
            "value" -> if (program != null && ratingSystem != null) startCapture(CaptureTarget.RATING)
            "episode-num" -> if (program != null) {
                program?.episodeSystem = attributes.value("system")
                startCapture(CaptureTarget.EPISODE)
            }

            "new" -> program?.let { it.isNew = true }
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        capture?.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        when (qName) {
            "display-name" -> {
                if (captureTarget == CaptureTarget.CHANNEL_NAME) {
                    val lang = captureLang
                    val text = captureText()
                    if (takesPrecedence(text, lang, channelName, channelNameLang)) {
                        channelName = text
                        channelNameLang = lang
                    }
                }
            }

            "title" -> if (captureTarget == CaptureTarget.TITLE) {
                val lang = captureLang
                val text = captureText()
                program?.let {
                    if (takesPrecedence(text, lang, it.title, it.titleLang)) {
                        it.title = text.orEmpty()
                        it.titleLang = lang
                    }
                }
            }
            "sub-title" -> if (captureTarget == CaptureTarget.SUB_TITLE) {
                val lang = captureLang
                val text = captureText()
                program?.let {
                    if (takesPrecedence(text, lang, it.subTitle, it.subTitleLang)) {
                        it.subTitle = text
                        it.subTitleLang = lang
                    }
                }
            }
            "desc" -> if (captureTarget == CaptureTarget.DESC) {
                val lang = captureLang
                val text = captureText()
                program?.let {
                    if (takesPrecedence(text, lang, it.description, it.descLang)) {
                        it.description = text
                        it.descLang = lang
                    }
                }
            }
            "category" -> if (captureTarget == CaptureTarget.CATEGORY) {
                val lang = captureLang
                val text = captureText()
                program?.let {
                    if (takesPrecedence(text, lang, it.category, it.categoryLang)) {
                        it.category = text
                        it.categoryLang = lang
                    }
                }
            }
            "value" -> if (captureTarget == CaptureTarget.RATING) {
                program?.rating = captureText()
                ratingSystem = null
            }

            "episode-num" -> if (captureTarget == CaptureTarget.EPISODE) {
                program?.episodeNum = normalizeEpisodeNum(program?.episodeSystem, captureText())
            }

            "channel" -> {
                val id = channelId
                channelNameLang = null
                if (!id.isNullOrBlank()) {
                    channels++
                    onChannel(
                        XmltvChannel(
                            id = id,
                            displayName = channelName?.takeIf { it.isNotBlank() } ?: id,
                            iconUrl = channelIcon,
                        ),
                    )
                }
                channelId = null
                channelName = null
                channelIcon = null
            }

            "programme" -> {
                program?.let { state ->
                    val start = state.start
                    val title = state.title.trim()
                    if (start != null && state.channelId.isNotBlank() && title.isNotEmpty()) {
                        programs++
                        onProgram(
                            XmltvProgram(
                                channelId = state.channelId,
                                startAt = start,
                                endAt = state.stop,
                                title = title,
                                subTitle = state.subTitle?.trim()?.takeIf { it.isNotEmpty() },
                                description = state.description?.trim()?.takeIf { it.isNotEmpty() },
                                category = state.category?.trim()?.takeIf { it.isNotEmpty() },
                                rating = state.rating?.trim()?.takeIf { it.isNotEmpty() },
                                episodeNum = state.episodeNum,
                                isNew = state.isNew,
                                iconUrl = state.iconUrl,
                            ),
                        )
                    }
                }
                program = null
            }
        }
    }

    private fun startCapture(target: CaptureTarget, lang: String? = null) {
        capture = StringBuilder()
        captureTarget = target
        captureLang = lang?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    }

    private fun captureText(): String? {
        val text = capture?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        capture = null
        captureTarget = null
        captureLang = null
        return text
    }

    /**
     * Çok dilli etiketlerde sıra: etiketsiz ya da Türkçe etiket, diğer dillerden
     * önce gelir. Gerçek beslemeler `<title lang="tr">` ve `<title lang="en">`
     * ikisini birden yazar; sonuncusu kazanırsa rehber İngilizce görünür.
     */
    private fun langRank(lang: String?): Int =
        if (lang == null || lang == "tr" || lang.startsWith("tr-")) 0 else 1

    /**
     * Yeni metin mevcut olandan daha yeğ dildeyse (ya da slot boşsa) yazılır.
     * `title` boş metinle başlar; bu yüzden "boş slot" null değil, boşluksuz
     * metinsizliktir — yalnız `null` demek başlığın hiç yazılmamasına yol açar.
     */
    private fun takesPrecedence(text: String?, lang: String?, current: String?, currentLang: String?): Boolean =
        text != null && (current.isNullOrEmpty() || langRank(lang) < langRank(currentLang))

    private fun Attributes.value(name: String): String? =
        getValue(name)?.takeIf { it.isNotBlank() }

    private class ProgramState(
        val channelId: String,
        val start: Long?,
        val stop: Long?,
    ) {
        var title: String = ""
        var titleLang: String? = null
        var subTitle: String? = null
        var subTitleLang: String? = null
        var description: String? = null
        var descLang: String? = null
        var category: String? = null
        var categoryLang: String? = null
        var rating: String? = null
        var episodeNum: String? = null
        var episodeSystem: String? = null
        var isNew: Boolean = false
        var iconUrl: String? = null
    }
}

private enum class CaptureTarget { CHANNEL_NAME, TITLE, SUB_TITLE, DESC, CATEGORY, RATING, EPISODE }

private val COMPACT_TIME = Regex("""^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\s*([+-])(\d{2})(\d{2}))?$""")
private val SPACED_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

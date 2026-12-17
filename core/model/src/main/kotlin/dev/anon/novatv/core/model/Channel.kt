package dev.anon.novatv.core.model

enum class ItemType { CHANNEL, MOVIE, SERIES, EPISODE }

data class Channel(
    val id: Long = 0,
    val playlistId: Long,
    val remoteId: String,
    val number: Int? = null,
    val name: String,
    val groupName: String,
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val hasArchive: Boolean = false,
    val archiveDays: Int = 0,
    val format: StreamFormat = StreamFormat.AUTO,
    /** +18 içeriği: panelin `is_adult` alanı ya da grup adından anlaşılır. */
    val isAdult: Boolean = false,
    /** Listede kanal başına tanımlı akış başlıkları (#EXTVLCOPT). */
    val streamUserAgent: String? = null,
    val streamReferer: String? = null,
    /**
     * M3U arşiv kipi (`catchup="default|append|shift|flussonic|xc"`). Liste
     * başlığındaki değer kanala miras kalır. Diğer kaynaklarda `null`.
     */
    val catchupType: String? = null,
    /** M3U `catchup-source` şablonu (`{utc}`, `{duration}`, `${start}` …). */
    val catchupSource: String? = null,
    /**
     * Kaynağın kanal için verdiği ham oynatma komutu. Stalker'da `cmd`
     * (`ffmpeg http://…`); oynatma adresi bundan `create_link` ile alınır.
     */
    val sourceCmd: String? = null,
)

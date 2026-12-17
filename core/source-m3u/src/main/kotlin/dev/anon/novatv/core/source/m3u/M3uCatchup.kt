package dev.anon.novatv.core.source.m3u

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * M3U arşiv (catch-up) adresi üretici.
 *
 * Listeler arşivi `#EXTINF` (ya da `#EXTM3U`) satırındaki `catchup`,
 * `catchup-source` ve `catchup-days` öznitelikleriyle bildirir. Kipler
 * Kodi pvr.iptvsimple ve TiviMate'in yorumuyla aynıdır:
 *
 * | Kip | Adres |
 * |---|---|
 * | `default` | `catchup-source` şablonunun kendisi (göreliyse akışa eklenir) |
 * | `append` | akış adresi + şablon |
 * | `shift` / `timeshift` | akış adresi + `utc={start}&lutc={now}` |
 * | `flussonic` / `flussonic-hls` / `flussonic-ts` / `fs` | adresten türetilir |
 * | `xc` | Xtream biçimli akıştan `/timeshift/…` türetilir |
 *
 * Şablon yer tutucuları: `{utc}` `{start}` `${start}` `{timestamp}`
 * (başlangıç), `{utcend}` `{end}` `${end}`, `{lutc}` `{now}` `${now}`,
 * `{duration}` `${duration}` (saniye; `{duration:60}` gibi bölenle dakika),
 * `{offset}` `${offset}` (şimdiden geri saniye; `{offset:60}` bölenli),
 * `{Y}{m}{d}{H}{M}{S}` (UTC başlangıç parçaları) ve `{(b)yyyy-MM-dd}` /
 * `${(b)yyyy…}` / `{(e)…}` biçimli başlangıç/bitiş. Tanınmayan kip ya da
 * eksik şablon `null` verir; arşiv sessizce açılamaz yerine düğme işlemez.
 */
object M3uCatchup {

    fun build(
        streamUrl: String,
        type: String?,
        source: String?,
        start: Instant,
        minutes: Int,
        now: Instant = Instant.now(),
    ): String? {
        val mode = type?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val template = source?.trim()?.takeIf { it.isNotEmpty() }
        val window = Window(start = start, durationSeconds = minutes.coerceAtLeast(1) * 60L, now = now)

        return when (mode) {
            "default", "" -> when {
                template == null -> if (mode.isEmpty()) shift(streamUrl, window) else null
                isAbsolute(template) -> expand(template, window)
                else -> streamUrl + expand(template, window)
            }

            "append" -> template?.let { streamUrl + expand(it, window) }

            "shift", "timeshift" ->
                if (template != null) streamUrl + expand(template, window) else shift(streamUrl, window)

            "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> flussonic(streamUrl, window)

            "xc" -> xtream(streamUrl, window)

            else -> null
        }
    }

    private class Window(val start: Instant, val durationSeconds: Long, val now: Instant) {
        val end: Instant get() = start.plusSeconds(durationSeconds)
        val offsetSeconds: Long get() = (now.epochSecond - start.epochSecond).coerceAtLeast(0)
    }

    private fun isAbsolute(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("rtmp://", ignoreCase = true) ||
            url.startsWith("rtsp://", ignoreCase = true)

    private fun shift(streamUrl: String, w: Window): String {
        val separator = if (streamUrl.contains('?')) '&' else '?'
        return "$streamUrl${separator}utc=${w.start.epochSecond}&lutc=${w.now.epochSecond}"
    }

    /**
     * Flussonic: `…/kanal/index.m3u8?t=x` → `…/kanal/index-{start}-{duration}.m3u8?t=x`;
     * MPEG-TS (`…/kanal/mpegts` ya da `…/kanal/video.ts`) → `…/kanal/timeshift_abs-{start}.ts`.
     */
    private fun flussonic(streamUrl: String, w: Window): String? {
        val query = streamUrl.substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
        val path = streamUrl.substringBefore('?')
        val dir = path.substringBeforeLast('/', "")
        val file = path.substringAfterLast('/')
        if (dir.isEmpty() || !isAbsolute(dir + "/")) return null
        val start = w.start.epochSecond
        return when {
            file.endsWith(".m3u8", ignoreCase = true) -> {
                val name = file.dropLast(".m3u8".length)
                "$dir/$name-$start-${w.durationSeconds}.m3u8$query"
            }
            file.equals("mpegts", ignoreCase = true) || file.endsWith(".ts", ignoreCase = true) ->
                "$dir/timeshift_abs-$start.ts$query"
            else -> null
        }
    }

    /** `http://h:p/(live/)?kullanıcı/şifre/123.ts` → `http://h:p/timeshift/kullanıcı/şifre/dk/Y-m-d:H-M/123.ts`. */
    private fun xtream(streamUrl: String, w: Window): String? {
        val match = XC_PATTERN.matchEntire(streamUrl.substringBefore('?')) ?: return null
        val (host, user, pass, id) = match.destructured
        val start = XC_FORMAT.format(w.start.atOffset(ZoneOffset.UTC))
        return "$host/timeshift/$user/$pass/${w.durationSeconds / 60}/$start/$id.ts"
    }

    private fun expand(template: String, w: Window): String {
        var out = FORMATTED.replace(template) { m ->
            val instant = if (m.groupValues[1] == "e") w.end else w.start
            runCatching {
                DateTimeFormatter.ofPattern(m.groupValues[2], Locale.ROOT).format(instant.atOffset(ZoneOffset.UTC))
            }.getOrDefault(m.value)
        }
        out = DIVIDED.replace(out) { m ->
            val divisor = m.groupValues[2].toLongOrNull()?.takeIf { it > 0 } ?: 1
            val base = if (m.groupValues[1] == "duration") w.durationSeconds else w.offsetSeconds
            (base / divisor).toString()
        }
        val utc = w.start.atOffset(ZoneOffset.UTC)
        val values = mapOf(
            "utc" to w.start.epochSecond.toString(),
            "start" to w.start.epochSecond.toString(),
            "timestamp" to w.start.epochSecond.toString(),
            "utcend" to w.end.epochSecond.toString(),
            "end" to w.end.epochSecond.toString(),
            "lutc" to w.now.epochSecond.toString(),
            "now" to w.now.epochSecond.toString(),
            "duration" to w.durationSeconds.toString(),
            "offset" to w.offsetSeconds.toString(),
            "Y" to String.format(Locale.ROOT, "%04d", utc.year),
            "m" to String.format(Locale.ROOT, "%02d", utc.monthValue),
            "d" to String.format(Locale.ROOT, "%02d", utc.dayOfMonth),
            "H" to String.format(Locale.ROOT, "%02d", utc.hour),
            "M" to String.format(Locale.ROOT, "%02d", utc.minute),
            "S" to String.format(Locale.ROOT, "%02d", utc.second),
        )
        return PLAIN.replace(out) { m -> values[m.groupValues[1]] ?: m.value }
    }

    private val XC_PATTERN =
        Regex("""^(https?://[^/]+)/(?:live/)?([^/]+)/([^/]+)/(\d+)(?:\.[A-Za-z0-9]+)?$""")
    private val XC_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm", Locale.ROOT)

    /** `{(b)yyyy-MM-dd}` ya da `${(e)HH:mm}`. */
    private val FORMATTED = Regex("""\$?\{\(([be])\)([^}]+)}""")

    /** `{duration:60}`, `${offset:3600}`. */
    private val DIVIDED = Regex("""\$?\{(duration|offset):(\d+)}""")

    /** `{utc}`, `${start}`, `{Y}` … */
    private val PLAIN = Regex("""\$?\{([A-Za-z]+)}""")
}

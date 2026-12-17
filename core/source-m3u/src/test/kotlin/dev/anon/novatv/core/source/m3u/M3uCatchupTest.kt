package dev.anon.novatv.core.source.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class M3uCatchupTest {

    // 2026-11-07 17:30:00Z, 60 dk; "şimdi" iki saat sonrası.
    private val start = Instant.parse("2026-11-07T17:30:00Z")
    private val now = Instant.parse("2026-11-07T19:30:00Z")
    private val s = start.epochSecond
    private val n = now.epochSecond

    private fun build(url: String, type: String?, source: String? = null) =
        M3uCatchup.build(url, type, source, start, minutes = 60, now = now)

    @Test
    fun defaultUsesAbsoluteTemplate() {
        assertEquals(
            "http://arsiv/kanal.m3u8?start=$s&end=${s + 3600}",
            build("http://canli/kanal.m3u8", "default", "http://arsiv/kanal.m3u8?start={utc}&end={utcend}"),
        )
    }

    @Test
    fun defaultWithRelativeTemplateAppendsToStream() {
        assertEquals(
            "http://canli/k.m3u8?utc=$s&lutc=$n",
            build("http://canli/k.m3u8", "default", "?utc={utc}&lutc={lutc}"),
        )
    }

    @Test
    fun appendAddsExpandedTemplate() {
        assertEquals(
            "http://canli/k.ts?token=x&start=$s&dur=3600",
            build("http://canli/k.ts?token=x", "append", "&start=\${start}&dur=\${duration}"),
        )
        assertNull(build("http://canli/k.ts", "append", null))
    }

    @Test
    fun shiftAddsUtcAndLutc() {
        assertEquals("http://canli/k.ts?utc=$s&lutc=$n", build("http://canli/k.ts", "shift"))
        assertEquals("http://canli/k.ts?a=1&utc=$s&lutc=$n", build("http://canli/k.ts?a=1", "timeshift"))
    }

    @Test
    fun missingTypeWithArchiveFallsBackToShift() {
        // Yalnız `timeshift="3"` taşıyan listeler: kip yok, şablon yok.
        assertEquals("http://canli/k.ts?utc=$s&lutc=$n", build("http://canli/k.ts", null))
    }

    @Test
    fun flussonicHlsAndTs() {
        assertEquals(
            "http://fs:8080/kanal/index-$s-3600.m3u8?token=abc",
            build("http://fs:8080/kanal/index.m3u8?token=abc", "flussonic"),
        )
        assertEquals(
            "http://fs:8080/kanal/timeshift_abs-$s.ts?token=abc",
            build("http://fs:8080/kanal/mpegts?token=abc", "fs"),
        )
        assertEquals("http://fs/kanal/timeshift_abs-$s.ts", build("http://fs/kanal/video.ts", "flussonic-ts"))
        assertNull(build("http://fs/kanal/stream.mp4", "flussonic"))
    }

    @Test
    fun xcDerivesTimeshiftPathInUtc() {
        assertEquals(
            "http://panel:8080/timeshift/u/p/60/2026-11-07:17-30/10.ts",
            build("http://panel:8080/live/u/p/10.m3u8", "xc"),
        )
        assertEquals(
            "http://panel:8080/timeshift/u/p/60/2026-11-07:17-30/10.ts",
            build("http://panel:8080/u/p/10.ts", "xc"),
        )
        assertNull(build("http://panel:8080/kanal.m3u8", "xc"))
    }

    @Test
    fun templatePlaceholders() {
        assertEquals(
            "http://a/2026/11/07/17-30-00/60/120/7200/$n",
            build(
                "http://canli/k.ts",
                "default",
                "http://a/{Y}/{m}/{d}/{H}-{M}-{S}/{duration:60}/{offset:60}/\${offset}/\${now}",
            ),
        )
        assertEquals(
            "http://a/2026-11-07T17:30/18:30",
            build("http://canli/k.ts", "default", "http://a/{(b)yyyy-MM-dd'T'HH:mm}/\${(e)HH:mm}"),
        )
    }

    @Test
    fun unknownModeOrMissingTemplateIsNull() {
        assertNull(build("http://canli/k.ts", "vod"))
        assertNull(build("http://canli/k.ts", "default", null))
    }
}

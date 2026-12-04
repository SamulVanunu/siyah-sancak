package dev.anon.novatv.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReleaseJsonTest {
    private val body = """
        {"tag_name":"v0.1.1","published_at":"2026-11-12T09:00:00Z",
         "assets":[
          {"name":"NovaTV-0.1.0-release.apk","size":1,"browser_download_url":"https://x/tv.apk"},
          {"name":"SiyahSancak-1.1.apk","size":15229094,"browser_download_url":"https://x/m.apk"},
          {"name":"SHA256SUMS.txt","size":188,"browser_download_url":"https://x/sums.txt"}]}
    """.trimIndent()

    @Test fun `mobil apk secilir`() {
        val info = ReleaseJson.parse(body)!!
        assertEquals("0.1.1", info.version)
        assertEquals("SiyahSancak-1.1.apk", info.apkName)
        assertEquals("https://x/m.apk", info.apkUrl)
        assertEquals("https://x/sums.txt", info.sumsUrl)
    }

    @Test fun `eski NovaTV varligi guncelleme sayilmaz`() {
        val body = """
            {"tag_name":"v0.2.0","published_at":"2026-11-25T00:00:00Z","assets":[
              {"name":"NovaTV-Mobil-0.2.0-release.apk","size":1,
               "browser_download_url":"https://x/old.apk"}]}
        """.trimIndent()
        assertNull(ReleaseJson.parse(body))
    }

    @Test fun `mobil varlik yoksa null`() {
        assertNull(ReleaseJson.parse("""{"tag_name":"v0.1.1","assets":[]}"""))
    }

    @Test fun `bozuk json null`() {
        assertNull(ReleaseJson.parse("{nope"))
    }
}

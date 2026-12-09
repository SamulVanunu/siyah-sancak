package dev.anon.novatv.app.common

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.model.Emblem
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.core.settings.Accent
import dev.anon.novatv.core.settings.PreferenceStore
import dev.anon.novatv.core.sync.RoomProfileRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Yedek, sessiz veri kaybının en kolay yoludur: geri yükleme görünümün ve
 * kadronun üzerine yazar. Bu testler dosya adını/işaretçisini, mühür + öz
 * alanlarının gidiş-dönüşünü ve PIN'in dosyaya hiç yazılmadığını korur.
 *
 * Hızlı yedek yolu (`target = null`) sınanır; SAF akışı Android tarafında
 * `ContentResolver`'a bağlı, Robolectric'te taklit edilmiyor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupManagerTest {

    private lateinit var context: Context
    private lateinit var db: NovaDatabase
    private lateinit var preferences: PreferenceStore
    private lateinit var profiles: RoomProfileRepository
    private lateinit var manager: BackupManager
    private lateinit var prefDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefDir = Files.createTempDirectory("backup-prefs").toFile()
        preferences = PreferenceStore(
            PreferenceDataStoreFactory.create(
                produceFile = { File(prefDir, "test.preferences_pb") },
            ),
        )
        profiles = RoomProfileRepository(db, preferences)
        manager = BackupManager(context, preferences, profiles)
    }

    @After
    fun tearDown() {
        db.close()
        prefDir.deleteRecursively()
        manager.defaultFile().delete()
        manager.legacyFile().delete()
    }

    @Test
    fun hizliYedekYeniAdVeIsaretleYazilir() = runTest {
        profiles.add(Profile(name = "Sancar", emblem = Emblem.SEAL))
        profiles.add(
            Profile(
                name = "Çırak",
                emblem = Emblem.DOT,
                maxRating = "7",
                isKids = true,
                bio = "Yedi yaş; +18 hiç görünmez.",
            ),
        )

        // Hızlı yedek dosyayı uygulamayı dışındaki alana yazar ve yolu söyler:
        // kullanıcı telefonda dosyayı bulabilsin.
        val message = manager.backup(target = null)
        assertTrue("yol mesajı bekleniyordu: $message", message.startsWith("Yedek: "))
        assertTrue(message.endsWith("siyah-sancak-yedek.json"))

        val file = manager.defaultFile()
        assertEquals("siyah-sancak-yedek.json", file.name)
        assertTrue("dosya yazılmadı: ${file.absolutePath}", file.exists())

        val root = JSONObject(file.readText())
        assertEquals(BackupManager.MARKER, root.getString("app"))
        val list = root.getJSONArray("profiles")
        assertEquals(2, list.length())
        val kid = list.getJSONObject(1)
        assertEquals("Çırak", kid.getString("name"))
        assertEquals("DOT", kid.getString("emblem"))
        assertEquals("7", kid.getString("maxRating"))
        assertTrue(kid.getBoolean("isKids"))
        assertEquals("Yedi yaş; +18 hiç görünmez.", kid.getString("bio"))
    }

    @Test
    fun geriYuklemeGorunumVeMuhurOzellikleriniKorur() = runTest {
        preferences.setDarkTheme(dark = false)
        preferences.setAccent(Accent.TEAL)
        preferences.setTypeScale(1.2f)
        preferences.setClock24h(enabled = false)
        profiles.add(Profile(name = "Sancar", emblem = Emblem.SEAL))
        profiles.add(
            Profile(name = "Gölge", emblem = Emblem.CRESCENT, bio = "Gece nöbeti."),
        )

        manager.backup(target = null)

        // Geri yükleme başka bir kurulumu taklit etsin: görünüm sıfır, kadro boş.
        val freshDir = Files.createTempDirectory("restore-prefs").toFile()
        val freshPrefs = PreferenceStore(
            PreferenceDataStoreFactory.create(
                produceFile = { File(freshDir, "fresh.preferences_pb") },
            ),
        )
        val freshDb = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshProfiles = RoomProfileRepository(freshDb, freshPrefs)
            val restored = BackupManager(context, freshPrefs, freshProfiles)

            val message = restored.restore(source = null)

            assertEquals("Yedek geri yüklendi · 2 profil eklendi", message)
            val look = freshPrefs.appearance.first()
            assertEquals(false, look.dark)
            assertEquals(Accent.TEAL, look.accent)
            assertEquals(1.2f, look.typeScale)
            assertEquals(false, look.clock24h)

            val roster = freshProfiles.observeAll().first()
            assertEquals(listOf("Sancar", "Gölge"), roster.map { it.name })
            assertEquals(Emblem.CRESCENT, roster[1].emblem)
            assertEquals("Gece nöbeti.", roster[1].bio)
        } finally {
            freshDb.close()
            freshDir.deleteRecursively()
        }
    }

    @Test
    fun yedekPiniVeOzetiniTasimaz() = runTest {
        profiles.add(Profile(name = "Sancar", emblem = Emblem.SEAL), pin = "1234")

        manager.backup(target = null)

        val text = manager.defaultFile().readText()
        val profileJson = JSONObject(text).getJSONArray("profiles").getJSONObject(0)
        assertFalse("yedek PIN alanı içermemeli", profileJson.has("pin"))
        assertFalse("yedek PIN özeti içermemeli", profileJson.has("pinHash"))
        assertFalse(text.contains("1234"))

    }

    @Test
    fun eskiIsaretliYedekDeOkunur() = runTest {
        // 1.0 öncesi yedekler `"app": "novatv"` yazıyordu; kullanıcı kaybetmesin.
        manager.defaultFile().apply {
            parentFile?.mkdirs()
            writeText(
                """
                {
                  "app": "novatv",
                  "version": 1,
                  "settings": { "appearance_dark": "false" },
                  "profiles": [
                    { "name": "Katip", "isKids": false, "emblem": "QUILL" }
                  ]
                }
                """.trimIndent(),
            )
        }

        val message = manager.restore(source = null)

        assertEquals("Yedek geri yüklendi · 1 profil eklendi", message)
        assertEquals(false, preferences.appearance.first().dark)
        assertEquals(Emblem.QUILL, profiles.observeAll().first().single().emblem)
    }

    @Test
    fun yabanciDosyaGeriYuklenmez() = runTest {
        manager.defaultFile().apply {
            parentFile?.mkdirs()
            writeText("""{"app":"baska-uygulama","profiles":[]}""")
        }

        val message = manager.restore(source = null)

        assertEquals("Bu bir Siyah Sancak yedeği değil", message)
        assertTrue(profiles.observeAll().first().isEmpty())
    }

    @Test
    fun yedekDosyasiYoksaNazikHata() = runTest {
        assertEquals("Yedek dosyası bulunamadı", manager.restore(source = null))
    }

    @Test
    fun varsayilanDosyaDisDepolamadaYeniAdlaDurur() {
        val file = manager.defaultFile()
        assertEquals("siyah-sancak-yedek.json", file.name)
        assertEquals(manager.legacyFile().parent, file.parent)
    }

    @Test
    fun eskiHizliYedekDosyasiDaGeriYuklenir() = runTest {
        // Kullanıcı eski sürümde hızlı yedek aldıysa dosya `novatv-backup.json`
        // adındadır; yeni sürüm onu göremeyip "bulunamadı" dememeli.
        profiles.add(Profile(name = "Sancar", emblem = Emblem.SEAL))
        manager.backup(target = null)
        val newFile = manager.defaultFile()
        val legacyFile = manager.legacyFile()
        assertTrue(newFile.renameTo(legacyFile))
        assertFalse(newFile.exists())

        val message = manager.restore(source = null)

        assertEquals("Yedek geri yüklendi", message)
    }
}

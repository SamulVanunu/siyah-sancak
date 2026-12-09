package dev.anon.novatv.core.sync

import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.database.entity.ProfileEntity
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.core.settings.PreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Yetişkin içeriği süzgeci: hangi profil etkinse liste, rehber ve arama onun
 * sınırını kullanır. Ekranda "+18 içerik gizli" yazısının dayanığı bu akıştır;
 * profil değişiminin ve sınır düzenlemenin hemen yansıması burada sınanır.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdultFilterTest {

    private class Fixture {
        val db: NovaDatabase = testDatabase()
        val preferences: PreferenceStore = testPreferenceStore()
        val profiles = RoomProfileRepository(db, preferences)
        val filter = AdultFilter(db, preferences)

        suspend fun add(
            name: String,
            maxRating: String? = null,
            isKids: Boolean = false,
        ): Long = db.profileDao().insert(
            ProfileEntity(
                name = name,
                pinHash = null,
                maxRating = maxRating,
                isKids = isKids,
                emblem = null,
                bio = null,
            ),
        )
    }

    @Test
    fun profilYoksaSuzgecKapali() = runTest {
        // TV'de kadro yok; süzgeç kapalı kalmalı, aksi halde kanal listesi boşalır.
        assertFalse(Fixture().filter.now())
    }

    @Test
    fun sinirsizProfilHicbirSeyiGizlemez() = runTest {
        val f = Fixture()
        f.profiles.setActive(f.add("Sancar"))
        assertFalse(f.filter.now())
    }

    @Test
    fun dusukSinirYetiskinIcerigiGizler() = runTest {
        for (limit in listOf("7", "13")) {
            val f = Fixture()
            f.profiles.setActive(f.add("Kısıtlı", maxRating = limit))
            assertTrue("$limit profili +18'i gizlemeli", f.filter.now())
        }
    }

    @Test
    fun onSekizSiniriHerSeyiGosterir() = runTest {
        val f = Fixture()
        f.profiles.setActive(f.add("Gölge", maxRating = "18"))
        assertFalse(f.filter.now())
    }

    @Test
    fun cocukProfiliSinirYazilmadanGizler() = runTest {
        val f = Fixture()
        f.profiles.setActive(f.add("Çırak", isKids = true))
        assertTrue(f.filter.now())
    }

    @Test
    fun profilDegisinceSuzgecTazelenir() = runTest {
        val f = Fixture()
        val kisisiz = f.add("Sancar")
        val cirak = f.add("Çırak", maxRating = "7", isKids = true)

        f.profiles.setActive(kisisiz)
        assertEquals(false, f.filter.hideAdult.first())

        f.profiles.setActive(cirak)
        assertEquals(true, f.filter.hideAdult.first())
    }

    @Test
    fun etkinProfilinSiniriDegisinceSuzgecTazelenir() = runTest {
        // Kullanıcı "Düzenle → 7" derse açık olan liste hemen daralmalı.
        val f = Fixture()
        val id = f.add("Katip")
        f.profiles.setActive(id)
        assertFalse(f.filter.now())

        f.profiles.update(Profile(id = id, name = "Katip", maxRating = "7"))

        assertTrue(f.filter.now())
    }

    @Test
    fun kadroKuruluncaSahipKisitsizKalarakYetiskinGorunur() = runTest {
        val f = Fixture()

        f.profiles.ensureDefault()

        // Kadronun sahibi (Sancar) kısıtsız: ilk açılışta kanallar görünür.
        assertEquals(false, f.filter.now())
        assertEquals(5, f.db.profileDao().observeAll().first().size)
    }

    @Test
    fun kadrodakiCocukProfiliGizler() = runTest {
        val f = Fixture()
        f.profiles.ensureDefault()
        val cirak = f.db.profileDao().observeAll().first().first { it.name == "Çırak" }

        f.profiles.setActive(cirak.id)

        assertTrue(f.filter.now())
    }
}

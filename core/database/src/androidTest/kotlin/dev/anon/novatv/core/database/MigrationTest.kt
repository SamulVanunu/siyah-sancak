package dev.anon.novatv.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Şema yükseltmeleri: v1 → v2 dört nullable kolon ekler, v2 → v3 +18 işareti
 * için `channel.isAdult` ekler, v3 → v4 kadroya mühür ve öz geçmiş sütunu
 * ekler. Her basamakta mevcut kayıtlar (PIN dahil) korunur; eski kurulumlar
 * birden fazla göçten sırayla geçer. v4 → v5 kanala kaynağa özgü oynatma
 * bilgisi (M3U arşiv kipi/şablonu, Stalker `cmd`) ekler.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NovaDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2AddsNullableHeaderAndErrorColumns() {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                """
                INSERT INTO playlist
                    (id, type, name, baseUrl, username, epgUrl, userAgent,
                     isActive, sortOrder, lastSyncAt, syncState, syncIntervalHours)
                VALUES (1, 'M3U', 'Kaynak', 'http://example.test/list.m3u', NULL, NULL,
                        NULL, 1, 0, NULL, 'OK', 24)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO channel
                    (playlistId, remoteId, number, name, nameNormalized, groupName,
                     logoUrl, tvgId, hasArchive, archiveDays, streamFormat, syncToken)
                VALUES (1, 'r1', NULL, 'TRT 1', 'trt 1', 'Ulusal',
                        NULL, NULL, 0, 0, 'AUTO', 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 2, true, MIGRATION_1_2)

        db.query("SELECT referer, lastError FROM playlist").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
        }
        db.query("SELECT streamUserAgent, streamReferer FROM channel").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun migrate2To3AddsAdultFlagWithoutTouchingRows() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL(
                """
                INSERT INTO playlist
                    (id, type, name, baseUrl, username, epgUrl, userAgent, referer,
                     isActive, sortOrder, lastSyncAt, syncState, syncIntervalHours, lastError)
                VALUES (1, 'XTREAM', 'Panel', 'http://example.test', 'u', NULL, NULL, NULL,
                        1, 0, NULL, 'OK', 24, NULL)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO channel
                    (id, playlistId, remoteId, number, name, nameNormalized, groupName,
                     logoUrl, tvgId, hasArchive, archiveDays, streamFormat,
                     streamUserAgent, streamReferer, syncToken)
                VALUES (1, 1, '10', 1, 'TRT 1', 'trt 1', 'Ulusal',
                        NULL, NULL, 0, 0, 'AUTO', NULL, NULL, 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 3, true, MIGRATION_2_3)

        // Eski kayıt kalır ve yetişkin olmayan kanal olarak okunur; ilk senkron
        // panelin `is_adult` alanıyla doğru değeri yazar.
        db.query("SELECT name, isAdult FROM channel").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("TRT 1", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        // Yabancı anahtarlar yerinde: kanal kaynağına bağlı duruyor.
        db.query("SELECT COUNT(*) FROM channel WHERE playlistId = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
    }

    @Test
    fun migrate3To4AddsEmblemAndBioKeepingPinnedProfiles() {
        helper.createDatabase(TEST_DB, 3).apply {
            execSQL(
                """
                INSERT INTO profile (id, name, pinHash, maxRating, isKids)
                VALUES (1, 'Sancar', 'hash-1', NULL, 0)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO profile (id, name, pinHash, maxRating, isKids)
                VALUES (2, 'Çırak', NULL, '7', 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_3_4)

        // Kadro genişler ama eski profil kaydı ve PIN'i olduğu gibi durur;
        // mühür null kalır, uygulama sıraya göre bir mühür türetir.
        db.query("SELECT name, pinHash, maxRating, isKids, emblem, bio FROM profile ORDER BY id")
            .use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Sancar", cursor.getString(0))
                assertEquals("hash-1", cursor.getString(1))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))

                assertTrue(cursor.moveToNext())
                assertEquals("Çırak", cursor.getString(0))
                assertTrue(cursor.isNull(1))
                assertEquals("7", cursor.getString(2))
                assertEquals(1, cursor.getInt(3))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))
                assertFalse(cursor.moveToNext())
            }

        // Yeni sütunlara yazmak mümkün olmalı (kadro düzenleme bundan sonra çalışır).
        db.execSQL("UPDATE profile SET emblem = 'DOT', bio = 'Yedi yaş.' WHERE id = 2")
        db.query("SELECT emblem, bio FROM profile WHERE id = 2").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("DOT", cursor.getString(0))
            assertEquals("Yedi yaş.", cursor.getString(1))
        }
    }

    @Test
    fun migrate2To4RunsWholeChainForOldInstalls() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL(
                """
                INSERT INTO profile (id, name, pinHash, maxRating, isKids)
                VALUES (1, 'Katip', 'hash-1', NULL, 0)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 4, true, MIGRATION_2_3, MIGRATION_3_4)

        // Kanal tablosu da zincirden geçti: v3'ün +18 sütunu ve v4'ün
        // profil sütunları aynı veritabanında bir arada.
        db.query("PRAGMA table_info(channel)").use { cursor ->
            val columns = generateSequence { if (cursor.moveToNext()) cursor.getString(1) else null }
                .toList()
            assertTrue(columns.contains("isAdult"))
        }
        db.query("SELECT name, emblem, bio FROM profile").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Katip", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
        }
    }

    @Test
    fun migrate4To5AddsSourcePlaybackColumnsKeepingChannels() {
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL(
                """
                INSERT INTO playlist
                    (id, type, name, baseUrl, username, epgUrl, userAgent, referer,
                     isActive, sortOrder, lastSyncAt, syncState, syncIntervalHours, lastError)
                VALUES (1, 'M3U', 'Liste', 'http://example.test/list.m3u', NULL, NULL, NULL, NULL,
                        1, 0, NULL, 'OK', 24, NULL)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO channel
                    (playlistId, remoteId, number, name, nameNormalized, groupName,
                     logoUrl, tvgId, hasArchive, archiveDays, streamFormat, isAdult, syncToken,
                     streamUserAgent, streamReferer)
                VALUES (1, 'http://example.test/1.ts', NULL, 'TRT 1', 'trt 1', 'Ulusal',
                        NULL, NULL, 1, 3, 'TS', 0, 1, NULL, NULL)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true, MIGRATION_4_5)

        // Eski kanal yerinde; yeni sütunlar ilk senkrona kadar boş.
        db.query("SELECT name, hasArchive, catchupType, catchupSource, sourceCmd FROM channel").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("TRT 1", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
        }
    }

    private companion object {
        const val TEST_DB = "novatv-migration-test.db"
    }
}

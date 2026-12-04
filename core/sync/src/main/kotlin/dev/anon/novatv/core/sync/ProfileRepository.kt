package dev.anon.novatv.core.sync

import dev.anon.novatv.core.database.NovaDatabase
import dev.anon.novatv.core.database.entity.ProfileEntity
import dev.anon.novatv.core.model.Emblem
import dev.anon.novatv.core.model.PinHash
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.core.model.ProfileRoster
import dev.anon.novatv.core.settings.PreferenceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

interface ProfileRepository {
    fun observeAll(): Flow<List<Profile>>
    fun active(): Flow<Profile?>

    /** Boş veride kadroyu kurar; etkin profil kimliğini geçersizse onarır. */
    suspend fun ensureDefault()

    /** [profile.pinHash] doluysa o kullanılır, değilse [pin] düz metninden üretilir. */
    suspend fun add(profile: Profile, pin: String? = null): Long

    suspend fun update(profile: Profile)
    suspend fun setPin(profileId: Long, pin: String?)
    suspend fun delete(profileId: Long)
    suspend fun setActive(profileId: Long)
    suspend fun verifyPin(profileId: Long, pin: String): Boolean
    suspend fun byId(profileId: Long): Profile?
}

class RoomProfileRepository(
    private val db: NovaDatabase,
    private val preferences: PreferenceStore,
) : ProfileRepository {

    override fun observeAll(): Flow<List<Profile>> =
        db.profileDao().observeAll().map { rows -> rows.mapIndexed { index, row -> row.toModel(index) } }

    override fun active(): Flow<Profile?> =
        combine(preferences.activeProfileId, observeAll()) { id, profiles ->
            profiles.firstOrNull { it.id == id } ?: profiles.firstOrNull()
        }

    override suspend fun ensureDefault() {
        if (db.profileDao().count() == 0) seedRoster()
        val activeId = preferences.activeProfileId.first()
        if (db.profileDao().byId(activeId) == null) {
            val fallback = db.profileDao().observeAll().first().firstOrNull()?.id
                ?: PreferenceStore.DEFAULT_PROFILE_ID
            preferences.setActiveProfile(fallback)
        }
    }

    /**
     * Kadroyu yazar: ilk profil ayarlarda duran varsayılan kimliği alır,
     * ötekiler otomatik artar. PIN tohumlanmaz — kimin kilitli olacağına
     * kullanıcı karar verir.
     */
    private suspend fun seedRoster() {
        ProfileRoster.SEEDS.forEachIndexed { index, seed ->
            db.profileDao().insert(
                ProfileEntity(
                    id = if (index == 0) PreferenceStore.DEFAULT_PROFILE_ID else 0,
                    name = seed.name,
                    pinHash = null,
                    maxRating = seed.maxRating,
                    isKids = seed.isKids,
                    emblem = seed.emblem.name,
                    bio = seed.bio,
                ),
            )
        }
    }

    override suspend fun add(profile: Profile, pin: String?): Long = db.profileDao().insert(
        ProfileEntity(
            name = profile.name.trim().ifBlank { "Profil" },
            pinHash = pinHashOf(pin ?: profile.pinHash),
            maxRating = profile.maxRating,
            isKids = profile.isKids,
            emblem = profile.emblem.name,
            bio = profile.bio?.trim()?.takeIf { it.isNotEmpty() },
        ),
    )

    override suspend fun update(profile: Profile) {
        db.profileDao().update(
            ProfileEntity(
                id = profile.id,
                name = profile.name.trim().ifBlank { "Profil" },
                pinHash = profile.pinHash,
                maxRating = profile.maxRating,
                isKids = profile.isKids,
                emblem = profile.emblem.name,
                bio = profile.bio?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    override suspend fun setPin(profileId: Long, pin: String?) {
        val current = db.profileDao().byId(profileId) ?: return
        db.profileDao().update(
            current.copy(pinHash = pin?.takeIf { it.isNotBlank() }?.let(PinHash::create)),
        )
    }

    override suspend fun delete(profileId: Long) {
        if (db.profileDao().count() <= 1) return
        db.profileDao().deleteWithUserData(profileId, db.userDataDao())
        if (preferences.activeProfileId.first() == profileId) {
            val next = db.profileDao().observeAll().first().firstOrNull()
            if (next != null) preferences.setActiveProfile(next.id)
        }
    }

    override suspend fun setActive(profileId: Long) {
        if (db.profileDao().byId(profileId) != null) {
            preferences.setActiveProfile(profileId)
        }
    }

    override suspend fun verifyPin(profileId: Long, pin: String): Boolean {
        val stored = db.profileDao().byId(profileId)?.pinHash ?: return true
        return PinHash.verify(pin, stored)
    }

    override suspend fun byId(profileId: Long): Profile? =
        db.profileDao().byId(profileId)?.toModel()
}

/**
 * Düz PIN verilirse özetlenir, `v1$…` biçiminde bir özet verilirse olduğu gibi
 * bırakılır: yedekten dönen kayıt iki kez özetlenemez.
 */
private fun pinHashOf(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { if (PinHash.isHashed(it)) it else PinHash.create(it) }

private fun ProfileEntity.toModel(index: Int = 0): Profile = Profile(
    id = id,
    name = name,
    pinHash = pinHash,
    maxRating = maxRating,
    isKids = isKids,
    // v4 öncesi kayıtta mühür alanı boş olabilir: liste sırası kimliği ayırır.
    emblem = emblem?.let { name -> Emblem.entries.firstOrNull { it.name == name } } ?: Emblem.at(index),
    bio = bio?.takeIf { it.isNotBlank() },
)

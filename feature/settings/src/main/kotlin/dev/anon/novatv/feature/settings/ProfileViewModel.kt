package dev.anon.novatv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.anon.novatv.core.model.Emblem
import dev.anon.novatv.core.model.ParentalPolicy
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.core.sync.ProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** PIN neden istendiği:_profile geçişi mi, korumalı bir profilde değişiklik mi. */
enum class PinPurpose { SWITCH, CHANGE }

data class ProfilesUiState(
    val profiles: List<Profile> = emptyList(),
    val activeId: Long? = null,
    val pinTarget: Profile? = null,
    val pinPurpose: PinPurpose = PinPurpose.SWITCH,
    val pinError: Boolean = false,
    val message: String? = null,
) {
    val active: Profile? get() = profiles.firstOrNull { it.id == activeId }
}

class ProfileViewModel(
    private val repository: ProfileRepository,
) : ViewModel() {

    /** PIN bekleyen iş. */
    private enum class Kind { SWITCH, UPDATE, REMOVE_PIN, DELETE }

    private data class Pending(
        val profile: Profile,
        val kind: Kind,
        val name: String = "",
        val pin: String? = null,
        val maxRating: String? = null,
        val kids: Boolean = false,
        val bio: String? = null,
    )

    private val pending = MutableStateFlow<Pending?>(null)
    private val pinError = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<ProfilesUiState> = combine(
        repository.observeAll(),
        repository.active(),
        pending,
        combine(pinError, message) { error, text -> error to text },
    ) { profiles, active, wait, status ->
        ProfilesUiState(
            profiles = profiles,
            activeId = active?.id,
            pinTarget = wait?.profile,
            pinPurpose = if (wait?.kind == Kind.SWITCH) PinPurpose.SWITCH else PinPurpose.CHANGE,
            pinError = status.first,
            message = status.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfilesUiState(),
    )

    init {
        viewModelScope.launch {
            runCatching { repository.ensureDefault() }
                .onFailure { message.value = it.message ?: "Profiller yüklenemedi" }
        }
    }

    /** PIN varsa önce sor; yoksa hemen geç. */
    fun select(profile: Profile) {
        if (profile.id == state.value.activeId) return
        guard(Pending(profile, Kind.SWITCH))
    }

    fun add(name: String, pin: String?, maxRating: String?, kids: Boolean, bio: String?) {
        viewModelScope.launch {
            // Mühür olarak kullanılan işareti tekrar verme; beşi de kullanıldıysa
            // sıradakine dön (ekranda aynı işaret iki kez görünür ama karışmaz).
            val used = state.value.profiles.map { it.emblem }.toSet()
            val draft = Profile(
                name = name,
                maxRating = maxRating,
                isKids = kids,
                emblem = Emblem.entries.firstOrNull { it !in used } ?: Emblem.at(used.size),
                bio = bio?.trim()?.takeIf { it.isNotEmpty() },
            )
            runCatching { repository.add(draft, pin) }
                .onSuccess { message.value = "Profil eklendi" }
                .onFailure { message.value = it.message ?: "Profil eklenemedi" }
        }
    }

    fun update(
        profile: Profile,
        name: String,
        pin: String?,
        maxRating: String?,
        kids: Boolean,
        bio: String?,
    ) = guard(Pending(profile, Kind.UPDATE, name, pin, maxRating, kids, bio))

    fun removePin(profile: Profile) = guard(Pending(profile, Kind.REMOVE_PIN))

    fun delete(profile: Profile) = guard(Pending(profile, Kind.DELETE))

    fun submitPin(pin: String) {
        val wait = pending.value ?: return
        viewModelScope.launch {
            val ok = runCatching { repository.verifyPin(wait.profile.id, pin) }.getOrDefault(false)
            if (!ok) {
                pinError.value = true
                return@launch
            }
            pending.value = null
            pinError.value = false
            run(wait)
        }
    }

    fun cancelPin() {
        pending.value = null
        pinError.value = false
    }

    fun clearMessage() {
        message.value = null
    }

    /** Profil formundaki sınır seçenekleri; arayüz bu listeyi çizer. */
    fun limits(): List<String?> = listOf<String?>(null) + ParentalPolicy.LIMITS

    /**
     * PIN ile korunan bir profil her değişiklikte doğrulanma ister. Eskiden
     * yalnız profil değiştirmek PIN soruyordu; formu açıp "PIN'i kaldır"e
     * basmak veya yaş sınırını düşürmek çocuk kilidini komple devreden
     * çıkarıyordu. PIN'siz profiller eskisi gibi hemen geçer.
     */
    private fun guard(wait: Pending) {
        if (wait.profile.pinHash.isNullOrBlank()) {
            pending.value = null
            pinError.value = false
            run(wait)
        } else {
            pinError.value = false
            pending.value = wait
        }
    }

    private fun run(wait: Pending) {
        viewModelScope.launch {
            when (wait.kind) {
                Kind.SWITCH ->
                    runCatching { repository.setActive(wait.profile.id) }
                        .onFailure { message.value = it.message ?: "Profil değiştirilemedi" }

                Kind.UPDATE ->
                    runCatching {
                        repository.update(
                            wait.profile.copy(
                                name = wait.name,
                                maxRating = wait.maxRating,
                                isKids = wait.kids,
                                bio = wait.bio?.trim()?.takeIf { it.isNotEmpty() },
                            ),
                        )
                        if (!wait.pin.isNullOrBlank()) repository.setPin(wait.profile.id, wait.pin)
                    }.onSuccess { message.value = "Profil güncellendi" }
                        .onFailure { message.value = it.message ?: "Profil güncellenemedi" }

                Kind.REMOVE_PIN ->
                    runCatching { repository.setPin(wait.profile.id, null) }
                        .onSuccess { message.value = "PIN kaldırıldı" }
                        .onFailure { message.value = it.message ?: "PIN kaldırılamadı" }

                Kind.DELETE ->
                    runCatching { repository.delete(wait.profile.id) }
                        .onSuccess { message.value = "Profil silindi" }
                        .onFailure { message.value = it.message ?: "Profil silinemedi" }
            }
        }
    }

    companion object {
        fun factory(repository: ProfileRepository) = viewModelFactory {
            initializer { ProfileViewModel(repository) }
        }
    }
}

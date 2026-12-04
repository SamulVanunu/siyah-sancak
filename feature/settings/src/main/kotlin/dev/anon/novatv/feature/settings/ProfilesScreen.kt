package dev.anon.novatv.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.anon.novatv.core.model.ParentalPolicy
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.ui.component.NovaBackground
import dev.anon.novatv.ui.component.NovaBadge
import dev.anon.novatv.ui.component.NovaLabel
import dev.anon.novatv.ui.component.NovaPanel
import dev.anon.novatv.ui.component.NovaPill
import dev.anon.novatv.ui.component.NovaRule
import dev.anon.novatv.ui.component.PinDialog
import dev.anon.novatv.ui.focus.tvFieldNavigation
import dev.anon.novatv.ui.layout.NovaWindow
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaTextFieldTheme
import dev.anon.novatv.ui.theme.NovaType
import dev.anon.novatv.ui.theme.novaTextFieldColors

/** Öz geçmiş tek satırdır; form bundan uzuna izin vermez. */
private const val BioLimit = 60

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProfilesScreen(
    state: ProfilesUiState,
    onSelect: (Profile) -> Unit,
    onSubmitPin: (String) -> Unit,
    onCancelPin: () -> Unit,
    onAdd: (name: String, pin: String?, limit: String?, kids: Boolean, bio: String?) -> Unit,
    onUpdate: (Profile, String, String?, String?, Boolean, String?) -> Unit,
    onRemovePin: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    onBack: () -> Unit,
    window: NovaWindow = NovaWindow.Expanded,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    val requestAdd: () -> Unit = {
        adding = true
    }

    // PIN ve profil formu iki yolda da ortak: seçim burada tutulur, diyalog
    // aşağıda bir kez çizilir. Kompakt yol yalnız düzeni ve form kabuğunu
    // değiştirir; PIN akışı aynıdır.
    when (window) {
        NovaWindow.Compact, NovaWindow.Medium -> CompactProfiles(
            state = state,
            onSelect = onSelect,
            onAdd = requestAdd,
            onEdit = { editing = it },
            onDelete = onDelete,
            onBack = onBack,
            modifier = modifier,
        )

        NovaWindow.Expanded -> TvProfiles(
            state = state,
            onSelect = onSelect,
            onAdd = requestAdd,
            onEdit = { editing = it },
            onDelete = onDelete,
            onBack = onBack,
            modifier = modifier,
        )
    }

    state.pinTarget?.let { target ->
        PinDialog(
            title = if (state.pinPurpose == PinPurpose.CHANGE) {
                "${target.name} · değişikliği onayla"
            } else {
                "${target.name} profiline geç"
            },
            subtitle = "Bu profil PIN ile korunuyor",
            error = state.pinError,
            touch = window != NovaWindow.Expanded,
            onSubmit = onSubmitPin,
            onDismiss = onCancelPin,
        )
    }

    if (adding) {
        ProfileForm(
            window = window,
            title = "Yeni profil",
            profile = null,
            onSave = { name, pin, limit, kids, bio ->
                onAdd(name, pin, limit, kids, bio)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }

    editing?.let { profile ->
        ProfileForm(
            window = window,
            title = "Profili düzenle",
            profile = profile,
            onSave = { name, pin, limit, kids, bio ->
                onUpdate(profile, name, pin, limit, kids, bio)
                editing = null
            },
            onRemovePin = { onRemovePin(profile) },
            onDismiss = { editing = null },
        )
    }
}

/**
 * Profil formu: geniş pencerede TV paneli, dar pencerede kaydırılabilir
 * kompakt kart. PIN akışı (kaydet / kaldır / vazgeç) iki yolda aynıdır.
 */
@Composable
private fun ProfileForm(
    window: NovaWindow,
    title: String,
    profile: Profile?,
    onSave: (name: String, pin: String?, limit: String?, kids: Boolean, bio: String?) -> Unit,
    onDismiss: () -> Unit,
    onRemovePin: (() -> Unit)? = null,
) {
    when (window) {
        NovaWindow.Expanded -> ProfileFormDialog(
            title = title,
            profile = profile,
            onSave = onSave,
            onDismiss = onDismiss,
            onRemovePin = onRemovePin,
        )

        NovaWindow.Compact, NovaWindow.Medium -> CompactProfileFormDialog(
            title = title,
            profile = profile,
            onSave = onSave,
            onDismiss = onDismiss,
            onRemovePin = onRemovePin,
        )
    }
}

/**
 * TV gövdesi: profil satırları tek çizgide, done dokunmaya değil kumandaya
 * göre. `window == Expanded` dışında çizilmez.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvProfiles(
    state: ProfilesUiState,
    onSelect: (Profile) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NovaBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    NovaLabel("Profiller")
                    Text(text = "Kim izliyor?", style = NovaType.Title)
                }
                NovaPill(label = "Yeni profil", onClick = onAdd, testTag = "profile-add")
                NovaPill(label = "Ayarlar", onClick = onBack, testTag = "profiles-back")
            }

            Spacer(Modifier.height(14.dp))
            NovaRule(Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.profiles.forEach { profile ->
                    ProfileRow(
                        profile = profile,
                        active = profile.id == state.activeId,
                        canDelete = state.profiles.size > 1,
                        onSelect = { onSelect(profile) },
                        onEdit = { onEdit(profile) },
                        onDelete = { onDelete(profile) },
                    )
                }
            }

            state.message?.let { message ->
                Text(
                    text = message,
                    style = NovaType.Small.copy(color = NovaColors.AccentText),
                    modifier = Modifier.padding(top = 8.dp).testTag("profiles-message"),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileRow(
    profile: Profile,
    active: Boolean,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mühür TV'de de aynı dili konuşur; öz geçmiş TV satırında yer
        // kaplamasın diye yalnız düzenleme formunda görünür.
        ProfileSeal(profile = profile, size = 40.dp)
        NovaPill(
            label = profile.name,
            onClick = onSelect,
            selected = active,
            modifier = Modifier.weight(1f),
            testTag = "profile-${profile.id}",
        )
        if (profile.pinHash != null) {
            NovaBadge(text = "PIN", color = NovaColors.AccentText)
        }
        if (profile.isKids) {
            NovaBadge(text = "ÇOCUK", color = NovaColors.Live)
        }
        profile.maxRating?.let { limit ->
            NovaBadge(text = "$limit+", color = NovaColors.TextMuted)
        }
        if (active) {
            NovaBadge(text = "AKTİF", color = NovaColors.AccentText)
        }
        NovaPill(label = "Düzenle", onClick = onEdit, testTag = "profile-edit-${profile.id}")
        if (canDelete) {
            NovaPill(
                label = "Sil",
                onClick = onDelete,
                danger = true,
                enabled = !active,
                testTag = "profile-delete-${profile.id}",
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ProfileFormDialog(
    title: String,
    profile: Profile?,
    onSave: (name: String, pin: String?, limit: String?, kids: Boolean, bio: String?) -> Unit,
    onDismiss: () -> Unit,
    onRemovePin: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var bio by remember { mutableStateOf(profile?.bio.orEmpty()) }
    var pin by remember { mutableStateOf("") }
    var limit by remember { mutableStateOf(profile?.maxRating) }
    var kids by remember { mutableStateOf(profile?.isKids ?: false) }

    Dialog(onDismissRequest = onDismiss) {
        NovaPanel(width = 520.dp) {
            NovaLabel(title)
            NovaTextFieldTheme {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profil adı", style = NovaType.Small) },
                    singleLine = true,
                    shape = RoundedCornerShape(3.dp),
                    colors = novaTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().tvFieldNavigation(horizontal = false),
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(BioLimit) },
                    label = { Text("Öz geçmiş (isteğe bağlı)", style = NovaType.Small) },
                    singleLine = true,
                    shape = RoundedCornerShape(3.dp),
                    colors = novaTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile-bio")
                        .tvFieldNavigation(horizontal = false),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        pin = value.filter(Char::isDigit).take(6)
                    },
                    label = {
                        Text(
                            if (profile == null) "PIN (isteğe bağlı)" else "Yeni PIN (boş = değişmez)",
                            style = NovaType.Small,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(3.dp),
                    colors = novaTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().tvFieldNavigation(horizontal = false),
                )
            }

            Text(text = "İçerik sınırı", style = NovaType.Small.copy(color = NovaColors.TextMuted))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPill(
                    label = "Yok",
                    onClick = { limit = null },
                    selected = limit == null,
                )
                ParentalPolicy.LIMITS.forEach { value ->
                    NovaPill(
                        label = "$value+",
                        onClick = { limit = value },
                        selected = limit == value,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPill(
                    label = if (kids) "Çocuk profili · açık" else "Çocuk profili · kapalı",
                    onClick = { kids = !kids },
                    selected = kids,
                    testTag = "profile-kids",
                )
            }

            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaPill(
                    label = "Kaydet",
                    onClick = { onSave(name, pin.ifBlank { null }, limit, kids, bio.ifBlank { null }) },
                    accent = true,
                    modifier = Modifier.weight(1f),
                    testTag = "profile-save",
                )
                NovaPill(
                    label = "Vazgeç",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    testTag = "profile-cancel",
                )
            }
            if (profile?.pinHash != null && onRemovePin != null) {
                NovaPill(
                    label = "PIN'i kaldır",
                    onClick = {
                        onRemovePin()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Profil listesinin boş olmadığını varsayan küçük yardımcı; testlerde kullanılır. */
internal fun ProfilesUiState.hasProfiles(): Boolean = profiles.isNotEmpty()

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ProfileEmpty() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "Profil yok",
            style = NovaType.Display.copy(fontSize = 24.sp),
            modifier = Modifier.width(200.dp),
        )
    }
}

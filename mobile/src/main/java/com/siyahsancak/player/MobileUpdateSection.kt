package com.siyahsancak.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.anon.novatv.ui.component.NovaPill
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * "Daha → Güncelleme" satırı.
 *
 * Sürüm numarası her durumda görünür; alt yazı akışı anlatır, sağdaki düğme
 * tek eylem taşır. İndirme sürerken düğme kapalıdır: aynı dosyayı iki kez
 * istemek anlamsız.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun MobileUpdateSection(
    state: MobileUpdateState,
    versionName: String,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
) {
    Section("Güncelleme") {
        val shape = RoundedCornerShape(3.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NovaColors.Surface, shape)
                .border(1.dp, NovaColors.Border.copy(alpha = 0.8f), shape)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("more-update"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = "Sürüm $versionName", style = NovaType.Body)
                Text(
                    text = updateSubtitle(state),
                    style = NovaType.Small.copy(
                        fontSize = 13.sp,
                        color = if (state is MobileUpdateState.Failed) {
                            NovaColors.Danger
                        } else {
                            NovaColors.TextMuted
                        },
                    ),
                    maxLines = 2,
                )
            }
            when (state) {
                is MobileUpdateState.Available -> NovaPill(
                    label = "İndir ve kur",
                    onClick = onInstall,
                    testTag = "update-install",
                )

                MobileUpdateState.Checking -> NovaPill(
                    label = "Denetleniyor",
                    onClick = {},
                    enabled = false,
                    testTag = "update-checking",
                )

                is MobileUpdateState.Downloading -> NovaPill(
                    label = "İndiriliyor",
                    onClick = {},
                    enabled = false,
                    testTag = "update-downloading",
                )

                MobileUpdateState.Installing -> NovaPill(
                    label = "Kuruluyor",
                    onClick = {},
                    enabled = false,
                    testTag = "update-installing",
                )

                MobileUpdateState.Idle,
                MobileUpdateState.UpToDate,
                is MobileUpdateState.Failed,
                -> NovaPill(
                    label = "Denetle",
                    onClick = onCheck,
                    testTag = "update-check",
                )
            }
        }
    }
}

private fun updateSubtitle(state: MobileUpdateState): String = when (state) {
    MobileUpdateState.Idle -> "Güncellemeyi denetle"
    MobileUpdateState.UpToDate -> "Başka sürüm yok"
    MobileUpdateState.Checking -> "Yeni sürüm aranıyor"
    is MobileUpdateState.Available -> {
        val size = sizeLabel(state.info.apkSize)
        if (size == null) "${state.info.version} hazır" else "${state.info.version} hazır · $size"
    }

    is MobileUpdateState.Downloading -> "İndiriliyor %${(state.fraction * 100).roundToInt()}"
    MobileUpdateState.Installing -> "Sistem kurulum ekranı açılıyor"
    is MobileUpdateState.Failed -> state.message
}

/** APK boyutu; bilinmiyorsa `null` (alt yazı yalnız sürümü yazar). */
private fun sizeLabel(bytes: Long): String? {
    if (bytes <= 0L) return null
    val megabytes = bytes / 1_000_000.0
    return String.format(Locale.getDefault(), "%.1f MB", megabytes).replace('.', ',')
}

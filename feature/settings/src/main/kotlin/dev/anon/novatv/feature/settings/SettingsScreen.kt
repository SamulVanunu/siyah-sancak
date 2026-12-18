package dev.anon.novatv.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import dev.anon.novatv.core.network.DnsMode
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Text
import dev.anon.novatv.ui.component.NovaBackground
import dev.anon.novatv.ui.component.NovaLabel
import dev.anon.novatv.ui.component.NovaPill
import dev.anon.novatv.ui.component.NovaRule
import dev.anon.novatv.ui.layout.NovaWindow
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaType

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onDark: (Boolean) -> Unit,
    onTypeScale: (Float) -> Unit,
    onClock24h: (Boolean) -> Unit,
    onEpgRowHeight: (Int) -> Unit,
    onEpgWindowDays: (Int) -> Unit,
    onAutoFrameRate: (Boolean) -> Unit,
    onAutoStart: (Boolean) -> Unit,
    onSleepMinutes: (Int) -> Unit,
    onDnsMode: (DnsMode) -> Unit = {},
    onClearCrash: () -> Unit = {},
    onProfiles: () -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    window: NovaWindow = NovaWindow.Expanded,
    /**
     * "Açılışta başlat" satırı. Varsayılan `true` (televizyon); telefon
     * uygulaması `false` verir — davranış hem izin ister hem de telefonda
     * işe yaramaz.
     */
    showAutoStart: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // İzin sistem ayarlarından verilip dönüldüğünde yeniden okunsun.
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        overlayGranted = Settings.canDrawOverlays(context)
    }

    when (window) {
        NovaWindow.Compact, NovaWindow.Medium -> CompactSettings(
            state = state,
            overlayGranted = overlayGranted,
            onDark = onDark,
            onTypeScale = onTypeScale,
            onClock24h = onClock24h,
            onEpgRowHeight = onEpgRowHeight,
            onEpgWindowDays = onEpgWindowDays,
            onAutoFrameRate = onAutoFrameRate,
            onAutoStart = onAutoStart,
            showAutoStart = showAutoStart,
            onSleepMinutes = onSleepMinutes,
            onDnsMode = onDnsMode,
            onClearCrash = onClearCrash,
            onProfiles = onProfiles,
            onSearch = onSearch,
            onBack = onBack,
            modifier = modifier,
        )

        NovaWindow.Expanded -> TvSettings(
            state = state,
            overlayGranted = overlayGranted,
            onDark = onDark,
            onTypeScale = onTypeScale,
            onClock24h = onClock24h,
            onEpgRowHeight = onEpgRowHeight,
            onEpgWindowDays = onEpgWindowDays,
            onAutoFrameRate = onAutoFrameRate,
            onAutoStart = onAutoStart,
            showAutoStart = showAutoStart,
            onSleepMinutes = onSleepMinutes,
            onDnsMode = onDnsMode,
            onClearCrash = onClearCrash,
            onProfiles = onProfiles,
            onSearch = onSearch,
            onBack = onBack,
            modifier = modifier,
        )
    }
}

/**
 * TV gövdesi: bugünkü düzen ve boşluklar aynen korunur.
 * `window == Expanded` dışında çizilmez.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSettings(
    state: SettingsUiState,
    overlayGranted: Boolean,
    onDark: (Boolean) -> Unit,
    onTypeScale: (Float) -> Unit,
    onClock24h: (Boolean) -> Unit,
    onEpgRowHeight: (Int) -> Unit,
    onEpgWindowDays: (Int) -> Unit,
    onAutoFrameRate: (Boolean) -> Unit,
    onAutoStart: (Boolean) -> Unit,
    onSleepMinutes: (Int) -> Unit,
    onDnsMode: (DnsMode) -> Unit,
    onClearCrash: () -> Unit,
    onProfiles: () -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    showAutoStart: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val appearance = state.appearance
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
                    NovaLabel("Ayarlar")
                    Text(text = "Görünüm ve sistem", style = NovaType.Title)
                }
                NovaPill(label = "Kadro", onClick = onProfiles, testTag = "settings-profiles")
                NovaPill(label = "Ara", onClick = onSearch, testTag = "settings-search")
                NovaPill(label = "Yayın", onClick = onBack, testTag = "settings-back")
            }

            Spacer(Modifier.height(10.dp))
            NovaRule(Modifier.fillMaxWidth())

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Section("Tema") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaPill(
                            label = "Koyu",
                            onClick = { onDark(true) },
                            selected = appearance.dark,
                            testTag = "settings-dark",
                        )
                        NovaPill(
                            label = "Açık",
                            onClick = { onDark(false) },
                            selected = !appearance.dark,
                            testTag = "settings-light",
                        )
                    }
                }

                Section("Yazı boyutu") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NovaPill(
                            label = "A−",
                            onClick = { onTypeScale(appearance.typeScale - 0.05f) },
                            testTag = "settings-smaller",
                        )
                        Text(
                            text = "%${(appearance.typeScale * 100).toInt()}",
                            style = NovaType.Number,
                            modifier = Modifier.width(56.dp),
                        )
                        NovaPill(
                            label = "A+",
                            onClick = { onTypeScale(appearance.typeScale + 0.05f) },
                            testTag = "settings-larger",
                        )
                        NovaPill(
                            label = if (appearance.clock24h) "Saat 24s" else "Saat 12s",
                            onClick = { onClock24h(!appearance.clock24h) },
                            testTag = "settings-clock",
                        )
                    }
                }

                Section("Rehber") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Satır yüksekliği", style = NovaType.Small)
                        NovaPill(
                            label = "−",
                            onClick = { onEpgRowHeight(appearance.epgRowHeightDp - 8) },
                        )
                        Text(
                            text = "${appearance.epgRowHeightDp} dp",
                            style = NovaType.Number,
                            modifier = Modifier.width(58.dp),
                        )
                        NovaPill(
                            label = "+",
                            onClick = { onEpgRowHeight(appearance.epgRowHeightDp + 8) },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Gün penceresi", style = NovaType.Small)
                        NovaPill(
                            label = "−",
                            onClick = { onEpgWindowDays(appearance.epgWindowDays - 1) },
                        )
                        Text(
                            text = "${appearance.epgWindowDays} gün",
                            style = NovaType.Number,
                            modifier = Modifier.width(58.dp),
                        )
                        NovaPill(
                            label = "+",
                            onClick = { onEpgWindowDays(appearance.epgWindowDays + 1) },
                        )
                    }
                }

                Section("Oynatma") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaPill(
                            label = if (appearance.autoFrameRate) "AFR açık" else "AFR kapalı",
                            onClick = { onAutoFrameRate(!appearance.autoFrameRate) },
                            selected = appearance.autoFrameRate,
                            testTag = "settings-afr",
                        )
                        if (showAutoStart) {
                            NovaPill(
                                label = if (appearance.autoStart) "Açılışta başlat" else "Açılışta başlatma",
                                onClick = { onAutoStart(!appearance.autoStart) },
                                selected = appearance.autoStart,
                                testTag = "settings-autostart",
                            )
                        }
                    }
                    if (showAutoStart && appearance.autoStart && !overlayGranted) {
                        Text(
                            text = "Açılışta başlatma için \"Diğer uygulamaların üzerinde göster\" iznini verin.",
                            style = NovaType.Small.copy(color = NovaColors.Warning),
                            modifier = Modifier.testTag("settings-autostart-hint"),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Uyku zamanlayıcısı",
                            style = NovaType.Small,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        SLEEP_OPTIONS.forEach { minutes ->
                            NovaPill(
                                label = if (minutes == 0) "Kapalı" else "$minutes dk",
                                onClick = { onSleepMinutes(minutes) },
                                selected = appearance.sleepMinutes == minutes,
                                testTag = "settings-sleep-$minutes",
                            )
                        }
                    }
                }

                Section("Ağ") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Güvenli DNS",
                            style = NovaType.Small,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        DnsMode.entries.forEach { mode ->
                            NovaPill(
                                label = mode.label,
                                onClick = { onDnsMode(mode) },
                                selected = state.dnsMode == mode,
                                testTag = "settings-dns-${mode.name}",
                            )
                        }
                    }
                    Text(
                        text = DNS_HINT,
                        style = NovaType.Small.copy(fontSize = 12.sp, color = NovaColors.TextDim),
                    )
                }

                state.crashReport?.let { report ->
                    Section("Son çökme") {
                        CrashReportText(report)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val clipboard = LocalClipboardManager.current
                            NovaPill(
                                label = "Kopyala",
                                onClick = { clipboard.setText(AnnotatedString(report)) },
                                testTag = "settings-crash-copy",
                            )
                            NovaPill(
                                label = "Sil",
                                onClick = onClearCrash,
                                testTag = "settings-crash-clear",
                            )
                        }
                    }
                }

                state.message?.let { message ->
                    Text(
                        text = message,
                        style = NovaType.Body.copy(fontSize = 15.sp, color = NovaColors.AccentText),
                        modifier = Modifier.testTag("settings-message"),
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NovaLabel(title)
        content()
    }
}

internal val SLEEP_OPTIONS = listOf(0, 15, 30, 60, 90)

internal const val DNS_HINT =
    "Engelli adresleri VPN'siz açmak için. Adres yine açılmazsa engel IP düzeyindedir; VPN gerekir."

/** Çökme kaydının ilk satırları: neden ve ilk yığın çerçeveleri yeter. */
@Composable
internal fun CrashReportText(report: String) {
    Text(
        text = report.lineSequence().take(CRASH_PREVIEW_LINES).joinToString("\n"),
        style = NovaType.Small.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
        maxLines = CRASH_PREVIEW_LINES,
        modifier = Modifier.testTag("settings-crash-text"),
    )
}

private const val CRASH_PREVIEW_LINES = 14

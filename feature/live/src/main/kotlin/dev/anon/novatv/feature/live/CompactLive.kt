package dev.anon.novatv.feature.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.anon.novatv.core.model.Channel
import dev.anon.novatv.core.sync.EpgNowNext
import dev.anon.novatv.core.sync.groupDisplayLabel
import dev.anon.novatv.core.sync.GroupItem
import dev.anon.novatv.core.sync.NowNext
import dev.anon.novatv.core.sync.RECENT_GROUP_KEY
import dev.anon.novatv.ui.component.NovaBackground
import dev.anon.novatv.ui.component.NovaIcon
import dev.anon.novatv.ui.component.NovaIconButton
import dev.anon.novatv.ui.component.NovaIcons
import dev.anon.novatv.ui.component.NovaPill
import dev.anon.novatv.ui.component.NovaRule
import dev.anon.novatv.ui.component.NovaTapSurface
import dev.anon.novatv.ui.layout.NovaWindow
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaTextFieldTheme
import dev.anon.novatv.ui.theme.NovaType
import dev.anon.novatv.ui.theme.novaTextFieldColors

/**
 * Canlı ekranının telefon/tablet düzeni.
 *
 * Yukarıdan aşağıya: başlık ve liste/ızgara düğmesi, tam genişlik arama,
 * yatay grup çipleri, sonra kanal listesi ya da ızgara. Dokunma odaklıdır:
 * ilk odak istenmez, `autoFocus` yoktur; kemik odak dolgusu yalnız kumanda
 * odağında görünür.
 *
 * Eylem yüzeyi TV'nin uzun basışla açtığı diyaloğun aynısıdır (aynı model):
 * seçili kanal [LiveScreen]'de tutulur, buradan yalnız tetiklenir.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CompactLive(
    state: LiveUiState,
    channels: LazyPagingItems<Channel>,
    window: NovaWindow,
    nowNext: EpgNowNext?,
    onSelectGroup: (String?) -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleFavorites: () -> Unit,
    onToggleGrid: () -> Unit,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onChannelFocused: (Channel?) -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenActions: (Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    NovaBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("live-compact"),
        ) {
            CompactHeader(
                state = state,
                onQueryChange = onQueryChange,
                onToggleGrid = onToggleGrid,
            )

            GroupChips(
                groups = state.groups,
                selectedGroup = state.selectedGroup,
                favoritesOnly = state.favoritesOnly,
                onSelectGroup = onSelectGroup,
                onToggleFavorites = onToggleFavorites,
            )

            Spacer(Modifier.height(8.dp))

            // Hiç aktif kaynak yoksa paging akışı yüklenmez; spinner'da takılı
            // kalmamak için boş durumu gruplardan anlarız. Yükleme bitmeden
            // "kaynak yok" demeyiz.
            val noGroups = state.groups.isEmpty()
            val noSource = noGroups && channels.itemCount == 0 &&
                channels.loadState.refresh !is LoadState.Loading
            val loading = channels.loadState.refresh is LoadState.Loading

            when {
                !state.ready || (loading && channels.itemCount == 0 && !noGroups) -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(color = NovaColors.AccentText)
                        Text(
                            text = "Kanallar yükleniyor",
                            style = NovaType.Small.copy(color = NovaColors.TextMuted),
                        )
                    }
                }

                // Telefonda arama alanı hep görünür: boş sonuç "kaynak yok"
                // değildir, metin ve eylem `emptyStateContent` ile ayrışır.
                channels.itemCount == 0 -> CompactEmpty(
                    noSource = noSource,
                    favoritesOnly = state.favoritesOnly,
                    query = state.query,
                    onOpenPlaylists = onOpenPlaylists,
                    onClearQuery = { onQueryChange("") },
                    modifier = Modifier.weight(1f),
                )

                state.grid -> LazyVerticalGrid(
                    columns = GridCells.Fixed(liveGridColumns(window)),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("channel-grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        count = channels.itemCount,
                        key = channels.itemKey { it.id },
                    ) { index ->
                        val channel = channels[index] ?: return@items
                        CompactChannelCard(
                            channel = channel,
                            favorite = channel.id in state.favoriteIds,
                            index = index,
                            onClick = { onChannelClick(channel) },
                            onFocused = { onChannelFocused(channel) },
                        )
                    }
                }

                else -> {
                    // Tek gruba süzülen listede grup adı tekrarlanmaz.
                    val singleGroup = state.selectedGroup.let {
                        it != null && it != RECENT_GROUP_KEY && !state.favoritesOnly
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("channel-list"),
                    ) {
                        items(
                            count = channels.itemCount,
                            key = channels.itemKey { it.id },
                        ) { index ->
                            val channel = channels[index] ?: return@items
                            CompactChannelRow(
                                channel = channel,
                                favorite = channel.id in state.favoriteIds,
                                index = index,
                                showGroup = !singleGroup,
                                nowNextSource = nowNext,
                                onClick = { onChannelClick(channel) },
                                onToggleFavorite = { onToggleFavorite(channel) },
                                onMore = { onOpenActions(channel) },
                                onFocused = { onChannelFocused(channel) },
                            )
                        }
                    }
                }
            }

            state.error?.let { message ->
                Text(
                    text = message,
                    fontSize = 14.sp,
                    color = NovaColors.Danger,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("live-error"),
                )
            }
        }
    }
}

/**
 * Kompakt boş durum: metin [emptyStateContent]'ten, pil kararı buradan.
 *
 * Arama doluysa "Aramayı temizle"; kaynak yoksa "Kaynak ekle"; boş grup için
 * "Kaynaklar"; favori süzgecinde pil yok.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactEmpty(
    noSource: Boolean,
    favoritesOnly: Boolean,
    query: String,
    onOpenPlaylists: () -> Unit,
    onClearQuery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = emptyStateContent(
        noSource = noSource,
        favoritesOnly = favoritesOnly,
        query = query,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = content.title,
            style = NovaType.Display.copy(fontSize = 26.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .testTag("empty-state"),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = content.body,
            style = NovaType.BodyMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        )
        if (content.action == EmptyStateAction.None) {
            return@Column
        }
        Spacer(Modifier.height(24.dp))
        if (content.action == EmptyStateAction.ClearQuery) {
            NovaPill(
                label = "Aramayı temizle",
                onClick = onClearQuery,
                accent = true,
                testTag = "empty-clear-query",
            )
        } else {
            NovaPill(
                label = if (noSource) "Kaynak ekle" else "Kaynaklar",
                onClick = onOpenPlaylists,
                accent = true,
                testTag = "empty-open-playlists",
            )
        }
    }
}

/** Başlık, liste/ızgara düğmesi ve tam genişlik arama alanı. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactHeader(
    state: LiveUiState,
    onQueryChange: (String) -> Unit,
    onToggleGrid: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.favoritesOnly) "Nöbet Listesi" else "Yayın",
                    style = NovaType.Title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Sayı gösterilen listeyi saysın; favori süzgecinde grup sayısı
                // yazılırsa başlık yalan söylemiş olur.
                state.visibleChannelCount?.let {
                    Text(
                        text = "$it kanal",
                        style = NovaType.Number.copy(color = NovaColors.TextDim),
                    )
                }
                // Profil +18'i gizliyorsa kaybolan grupların nedeni yazılır.
                state.adultNote?.let { note ->
                    Text(
                        text = note,
                        style = NovaType.Small.copy(color = NovaColors.TextDim),
                        modifier = Modifier.testTag("adult-note"),
                    )
                }
            }
            NovaIconButton(
                icon = if (state.grid) NovaIcons.List else NovaIcons.Grid,
                contentDescription = if (state.grid) "Liste görünümü" else "Izgara görünümü",
                onClick = onToggleGrid,
                tint = NovaColors.Text,
                testTag = "toggle-grid",
            )
        }

        Spacer(Modifier.height(10.dp))

        // Dokununca klavye normal açılır: D-pad'e özel gezinme eklenmez.
        NovaTextFieldTheme {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text("Ara", style = NovaType.Body.copy(color = NovaColors.TextDim)) },
                singleLine = true,
                shape = RoundedCornerShape(3.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search,
                ),
                colors = novaTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live-search"),
            )
        }

        Spacer(Modifier.height(10.dp))
    }
}

/**
 * Yatay kaydırılan grup çipleri: "Tümü", son izlenenler, gruplar, en sonda
 * favoriler. Seçili çip kemik dolgu (odak diliyle aynı) taşır.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GroupChips(
    groups: List<GroupItem>,
    selectedGroup: String?,
    favoritesOnly: Boolean,
    onSelectGroup: (String?) -> Unit,
    onToggleFavorites: () -> Unit,
) {
    val selectedKey = selectedGroup ?: LiveUiState.ALL_GROUPS_KEY
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("group-chips"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(groups, key = { it.key }) { item ->
            NovaPill(
                label = item.label,
                onClick = { onSelectGroup(item.key.ifBlank { null }) },
                selected = !favoritesOnly && item.key == selectedKey,
                filled = true,
                testTag = if (item.key.isEmpty()) "group-all" else "group-${item.key}",
            )
        }
        item(key = "chip-favorites") {
            NovaPill(
                label = "Nöbet",
                icon = if (favoritesOnly) NovaIcons.Watch else NovaIcons.WatchOutline,
                onClick = onToggleFavorites,
                selected = favoritesOnly,
                filled = true,
                testTag = "toggle-favorites",
            )
        }
    }
}

/**
 * Dokunmatik kanal satırı: numara, logo, ad ve şimdi/sıradaki.
 *
 * Kanal öncelikli düzen: numara sabit sütunda (numara yoksa sütun boş kalır,
 * ad kaymaz), logo 40 dp, adın altında program aralığı ve 2 dp ilerleme
 * çubuğu. Rehber yoksa bugünkü grup adı görünür. Gövdeye dokunmak oynatır;
 * yıldız (48 dp) favoriyi açar/kapatır, taşma (48 dp) TV'nin uzun basış
 * eylem yüzeyini açar. En az 72 dp yüksek.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactChannelRow(
    channel: Channel,
    favorite: Boolean,
    index: Int,
    showGroup: Boolean,
    nowNextSource: EpgNowNext?,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMore: () -> Unit,
    onFocused: () -> Unit,
) {
    // Akış kendi 30 saniyelik nabzıyla tazelenir; satır zamanlayıcı kurmaz.
    val nowNext by produceState<NowNext?>(null, channel.id) {
        nowNextSource?.nowNext(channel.id)?.collect { value = it }
    }
    val now = nowNext?.now
    val next = nowNext?.next
    val shape = RoundedCornerShape(2.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NovaTapSurface(
                onClick = onClick,
                shape = shape,
                containerColor = Color.Transparent,
                contentColor = NovaColors.Text,
                focusedContainerColor = NovaColors.SurfaceHigh,
                focusedContentColor = NovaColors.Text,
                pressedContainerColor = NovaColors.SurfacePressed,
                pressedContentColor = NovaColors.Text,
                focusedBorder = BorderStroke(2.dp, NovaColors.Focus),
                focusedScale = 1f,
                pressedScale = 0.995f,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 72.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .testTag("channel-$index"),
            ) {
                Row(
                    // Yükseklik dıştaki `heightIn(min = 72.dp)`ten gelir; burada
                    // tekrarlanmaz, yalnız dikey dolgu ile font büyümesine yer kalır.
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.width(34.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        channel.number?.let { number ->
                            Text(
                                text = "#$number",
                                style = NovaType.Number.copy(color = NovaColors.TextDim),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    ChannelLogo(
                        url = channel.logoUrl,
                        name = channel.name,
                        modifier = Modifier.size(40.dp),
                        fallbackLabel = channel.number?.let { "#$it" },
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = NovaColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (now != null) {
                            val range = programRange(now.startAt, now.endAt)
                            val title = now.title.takeIf { it.isNotBlank() }
                            // Yazı ölçeği büyüdükçe satırın yuvası yetmiyor ve
                            // "Şimdi · 1…" gibi okunmaz bir kırpma çıkıyordu.
                            // Ölçeğe bölünmüş efektif genişliğe göre önce başlık,
                            // sonra "sonraki program" düşer; kalan her satır
                            // başlı başına okunur kalır.
                            val scale = LocalDensity.current.fontScale
                            BoxWithConstraints {
                                val room = maxWidth.value / scale
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = when {
                                            room >= 230 && title != null ->
                                                "Şimdi · $range · $title"

                                            room >= 150 -> "Şimdi · $range"
                                            else -> range
                                        },
                                        fontSize = 12.sp,
                                        color = NovaColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (next != null && room >= 170) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "→ ${clockText(next.startAt)}",
                                            fontSize = 11.sp,
                                            color = NovaColors.TextDim,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(
                                        NovaColors.Border.copy(alpha = 0.35f),
                                        RoundedCornerShape(50),
                                    ),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(
                                            liveProgress(
                                                now.startAt,
                                                now.endAt,
                                                System.currentTimeMillis(),
                                            ),
                                        )
                                        .height(2.dp)
                                        .background(
                                            NovaColors.Accent.copy(alpha = 0.55f),
                                            RoundedCornerShape(50),
                                        ),
                                )
                            }
                        } else if (showGroup && channel.groupName.isNotBlank()) {
                            Text(
                                text = groupDisplayLabel(channel.groupName),
                                fontSize = 13.sp,
                                color = NovaColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            NovaIconButton(
                icon = if (favorite) NovaIcons.Watch else NovaIcons.WatchOutline,
                contentDescription = if (favorite) "Nöbetten çıkar" else "Nöbete ekle",
                onClick = onToggleFavorite,
                tint = if (favorite) NovaColors.AccentText else NovaColors.TextMuted,
                testTag = "favorite-$index",
            )
            NovaIconButton(
                icon = NovaIcons.Actions,
                contentDescription = "Kanal eylemleri",
                onClick = onMore,
                testTag = "actions-$index",
            )
        }
        NovaRule(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 96.dp, end = 10.dp),
            color = NovaColors.Border.copy(alpha = 0.45f),
        )
    }
}

/** Izgara kartı: logo, ad ve numara. Dokununca oynar. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactChannelCard(
    channel: Channel,
    favorite: Boolean,
    index: Int,
    onClick: () -> Unit,
    onFocused: () -> Unit,
) {
    val shape = RoundedCornerShape(3.dp)
    NovaTapSurface(
        onClick = onClick,
        shape = shape,
        containerColor = NovaColors.Surface,
        contentColor = NovaColors.Text,
        focusedContainerColor = NovaColors.SurfaceHigh,
        focusedContentColor = NovaColors.Text,
        pressedContainerColor = NovaColors.SurfacePressed,
        pressedContentColor = NovaColors.Text,
        border = BorderStroke(1.dp, NovaColors.Border.copy(alpha = 0.8f)),
        focusedBorder = BorderStroke(2.dp, NovaColors.Focus),
        focusedScale = 1.02f,
        pressedScale = 0.99f,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .testTag("channel-$index"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(
                    url = channel.logoUrl,
                    name = channel.name,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.weight(1f))
                if (favorite) {
                    NovaIcon(
                        icon = NovaIcons.Watch,
                        size = 15.dp,
                        tint = NovaColors.AccentText,
                        contentDescription = "Nöbette",
                    )
                    Spacer(Modifier.width(8.dp))
                }
                channel.number?.let { number ->
                    Text(
                        text = "#$number",
                        style = NovaType.Number.copy(color = NovaColors.TextDim),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = channel.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 21.sp,
                color = NovaColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


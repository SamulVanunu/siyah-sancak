package dev.anon.novatv.ui.layout

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import dev.anon.novatv.ui.component.NovaTapSurface
import dev.anon.novatv.ui.text.uppercaseTr
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaType

/** Gezinme sekmeleri: kimlik, etiket ve test etiketi çağırandan gelir. */
data class NovaTab(
    val key: String,
    val label: String,
    val testTag: String,
    val glyph: NovaGlyph = NovaGlyph.More,
)

/** İskeletin gezinme yeri: geniş pencerede yan ray, dar pencerede alt çubuk. */
enum class NovaNavMode { Rail, Bottom }

/** Yalnız `Expanded` (≥840 dp) raya geçer; tablet alt çubuğu korur. */
fun navigationMode(window: NovaWindow): NovaNavMode = when (window) {
    NovaWindow.Expanded -> NovaNavMode.Rail
    NovaWindow.Compact, NovaWindow.Medium -> NovaNavMode.Bottom
}

/**
 * Ortak kabuk: gezinme çubuğu içeriğin **üstüne** biner.
 *
 * İçerik alanı her zaman tüm pencereyi kaplar; gezinme kapladığı yeri
 * `PaddingValues` ile bildirir, başka hiçbir yer offsetlenmez:
 *
 * - `Bottom`: içerik tam ekran (`fillMaxSize()`), alt çubuk alt kenara hizalı
 *   olarak üstüne biner; içerik `PaddingValues(bottom = 64.dp)` alır, diğer
 *   kenarlar sıfırdır.
 * - `Rail`: içerik tam ekran, ray başlangıç kenarına hizalı olarak üstüne
 *   biner; içerik `PaddingValues(start = 112.dp)` alır, diğer kenarlar sıfırdır.
 *
 * **Sözleşme (Task 4 çağıranı için):** boşluk yalnız bu `PaddingValues`'dan
 * gelir. Çağıran kendi köküne `Modifier.fillMaxSize().padding(padding)`
 * uyguladığında içerik tam olarak çubuğun/rayın yanına yerleşir. Ekstra
 * `weight`, `offset` veya ikinci bir padding uygulanırsa çift boşluk olur.
 * Ekran kenarı boşluğu (`NovaSpacing.screen`) bunun **üstüne** eklenebilir;
 * kabuk onu zaten vermez.
 *
 * Seçili sekme kemik etiket + 3 dp kırmızı damga ile anlatılır; odak dolgusu
 * yalnız D-pad/klavye odaklanmasında görünür.
 */
@Composable
fun NovaScaffold(
    window: NovaWindow,
    tabs: List<NovaTab>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    val mode = navigationMode(window)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NovaColors.Background),
    ) {
        // İçerik: her iki modda da tam pencere. Boşluk yalnız aşağıda verilir.
        Box(Modifier.fillMaxSize()) {
            content(
                when (mode) {
                    NovaNavMode.Bottom -> PaddingValues(bottom = BottomBarHeight)
                    NovaNavMode.Rail -> PaddingValues(start = RailWidth)
                },
            )
        }
        when (mode) {
            NovaNavMode.Bottom -> BottomTabBar(
                tabs = tabs,
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            NovaNavMode.Rail -> NovaRail(
                tabs = tabs,
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }
}

/** Ray genişliği; dokunma hedefi genişliğinden (≥48 dp) geniş. */
private val RailWidth = 112.dp

/** Alt çubuk yüksekliği; sekme öğesi ≥56 dp kuralına uyar. */
private val BottomBarHeight = 64.dp

/** Alt çubuktaki dokunma hedefi yüksekliği. */
private val BottomItemHeight = 56.dp

/** Seçim damgası: 3 dp kırmızı gösterge. */
private val IndicatorThickness = 3.dp

/** Ray öğesi yüksekliği: dokunma hedefi ≥48 dp, kural ≥56 dp'yi aşar. */
private val RailItemHeight = 72.dp

/**
 * Alt çubuk: `tabs` eşit pay alır, her biri en az 56 dp yüksek.
 * İnce üst ayırıcı çubuğu içerikten koparır.
 */
@Composable
private fun BottomTabBar(
    tabs: List<NovaTab>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(BottomBarHeight)
            .background(NovaColors.BackgroundRaised)
            .testTag("nova-bottom-bar"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NovaColors.Border),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                BottomTabItem(
                    tab = tab,
                    selected = tab.key == selected,
                    onClick = { onSelect(tab.key) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    tab: NovaTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TabSurface(
        tab = tab,
        selected = selected,
        onClick = onClick,
        minHeight = BottomItemHeight,
        horizontal = false,
        modifier = modifier,
    )
}

/**
 * Yan ray: `GroupRail` gibi dikey liste; her sekme en az 72 dp yüksek,
 * seçim sol tarafa yerleşen 3 dp kırmızı damga ile gösterilir.
 */
@Composable
private fun NovaRail(
    tabs: List<NovaTab>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(RailWidth)
            .fillMaxHeight()
            .background(NovaColors.BackgroundRaised)
            .padding(vertical = 16.dp, horizontal = 8.dp)
            .testTag("nova-rail"),
    ) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(tabs, key = { it.key }) { tab ->
                RailTabItem(
                    tab = tab,
                    selected = tab.key == selected,
                    onClick = { onSelect(tab.key) },
                )
            }
        }
    }
}

@Composable
private fun RailTabItem(
    tab: NovaTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    TabSurface(
        tab = tab,
        selected = selected,
        onClick = onClick,
        minHeight = RailItemHeight,
        horizontal = true,
        modifier = Modifier.fillMaxWidth(),
    )
}



/**
 * Sekme etiketi: kendi öğesinin genişliğine sıkışır, taşmaz.
 *
 * Dar pencerede beş öğe ~82 dp'ye düşer; etiket sınırsız bırakılırsa komşu
 * öğenin üstüne çizilir. `fillMaxWidth` + tek satır + ellipsis, metni
 * bulunduğu yuvada tutar (dokunma hedefi yüksekliğine dokunulmaz).
 *
 * Sistem yazı ölçeği 1,3'e çıkarıldığında 10 sp'lik etiket ~72 dp'lik yuvaya
 * sığmıyor ve "KARARGÂH" uçtan kırpılıyordu. Ölçek yalnız etikette 1,15 ile
 * sınırlanır: yazı yine büyür ama beş sekmenin kimliği okunur kalır. Ekran
 * içeriği bu sınırdan etkilenmez, tam ölçekte basar.
 */
@Composable
private fun TabLabel(text: String, color: Color, maxLines: Int, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val labelDensity = remember(density) {
        Density(density.density, density.fontScale.coerceAtMost(MaxLabelFontScale))
    }
    CompositionLocalProvider(LocalDensity provides labelDensity) {
        Text(
            text = text.uppercaseTr(),
            style = NovaType.Label.copy(
                color = color,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
            ),
            maxLines = maxLines,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/** Sekme etiketinin yazı ölçeği üst sınırı; beş etiketin yuvaya sığması için. */
private const val MaxLabelFontScale = 1.15f

/**
 * Tek sekme yüzeyi: alt çubuk ve ray aynı görsel dili paylaşır, yalnız
 * düzen farklıdır (`horizontal`: glif yanında yatay, değilse üstte).
 */
@Composable
private fun TabSurface(
    tab: NovaTab,
    selected: Boolean,
    onClick: () -> Unit,
    minHeight: Dp,
    horizontal: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(3.dp)
    // Odak dolgusu yalnız D-pad/klavye odağında görünür; dokunmada yok.
    // Yazı rengi seçimden gelir; odak ve basılı rengi yüzeyin state'i verir
    // (`NovaTapSurface`), glif ve etiket onu okur.
    val contentColor by animateColorAsState(
        targetValue = if (selected) NovaColors.Text else NovaColors.TextMuted,
        label = "nova-tab-content",
    )
    NovaTapSurface(
        onClick = onClick,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = contentColor,
        focusedContainerColor = NovaColors.Focus,
        focusedContentColor = NovaColors.FocusInk,
        pressedContainerColor = NovaColors.SurfacePressed,
        pressedContentColor = NovaColors.Text,
        border = BorderStroke(1.dp, Color.Transparent),
        focusedBorder = BorderStroke(2.dp, NovaColors.Focus),
        pressedBorder = BorderStroke(1.dp, NovaColors.Border),
        focusedScale = 1f,
        pressedScale = 0.98f,
        modifier = modifier
            .heightIn(min = minHeight)
            .widthIn(min = 48.dp)
            // Etiketi görünür `Text` sağlıyor; burada tekrar okunmasın.
            .semantics { this.selected = selected }
            .testTag(tab.testTag),
    ) { state ->
        if (horizontal) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Seçim damgası: yalnız seçilide, 3 dp kırmızı.
                Indicator(
                    modifier = Modifier
                        .width(IndicatorThickness)
                        .height(28.dp),
                    selected = selected,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    NovaGlyphIcon(
                        glyph = tab.glyph,
                        selected = selected,
                        contentColor = state.contentColor,
                    )
                    Spacer(Modifier.height(6.dp))
                    TabLabel(text = tab.label, color = state.contentColor, maxLines = 2)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // Dar pencerede beş öğe ~82 dp: yatay payda en az yer,
                    // yalnız komşu etiketle arası açılsın.
                    .padding(horizontal = 2.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NovaGlyphIcon(
                    glyph = tab.glyph,
                    selected = selected,
                    contentColor = state.contentColor,
                )
                Spacer(Modifier.height(4.dp))
                TabLabel(text = tab.label, color = state.contentColor, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Indicator(
                    modifier = Modifier
                        .width(16.dp)
                        .height(IndicatorThickness),
                    selected = selected,
                )
            }
        }
    }
}

/** Seçili sekmenin kırmızı damgası; seçili değilken yer tutar. */
@Composable
private fun Indicator(modifier: Modifier, selected: Boolean) {
    Box(
        modifier = modifier.background(
            color = if (selected) NovaColors.Accent else Color.Transparent,
            shape = CircleShape,
        ),
    )
}

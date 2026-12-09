package dev.anon.novatv.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import dev.anon.novatv.ui.text.uppercaseTr
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaType

/**
 * Uygulamanın zemini: dikey gece gradyanı ve sol üstte çok hafif bir ışık.
 * Düz siyah yerine derinlik verir; içerik kartları bu zeminin üstünde durur.
 */
@Composable
fun NovaBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to NovaColors.BackgroundRaised,
                    0.55f to NovaColors.Background,
                    // Açık temada dip siyaha kaçmasın: paletin kendi koyusu.
                    1f to NovaColors.SurfacePressed,
                ),
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(NovaColors.Accent.copy(alpha = 0.04f), Color.Transparent),
                    center = Offset.Zero,
                    radius = 1_100f,
                ),
            ),
    ) {
        content()
    }
}

/** Tüm bölüm başlıklarının üstünde duran geniş aralıklı küçük etiket. */
@Composable
fun NovaLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercaseTr(),
        style = NovaType.Label,
        modifier = modifier,
    )
}

/** İnce ayırıcı; kartları bölmek için, gölge yerine çizgi. */
@Composable
fun NovaRule(modifier: Modifier = Modifier, color: Color = NovaColors.Border.copy(alpha = 0.6f)) {
    Box(
        modifier = modifier
            .height(1.dp)
            .background(color),
    )
}

/**
 * Araç çubuğu ve diyalog düğmesi. TV'de dolgu yerine çerçeve kullanır.
 *
 * Odak her zaman temanın tersi: kemik dolgu + mürekkep yazı. Kırmızı dolgu
 * yok — kırmızı yalnızca birincil eylemde ince bir halka olarak kalır, böylece
 * ekranın en parlak şeyi hep "neredesin" sorusunun cevabı olur.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NovaPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Etiketönü ikon (ör. nöbet yıldızı). Metin glifi ("★") yazı tipine ve
     * punto ölçeğine bağlı kalır; vektör her yoğunlukta aynı durur.
     */
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    accent: Boolean = false,
    danger: Boolean = false,
    /**
     * Seçili ve dolgulu varyant: dokunmatik çip sıralarında kullanılır.
     * `false` (varsayılan) bugünkü TV görünümünü aynen korur.
     */
    filled: Boolean = false,
    enabled: Boolean = true,
    testTag: String? = null,
) {
    val shape = RoundedCornerShape(3.dp)
    val idleContainer = when {
        !enabled -> Color.Transparent
        filled && selected -> NovaColors.Focus
        accent -> NovaColors.Accent.copy(alpha = 0.10f)
        selected -> NovaColors.Focus.copy(alpha = 0.07f)
        else -> Color.Transparent
    }
    val idleContent = when {
        !enabled -> NovaColors.TextDim
        filled && selected -> NovaColors.FocusInk
        accent -> NovaColors.AccentText
        selected -> NovaColors.Focus
        danger -> NovaColors.Danger
        else -> NovaColors.TextMuted
    }
    // Yıkıcı eylem kırmızı sözcükle anlatılır; dolgusu ve çerçevesi normal
    // bırakılır. Liste başına birkaç kırmızı kutu ekranı bağırır, uyarı
    // etkisini yitirir.
    val idleBorder = when {
        !enabled -> NovaColors.Border.copy(alpha = 0.5f)
        filled && selected -> NovaColors.Focus
        accent -> NovaColors.Accent.copy(alpha = 0.45f)
        selected -> NovaColors.Focus.copy(alpha = 0.55f)
        else -> NovaColors.Border
    }
    val focusContainer = NovaColors.Focus
    val focusContent = NovaColors.FocusInk
    val focusBorder = when {
        danger -> NovaColors.Danger
        accent -> NovaColors.Accent
        else -> NovaColors.Focus
    }
    NovaTapSurface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        containerColor = idleContainer,
        contentColor = idleContent,
        focusedContainerColor = focusContainer,
        focusedContentColor = focusContent,
        pressedContainerColor = focusContainer,
        pressedContentColor = focusContent,
        border = BorderStroke(1.dp, idleBorder),
        focusedBorder = BorderStroke(2.dp, focusBorder),
        pressedBorder = BorderStroke(2.dp, focusBorder),
        focusedScale = 1.02f,
        pressedScale = 0.98f,
        modifier = modifier.then(
            if (testTag != null) Modifier.testTag(testTag) else Modifier,
        ),
    ) { state ->
        Row(
            // 48 dp tabanı hem dokunmatikte hem 10 ayak arayüzünde geçerli:
            // Android TV'nin kendi yönergesi de bu ölçüyü ister. Önce yalnız
            // dokunmatikte uygulanıyordu, TV düğmeleri ~40 dp kalıyordu.
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = state.contentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = NovaType.Button.copy(color = state.contentColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Küçük durum rozeti: "AKTİF", "XTREAM", "TEKRAR 7G" gibi. */
@Composable
fun NovaBadge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = NovaColors.TextMuted,
    filled: Boolean = true,
    /** Rozet başındaki ikon; `text` boşsa tek başına durur (puan, nöbet). */
    @DrawableRes icon: Int? = null,
) {
    Row(
        modifier = modifier
            .background(
                color = if (filled) color.copy(alpha = 0.14f) else Color.Transparent,
                shape = RoundedCornerShape(3.dp),
            )
            .then(
                if (filled) Modifier.padding(horizontal = 9.dp, vertical = 3.dp) else Modifier,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(if (text.isBlank()) 13.dp else 11.dp),
            )
        }
        if (text.isNotBlank()) {
            Text(
                text = text.uppercaseTr(),
                style = NovaType.Label.copy(color = color, fontSize = 11.sp, letterSpacing = 1.1.sp),
            )
        }
    }
}

/**
 * Diyalog paneli: koyu yüzey, saç teli çerçeve, geniş iç boşluk.
 *
 * TV diyalogları sabit [Column] idi: 10 ses/altyazı izi olan bir filmde
 * liste pencere kenarını aşıyor, odak görünmez bir düğmeye gidiyor ve
 * kullanıcı D-pad ile "kayıp" kalıyordu (kaydırılabilir üst öğe yoktu).
 * Yükseklik sınırı + dikey kaydırma odak takibini geri getirir.
 */
@Composable
fun NovaPanel(
    modifier: Modifier = Modifier,
    width: Dp = 440.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .width(width)
            .heightIn(max = 620.dp)
            .verticalScroll(rememberScrollState())
            .background(NovaColors.SurfaceHigh, RoundedCornerShape(3.dp))
            .border(1.dp, NovaColors.BorderStrong.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
            .padding(26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        content()
    }
}

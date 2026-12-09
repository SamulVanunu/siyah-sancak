package dev.anon.novatv.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import dev.anon.novatv.ui.R
import dev.anon.novatv.ui.theme.NovaColors

/**
 * Karargâh ikonları.
 *
 * Metin glifi (`★`, `⋯`, `☰`) yerine vektör: glif yazı tipine, punto
 * ölçeğine ve Türkçe harf dönüşümüne bağlıydı; büyük yazı tipinde taşıyor,
 * TV'de bulanıklaşıyor ve ekran okuyucuda harf adıyla okunuyordu. Vektör
 * her yoğunlukta keskin kalır ve `tint` ile renk alır.
 */
object NovaIcons {
    /** Marka mührü; boş durumlarda ve başlıklarda. */
    val Seal = R.drawable.ic_sancak

    val Watch = R.drawable.ic_nobet
    val WatchOutline = R.drawable.ic_nobet_bos
    val Actions = R.drawable.ic_eylem
    val List = R.drawable.ic_liste
    val Grid = R.drawable.ic_izgara
    val Close = R.drawable.ic_kapat
    val Forward = R.drawable.ic_ileri
    val Back = R.drawable.ic_geri
    val Rating = R.drawable.ic_puan
}

/** Sade ikon: dokunma hedefi olmayan, metnin yanında duran işaret. */
@Composable
fun NovaIcon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = NovaColors.Text,
    contentDescription: String? = null,
) {
    Icon(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/**
 * Yalnız ikon taşıyan düğme: en az [size] (varsayılan 48 dp) hedef, odak
 * rengi [NovaTapSurface] ile aynı. `contentDescription` zorunlu: ikon tek
 * başına anlam taşımaz.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NovaIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = NovaColors.TextMuted,
    testTag: String? = null,
    size: Dp = 48.dp,
    iconSize: Dp = 20.dp,
) {
    NovaTapSurface(
        onClick = onClick,
        shape = RoundedCornerShape(3.dp),
        containerColor = Color.Transparent,
        contentColor = tint,
        focusedContainerColor = NovaColors.Focus,
        focusedContentColor = NovaColors.FocusInk,
        focusedScale = 1f,
        pressedScale = 0.94f,
        modifier = modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) { state ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = state.contentColor,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

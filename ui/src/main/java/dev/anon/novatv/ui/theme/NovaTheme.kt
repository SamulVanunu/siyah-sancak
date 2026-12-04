package dev.anon.novatv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import dev.anon.novatv.ui.R

/**
 * "Karargâh" kimliği: mürekkep zemin, kemik harf, tek sinyal kırmızısı.
 *
 * Zemin neredeyse siyahtır ve renk taşımaz; yüzeyler arasında yalnız birkaç
 * basamak vardır, ayrımı renk değil 1bp'lik çerçeve çizgisi yapar. Kırmızı
 * büyük yüzey doldurmaz; damga olarak yaşar — ikon, canlı/kayıt işareti,
 * rehberde şu anki program, birincil eylem. Ekranın en parlak şeyi odaktır:
 * kemik dolgu + mürekkep yazı. Böylece kırmızı her göründüğünde anlam taşır.
 *
 * Renkler anlık durum (snapshot state): tema değişince tüm ekranlar yeniden
 * çizilir.
 */
object NovaColors {

    var Background by mutableStateOf(Color(0xFF08080A))
        private set
    var BackgroundRaised by mutableStateOf(Color(0xFF101114))
        private set
    var Surface by mutableStateOf(Color(0xFF15171B))
        private set
    var SurfaceHigh by mutableStateOf(Color(0xFF1C1F25))
        private set
    var SurfacePressed by mutableStateOf(Color(0xFF24282F))
        private set
    var Border by mutableStateOf(Color(0xFF23262B))
        private set
    var BorderStrong by mutableStateOf(Color(0xFF3A3F47))
        private set
    var Text by mutableStateOf(Color(0xFFE9E7E2))
        private set
    var TextMuted by mutableStateOf(Color(0xFF9A9DA2))
        private set
    /**
     * En soluk yazı. #15171B yüzeyinde 4,5:1'in altında kalmasın diye bu
     * kadarda durur: bölüm etiketi ve "216 kanal" gibi ikincil satırlar burada.
     */
    var TextDim by mutableStateOf(Color(0xFF84888E))
        private set

    /**
     * Sinyal kırmızısı: canlı, kayıt, şu an, birincil eylem.
     *
     * Koyu bir kırmızıdır; küçük yazıda kemik zemine karşı kullanılmaz, o
     * yazı `Text` ile yazılır ve kırmızı yalnız işaret/dolgu olarak kalır.
     */
    var Accent by mutableStateOf(Color(0xFFB3261E))
        private set

    /** Kırmızı dolgu üstündeki yazı: koyu kırmızı koyu yazı taşımayacak kadar koyu. */
    var AccentInk by mutableStateOf(Color(0xFFF2F0EC))
        private set
    var AccentSoft by mutableStateOf(Color(0x24B3261E))
        private set

    /**
     * Kırmızının yazı/işaret tonu: rozet yazısı, yıldız, ince halka.
     *
     * [Accent] dolgu ve çubuk rengidir; koyuluğu küçük yazıda 4,5:1'i
     * bulmaz. Aynı hue'nin açığı burada durur, böylece kırmızı hâlâ tek renktir.
     */
    var AccentText by mutableStateOf(Color(0xFFEA6156))
        private set

    /** Odak: temanın tersi. Karanlıkta kemik dolgu, açıkta mürekkep dolgu. */
    var Focus by mutableStateOf(Color(0xFFE9E7E2))
        private set
    var FocusInk by mutableStateOf(Color(0xFF0B0C0E))
        private set

    var Live by mutableStateOf(Color(0xFF4FBF7A))
        private set
    var Warning by mutableStateOf(Color(0xFFE8B33A))
        private set
    var Danger by mutableStateOf(Color(0xFFE5737B))
        private set

    /** Tema paletini uygular; aynı değerlerde gereksiz yazma yapmaz. */
    fun apply(dark: Boolean) {
        val palette = if (dark) DarkPalette else LightPalette
        Background = palette.background
        BackgroundRaised = palette.raised
        Surface = palette.surface
        SurfaceHigh = palette.surfaceHigh
        SurfacePressed = palette.surfacePressed
        Border = palette.border
        BorderStrong = palette.borderStrong
        Text = palette.text
        TextMuted = palette.textMuted
        TextDim = palette.textDim
        Accent = palette.accent
        AccentInk = palette.accentInk
        AccentSoft = palette.accent.copy(alpha = 0.22f)
        AccentText = palette.accentText
        Focus = palette.focus
        FocusInk = palette.focusInk
        Live = palette.live
        Warning = palette.warning
        Danger = palette.danger
    }

    private data class Palette(
        val background: Color,
        val raised: Color,
        val surface: Color,
        val surfaceHigh: Color,
        val surfacePressed: Color,
        val border: Color,
        val borderStrong: Color,
        val text: Color,
        val textMuted: Color,
        val textDim: Color,
        val accent: Color,
        val accentInk: Color,
        /** Rozet yazısı/yıldız gibi küçük işaretler için açık ton. */
        val accentText: Color,
        val focus: Color,
        val focusInk: Color,
        val live: Color,
        val warning: Color,
        val danger: Color,
    )

    private val DarkPalette = Palette(
        background = Color(0xFF08080A),
        raised = Color(0xFF101114),
        surface = Color(0xFF15171B),
        surfaceHigh = Color(0xFF1C1F25),
        surfacePressed = Color(0xFF24282F),
        border = Color(0xFF23262B),
        borderStrong = Color(0xFF3A3F47),
        text = Color(0xFFE9E7E2),
        textMuted = Color(0xFF9A9DA2),
        textDim = Color(0xFF84888E),
        accent = Color(0xFFB3261E),
        accentInk = Color(0xFFF2F0EC),
        accentText = Color(0xFFEA6156),
        focus = Color(0xFFE9E7E2),
        focusInk = Color(0xFF0B0C0E),
        live = Color(0xFF4FBF7A),
        warning = Color(0xFFE8B33A),
        danger = Color(0xFFE5737B),
    )

    /**
     * Açık tema da Karargâh'tır: kâğıt grisi, soğuk. Sıcak krem kullanılmaz —
     * koyu temanın karakteri sıcaklık değil baskı keskinliği.
     */
    private val LightPalette = Palette(
        background = Color(0xFFF0F0ED),
        raised = Color(0xFFFAFAF8),
        surface = Color(0xFFF7F7F4),
        surfaceHigh = Color(0xFFE6E6E1),
        surfacePressed = Color(0xFFDADAD4),
        border = Color(0xFFCFCFC9),
        borderStrong = Color(0xFFACACA6),
        text = Color(0xFF101114),
        textMuted = Color(0xFF5A5D62),
        textDim = Color(0xFF7A7D82),
        accent = Color(0xFFB3261E),
        accentInk = Color(0xFFFAFAF8),
        accentText = Color(0xFF9E1F18),
        focus = Color(0xFF101114),
        focusInk = Color(0xFFF0F0ED),
        live = Color(0xFF1B7A4A),
        warning = Color(0xFF8A6410),
        danger = Color(0xFFA32B34),
    )
}

/**
 * Tipografi: başlıkta Oswald, gövdede IBM Plex Sans, rakamda Plex Mono.
 *
 * Oswald dar ve uzundur; bölüm etiketiyle ekran başlığı aynı yüzden gelir,
 * böylece başlık satırı basılı bir kâğıt başlığı gibi sıkı durur. Rakamlar
 * eşit genişlikli kalır: rehber ızgarasında saatler kaymaz.
 */
object NovaType {

    private val Sans = FontFamily(
        Font(R.font.plex_sans_regular, FontWeight.Normal),
        Font(R.font.plex_sans_medium, FontWeight.Medium),
        Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
    )

    /** Başlık ve bölüm etiketi yüzü. Yalnız yarı kalın kesit taşınır. */
    private val Headline = FontFamily(
        Font(R.font.oswald_semibold, FontWeight.SemiBold),
        Font(R.font.oswald_semibold, FontWeight.Bold),
    )

    private val Mono = FontFamily(
        Font(R.font.plex_mono_medium, FontWeight.Medium),
        Font(R.font.plex_mono_medium, FontWeight.SemiBold),
    )

    val Display: TextStyle
        get() = TextStyle(
            fontFamily = Headline,
            fontWeight = FontWeight.SemiBold,
            fontSize = 34.sp,
            lineHeight = 44.sp,
            letterSpacing = (-0.2).sp,
            color = NovaColors.Text,
        )

    val Title: TextStyle
        get() = TextStyle(
            fontFamily = Headline,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            letterSpacing = 0.sp,
            color = NovaColors.Text,
        )

    val Body: TextStyle
        get() = TextStyle(
            fontFamily = Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            color = NovaColors.Text,
        )

    val BodyMuted: TextStyle
        get() = Body.copy(color = NovaColors.TextMuted)

    val Small: TextStyle
        get() = TextStyle(
            fontFamily = Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = NovaColors.TextMuted,
        )

    /** Bölüm etiketi: "CANLI TV", "KAYNAKLAR" gibi geniş aralıklı küçük yazı. */
    val Label: TextStyle
        get() = TextStyle(
            fontFamily = Headline,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 1.8.sp,
            color = NovaColors.TextDim,
        )

    /** Saat, tarih, kanal numarası: eşit genişlikli rakam. */
    val Number: TextStyle
        get() = TextStyle(
            fontFamily = Mono,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.sp,
            color = NovaColors.TextMuted,
        )

    val Button: TextStyle
        get() = TextStyle(
            fontFamily = Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            letterSpacing = 0.1.sp,
        )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NovaTheme(
    dark: Boolean = true,
    typeScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    // Paleti şemadan önce uygula: tüm ekranlar NovaColors'ı doğrudan okur.
    NovaColors.apply(dark = dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = NovaColors.Accent,
            onPrimary = NovaColors.AccentInk,
            primaryContainer = NovaColors.Accent,
            onPrimaryContainer = NovaColors.AccentInk,
            secondary = NovaColors.TextMuted,
            onSecondary = NovaColors.Background,
            background = NovaColors.Background,
            onBackground = NovaColors.Text,
            surface = NovaColors.Surface,
            onSurface = NovaColors.Text,
            surfaceVariant = NovaColors.SurfaceHigh,
            onSurfaceVariant = NovaColors.TextMuted,
            border = NovaColors.Border,
            error = NovaColors.Danger,
            onError = NovaColors.Background,
        )
    } else {
        lightColorScheme(
            primary = NovaColors.Accent,
            onPrimary = NovaColors.AccentInk,
            primaryContainer = NovaColors.Accent,
            onPrimaryContainer = NovaColors.AccentInk,
            secondary = NovaColors.TextMuted,
            onSecondary = NovaColors.Background,
            background = NovaColors.Background,
            onBackground = NovaColors.Text,
            surface = NovaColors.Surface,
            onSurface = NovaColors.Text,
            surfaceVariant = NovaColors.SurfaceHigh,
            onSurfaceVariant = NovaColors.TextMuted,
            border = NovaColors.Border,
            error = NovaColors.Danger,
            onError = NovaColors.Background,
        )
    }

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density,
            fontScale = density.fontScale * typeScale.coerceIn(0.85f, 1.35f),
        ),
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

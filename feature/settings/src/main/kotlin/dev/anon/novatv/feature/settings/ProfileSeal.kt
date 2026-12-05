package dev.anon.novatv.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.anon.novatv.core.model.Emblem
import dev.anon.novatv.core.model.Profile
import dev.anon.novatv.ui.theme.NovaColors
import dev.anon.novatv.ui.theme.NovaType

/**
 * Profil mührü: renkli çerçeveli karo, soluk işaretin üstünde baş harf.
 *
 * Mühür filigran gibi %28 opaklıkla çizilir; okunacak olan baş harftir. Renk
 * profili ayırt eder — sinyal kırmızısı bilinçli olarak kadroda yoktur, o renk
 * yalnız canlı/kayıt anlamında kalır.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProfileSeal(
    profile: Profile,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val tint = sealColor(profile.emblem)
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .size(size)
            .background(NovaColors.SurfaceHigh, shape)
            .border(1.dp, tint.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(size * 0.16f),
        ) {
            drawSealMark(profile.emblem, tint.copy(alpha = 0.28f))
        }
        Text(
            text = profile.initial,
            style = NovaType.Display.copy(
                fontSize = (size.value * 0.40f).sp,
                lineHeight = (size.value * 0.44f).sp,
                fontWeight = FontWeight.SemiBold,
                color = tint,
            ),
        )
    }
}

/** Mührün rengi; beşi de soluk tonlu, hiçbiri sinyal kırmızısı değil. */
fun sealColor(emblem: Emblem): Color = when (emblem) {
    Emblem.SEAL -> Color(0xFFE9E7E2)     // kemik
    Emblem.QUILL -> Color(0xFF93A2B4)    // çelik mavisi
    Emblem.CHEVRON -> Color(0xFFB9A88C)  // küf pirinci
    Emblem.CRESCENT -> Color(0xFF8FA08C) // adaçayı grisi
    Emblem.DOT -> Color(0xFF8A8D92)      // arduvaz
}

/** İşareti karenin içine çizer; ölçü tuvalin küçüğünden alınır. */
private fun DrawScope.drawSealMark(emblem: Emblem, color: Color) {
    val s = minOf(size.width, size.height)
    val cx = size.width / 2f
    val cy = size.height / 2f
    val r = s / 2f
    val stroke = s * 0.08f

    when (emblem) {
        // Uygulamanın kendi işareti: tepede boşluk bırakan halka + merkez elmas.
        Emblem.SEAL -> {
            drawArc(
                color = color,
                startAngle = -60f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(cx - r + stroke / 2f, cy - r + stroke / 2f),
                size = Size((r - stroke / 2f) * 2f, (r - stroke / 2f) * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawPath(diamond(cx, cy, r * 0.42f), color)
        }

        // Kalem ucu: aşağı bakan üçgen + ortadaki yarık.
        Emblem.QUILL -> {
            val w = r * 0.72f
            drawPath(
                Path().apply {
                    moveTo(cx - w, cy - r * 0.75f)
                    lineTo(cx + w, cy - r * 0.75f)
                    lineTo(cx, cy + r * 0.85f)
                    close()
                },
                color,
            )
            drawLine(
                color = color,
                start = Offset(cx, cy - r * 0.55f),
                end = Offset(cx, cy + r * 0.55f),
                strokeWidth = stroke * 0.7f,
            )
        }

        // Rütga: üst üste iki ok.
        Emblem.CHEVRON -> {
            listOf(-0.35f, 0.35f).forEach { offset ->
                val y = cy + r * offset
                drawPath(
                    Path().apply {
                        moveTo(cx - r * 0.8f, y + r * 0.28f)
                        lineTo(cx, y - r * 0.28f)
                        lineTo(cx + r * 0.8f, y + r * 0.28f)
                    },
                    color,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }

        // Yarım küre: düz kenarı üstte dolu yarım daire.
        Emblem.CRESCENT -> drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - r * 0.9f, cy - r * 0.9f),
            size = Size(r * 1.8f, r * 1.8f),
        )

        // Çırak: halkasının içinde tek nokta.
        Emblem.DOT -> {
            drawCircle(
                color = color,
                radius = r * 0.85f,
                center = Offset(cx, cy),
                style = Stroke(width = stroke * 0.6f),
            )
            drawCircle(color = color, radius = r * 0.3f, center = Offset(cx, cy))
        }
    }
}

private fun diamond(cx: Float, cy: Float, half: Float): Path = Path().apply {
    moveTo(cx, cy - half)
    lineTo(cx + half, cy)
    lineTo(cx, cy + half)
    lineTo(cx - half, cy)
    close()
}

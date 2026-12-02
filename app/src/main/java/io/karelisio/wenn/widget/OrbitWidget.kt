package io.karelisio.wenn.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.karelisio.wenn.R
import kotlin.math.cos
import kotlin.math.sin

/**
 * Widget « Orbite » (WennOrbitWidgetProvider de la v1) : anneau + point, motif
 * de l'icône, le point placé selon l'avancée dans le cycle et le nombre de
 * jours restants au centre. Le point avance d'un cran à chaque rendu (date du
 * jour), pas en continu : un widget ne peut pas animer.
 */
class OrbitWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadWidgetState(context)
        provideContent {
            WennGlanceTheme { OrbitContent(rememberWidgetState(initial)) }
        }
    }
}

@Composable
private fun OrbitContent(state: WidgetCycleState) {
    val context = LocalContext.current
    val size = LocalSize.current
    // Sous ~70dp de côté, chiffre réduit pour ne pas chevaucher l'anneau.
    val compact = size.width < 70.dp || size.height < 70.dp
    val periodDay = state.display == WidgetDisplay.PERIOD
    val colors = GlanceTheme.colors
    // Bitmaps blancs teintés aux couleurs du thème (suivent le mode sombre sur Android 12+).
    val ring = remember(state.hasData) { drawRing(state.hasData) }
    val dot = remember(state.progress) { drawDot(state.progress) }
    val (number, label) = widgetTexts(context, state)
    val emoji = state.display == WidgetDisplay.NO_DATA || periodDay
    val description = context.getString(R.string.widget_orbit_content_description, if (emoji) label else "$number $label")

    Box(
        modifier = GlanceModifier.fillMaxSize().widgetRoot(),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(ring),
            contentDescription = description,
            modifier = GlanceModifier.fillMaxSize().padding(10.dp),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(colors.primary),
        )
        Image(
            provider = ImageProvider(dot),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize().padding(10.dp),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(if (periodDay) colors.primary else colors.onPrimaryContainer),
        )
        Text(
            text = number,
            style = TextStyle(
                color = colors.onPrimaryContainer,
                fontSize = when {
                    emoji -> if (compact) 16.sp else 22.sp
                    else -> if (compact) 18.sp else 26.sp
                },
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

private const val BITMAP_SIZE = 240
private const val RING_RADIUS_RATIO = 0.34f
private const val RING_STROKE_RATIO = 0.045f
private const val DOT_RADIUS_RATIO = 0.075f

/** Anneau (géométrie de la v1), atténué sans données. */
private fun drawRing(hasData: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = BITMAP_SIZE * RING_STROKE_RATIO
        color = Color.WHITE
        alpha = if (hasData) 255 else 130
    }
    val center = BITMAP_SIZE / 2f
    Canvas(bitmap).drawCircle(center, center, BITMAP_SIZE * RING_RADIUS_RATIO, paint)
    return bitmap
}

/** Point sur l'anneau : part du haut (12 h) et avance dans le sens horaire avec le cycle. */
private fun drawDot(progress: Float): Bitmap {
    val bitmap = Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888)
    val center = BITMAP_SIZE / 2f
    val ringRadius = BITMAP_SIZE * RING_RADIUS_RATIO
    val angle = Math.toRadians(-90.0 + 360.0 * progress)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    Canvas(bitmap).drawCircle(
        (center + ringRadius * cos(angle)).toFloat(),
        (center + ringRadius * sin(angle)).toFloat(),
        BITMAP_SIZE * DOT_RADIUS_RATIO,
        paint,
    )
    return bitmap
}

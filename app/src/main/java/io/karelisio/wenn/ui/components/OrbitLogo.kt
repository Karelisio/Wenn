package io.karelisio.wenn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.karelisio.wenn.ui.theme.rememberReduceMotion
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Angle du point sur l'icône (OrbitMark.tsx : point en (67,31), centre (50,50)). */
internal val ORBIT_ICON_DOT_ANGLE = Math.toDegrees(atan2(31.0 - 50.0, 67.0 - 50.0)).toFloat()

/**
 * Logo « orbite » animé (même géométrie que l'icône, couleurs du thème) :
 * l'anneau se trace puis le point tourne lentement. Figé dans la pose de
 * l'icône si les animations sont supprimées.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OrbitLogo(contentDescription: String?, modifier: Modifier = Modifier, size: Dp = 112.dp) {
    val reduceMotion = rememberReduceMotion()
    val colors = MaterialTheme.colorScheme
    val trace = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val traceSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(Unit) { if (trace.value < 1f) trace.animateTo(1f, traceSpec) }
    val spin = if (reduceMotion) {
        null
    } else {
        rememberInfiniteTransition(label = "orbit").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart),
            label = "orbitSpin",
        )
    }
    val semantics = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier.size(size).then(semantics)) {
        val unit = this.size.minDimension / 100f
        drawCircle(colors.primaryContainer, radius = 46f * unit)
        val ringRadius = 26f * unit
        val stroke = 6.5f * unit
        drawArc(
            color = colors.primary,
            startAngle = 180f,
            sweepAngle = 360f * trace.value,
            useCenter = false,
            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
            size = Size(ringRadius * 2, ringRadius * 2),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        val angle = Math.toRadians((ORBIT_ICON_DOT_ANGLE + (spin?.value ?: 0f)).toDouble())
        val dotCenter = Offset(
            center.x + ringRadius * cos(angle).toFloat(),
            center.y + ringRadius * sin(angle).toFloat(),
        )
        drawCircle(colors.onPrimaryContainer, radius = 9f * unit * trace.value.coerceIn(0f, 1f), center = dotCenter)
    }
}
